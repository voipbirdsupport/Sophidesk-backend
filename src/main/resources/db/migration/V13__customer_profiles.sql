-- Contact data belongs to the department. Keep ticket/communication identities intact.
CREATE TABLE customer_profiles (
 id uuid PRIMARY KEY, department_id uuid NOT NULL REFERENCES departments(id),
 name varchar(250), email varchar(254), phone1 varchar(16), phone2 varchar(16),
 whatsapp1 varchar(16), whatsapp2 varchar(16), version bigint NOT NULL DEFAULT 0,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(id,department_id),
 CHECK(phone1 IS NULL OR phone1 ~ '^\+[1-9][0-9]{6,14}$'),
 CHECK(phone2 IS NULL OR phone2 ~ '^\+[1-9][0-9]{6,14}$'),
 CHECK(whatsapp1 IS NULL OR whatsapp1 ~ '^\+[1-9][0-9]{6,14}$'),
 CHECK(whatsapp2 IS NULL OR whatsapp2 ~ '^\+[1-9][0-9]{6,14}$')
);
CREATE TABLE customer_identifiers (
 department_id uuid NOT NULL, customer_id uuid NOT NULL, kind varchar(5) NOT NULL CHECK(kind IN ('PHONE','EMAIL')),
 value varchar(254) NOT NULL, PRIMARY KEY(department_id,kind,value),
 FOREIGN KEY(customer_id,department_id) REFERENCES customer_profiles(id,department_id) ON DELETE CASCADE
);
CREATE INDEX idx_customer_identifiers_profile ON customer_identifiers(customer_id);
ALTER TABLE tickets ADD COLUMN customer_profile_id uuid;
ALTER TABLE tickets ADD CONSTRAINT fk_ticket_customer_profile FOREIGN KEY(customer_profile_id,department_id) REFERENCES customer_profiles(id,department_id);
CREATE INDEX idx_ticket_customer_profile ON tickets(customer_profile_id,created_at DESC) WHERE deleted_at IS NULL;
-- Backfill exact phone groups. Attach an email-only ticket to a phone group only if the
-- historical email has exactly one phone in this department. Never merge ticket rows.
CREATE TEMP TABLE customer_backfill_keys ON COMMIT DROP AS
WITH email_phone AS (
 SELECT department_id,lower(trim(email)) AS email,min(phone) AS phone,count(DISTINCT phone) AS phones
 FROM tickets WHERE deleted_at IS NULL AND phone IS NOT NULL AND nullif(trim(email),'') IS NOT NULL
 GROUP BY department_id,lower(trim(email))
)
SELECT t.id AS ticket_id,t.department_id,
 CASE WHEN t.phone IS NOT NULL THEN 'P:'||t.phone
      WHEN ep.phones=1 THEN 'P:'||ep.phone
      ELSE 'E:'||lower(trim(t.email)) END AS identity_key
FROM tickets t LEFT JOIN email_phone ep ON ep.department_id=t.department_id AND ep.email=lower(trim(t.email))
WHERE t.deleted_at IS NULL AND (t.phone IS NOT NULL OR nullif(trim(t.email),'') IS NOT NULL);
CREATE TEMP TABLE customer_backfill_groups ON COMMIT DROP AS
SELECT department_id,identity_key,gen_random_uuid() AS profile_id FROM customer_backfill_keys GROUP BY department_id,identity_key;
-- Claim an unambiguous email, or preserve a separate email-only group when phone ownership
-- is ambiguous. Prefer active tickets. Other historical emails remain on their tickets.
WITH email_groups AS (
 SELECT k.department_id,lower(trim(t.email)) AS email,count(DISTINCT k.identity_key) AS owners
 FROM customer_backfill_keys k JOIN tickets t ON t.id=k.ticket_id
 WHERE nullif(trim(t.email),'') IS NOT NULL GROUP BY k.department_id,lower(trim(t.email))
), details AS (
 SELECT g.profile_id,g.department_id,g.identity_key,
 (array_agg(nullif(trim(t.customer_name),'') ORDER BY t.updated_at DESC,t.id DESC) FILTER (WHERE nullif(trim(t.customer_name),'') IS NOT NULL))[1] AS name,
 (array_agg(lower(trim(t.email)) ORDER BY (t.status IN ('OPEN','IN_PROGRESS')) DESC,t.updated_at DESC,t.id DESC) FILTER (WHERE eg.owners=1 OR k.identity_key='E:'||lower(trim(t.email))))[1] AS email,
 bool_or(t.channel='WHATSAPP') AS has_whatsapp
 FROM customer_backfill_groups g JOIN customer_backfill_keys k USING(department_id,identity_key)
 JOIN tickets t ON t.id=k.ticket_id LEFT JOIN email_groups eg ON eg.department_id=k.department_id AND eg.email=lower(trim(t.email))
 GROUP BY g.profile_id,g.department_id,g.identity_key
)
INSERT INTO customer_profiles(id,department_id,name,email,phone1,whatsapp1)
SELECT profile_id,department_id,name,email,CASE WHEN left(identity_key,2)='P:' THEN substring(identity_key,3) END,
 CASE WHEN has_whatsapp AND left(identity_key,2)='P:' THEN substring(identity_key,3) END FROM details;
INSERT INTO customer_identifiers(department_id,customer_id,kind,value)
SELECT DISTINCT p.department_id,p.id,v.kind,v.value FROM customer_profiles p
CROSS JOIN LATERAL (VALUES ('PHONE',p.phone1),('PHONE',p.phone2),('PHONE',p.whatsapp1),('PHONE',p.whatsapp2),('EMAIL',p.email)) v(kind,value)
WHERE v.value IS NOT NULL;
UPDATE tickets t SET customer_profile_id=g.profile_id FROM customer_backfill_keys k JOIN customer_backfill_groups g USING(department_id,identity_key) WHERE t.id=k.ticket_id;
