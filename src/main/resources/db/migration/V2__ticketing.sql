CREATE TABLE tickets (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 source_key varchar(100) NOT NULL, external_event_id varchar(200) NOT NULL, event_fingerprint varchar(64) NOT NULL,
 subject varchar(250) NOT NULL, channel varchar(20) NOT NULL CHECK(channel IN ('CALL','WHATSAPP','EMAIL','SOCIALMEDIA')),
 phone varchar(16) CHECK(phone ~ '^\+[1-9][0-9]{6,14}$'), email varchar(254), contact_handle varchar(250),
 customer_type varchar(30) NOT NULL CHECK(customer_type IN ('PENDING','CUSTOMER','LEAD','PROSPECT','OPPORTUNITY','NOT_REGISTERED','NONRMN')),
 classification_state varchar(30) NOT NULL CHECK(classification_state IN ('AWAITING_PHONE','PENDING','CLASSIFIED','FAILED')),
 customer_external_id varchar(150), customer_name varchar(250), status varchar(20) NOT NULL CHECK(status IN ('OPEN','IN_PROGRESS','RESOLVED','CLOSED')),
 priority varchar(20) NOT NULL CHECK(priority IN ('LOW','NORMAL','HIGH','URGENT')),
 department_id uuid NOT NULL REFERENCES departments(id), assigned_user_id uuid REFERENCES app_users(id),
 UNIQUE(source_key,external_event_id), CHECK((customer_type='PENDING')=(classification_state<>'CLASSIFIED'))
);
CREATE INDEX idx_ticket_dept_created ON tickets(department_id,created_at DESC,id);
CREATE INDEX idx_ticket_phone ON tickets(phone);
CREATE INDEX idx_ticket_status ON tickets(status,created_at DESC);
CREATE TABLE communication_events (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 ticket_id uuid NOT NULL REFERENCES tickets(id), event_type varchar(80) NOT NULL, from_address varchar(250), to_address varchar(250),
 message_body text, agent_extension varchar(8), duration_seconds bigint CHECK(duration_seconds>=0), recording_ref varchar(1000), occurred_at timestamptz NOT NULL
);
CREATE INDEX idx_communication_ticket ON communication_events(ticket_id,occurred_at,id);
CREATE TABLE ticket_tasks (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 ticket_id uuid NOT NULL REFERENCES tickets(id), title varchar(250) NOT NULL, description varchar(4000),
 status varchar(20) NOT NULL CHECK(status IN ('OPEN','IN_PROGRESS','COMPLETED','CANCELLED')),
 assigned_user_id uuid REFERENCES app_users(id), due_at timestamptz
);
CREATE INDEX idx_tasks_ticket ON ticket_tasks(ticket_id,created_at DESC,id);
CREATE TABLE sales_opportunities (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 ticket_id uuid NOT NULL UNIQUE REFERENCES tickets(id), stage varchar(20) NOT NULL CHECK(stage IN ('OPEN','IN_PROGRESS','QUALIFIED','WON','LOST')),
 owner_id uuid REFERENCES app_users(id), notes varchar(2000)
);
CREATE INDEX idx_opportunity_stage ON sales_opportunities(stage,created_at DESC);
CREATE TABLE classification_jobs (
 ticket_id uuid PRIMARY KEY REFERENCES tickets(id), status varchar(20) NOT NULL CHECK(status IN ('READY','PROCESSING','RETRY','SUCCEEDED','FAILED')),
 attempts integer NOT NULL DEFAULT 0 CHECK(attempts>=0), next_attempt_at timestamptz NOT NULL DEFAULT now(), lease_token uuid, lease_until timestamptz, last_error varchar(80),
 CHECK((status='PROCESSING')=(lease_token IS NOT NULL AND lease_until IS NOT NULL))
);
CREATE INDEX idx_classification_due ON classification_jobs(status,next_attempt_at,lease_until);
