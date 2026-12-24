ALTER TABLE communication_events ADD COLUMN deleted_at timestamptz,
 ADD COLUMN deleted_by uuid REFERENCES app_users(id),
 ADD COLUMN parent_event_id uuid REFERENCES communication_events(id),
 ADD COLUMN thread_key varchar(64),
 ADD COLUMN mail_subject varchar(250);
ALTER TABLE email_identity_jobs ADD COLUMN parent_message_id varchar(512);
CREATE INDEX mail_parent_lookup ON email_identity_jobs(source_key,ticket_id,original_message_id);
CREATE INDEX mail_reply_lookup ON outbound_messages(ticket_id,provider_message_id) WHERE channel='EMAIL';

CREATE TABLE wa_support_groups (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), integration_id uuid NOT NULL REFERENCES integration_configs(id) ON DELETE CASCADE,
 group_id varchar(150) NOT NULL, name varchar(100) NOT NULL, department_id uuid NOT NULL REFERENCES departments(id),
 phone_id varchar(100) NOT NULL, UNIQUE(integration_id,group_id)
);
CREATE TABLE wa_group_agents (
 group_key uuid NOT NULL REFERENCES wa_support_groups(id) ON DELETE CASCADE,
 phone varchar(16) NOT NULL, user_id uuid NOT NULL REFERENCES app_users(id),
 PRIMARY KEY(group_key,phone), UNIQUE(group_key,user_id)
);
CREATE TABLE wa_group_events (
 group_key uuid NOT NULL REFERENCES wa_support_groups(id) ON DELETE CASCADE,
 message_key varchar(64) NOT NULL, ticket_id uuid NOT NULL REFERENCES tickets(id),
 event_id uuid UNIQUE NOT NULL REFERENCES communication_events(id), customer_phone varchar(16) NOT NULL,
 PRIMARY KEY(group_key,message_key)
);
CREATE INDEX wa_group_tickets ON wa_group_events(group_key,ticket_id);

-- Retain the original mail and audit trail. Never infer a parent from the replying agent.
UPDATE communication_events e SET mail_subject=j.subject,
 thread_key=md5(j.source_key||':'||lower(j.sender)||':'||coalesce(j.graph_conversation_id,j.external_event_id))
 FROM communication_receipts r JOIN email_identity_jobs j USING(source_key,external_event_id)
 WHERE e.id=r.event_id AND e.event_type='EMAIL_INBOUND';
UPDATE communication_events e SET parent_event_id=o.inbound_event_id,thread_key=p.thread_key,mail_subject=o.subject
 FROM outbound_messages o JOIN communication_events p ON p.id=o.inbound_event_id
 WHERE e.id=o.event_id AND o.channel='EMAIL';

ALTER TABLE tickets ADD COLUMN first_responder uuid REFERENCES app_users(id),
 ADD COLUMN routing_locked boolean NOT NULL DEFAULT false;
UPDATE tickets SET routing_locked=true WHERE assigned_user_id IS NOT NULL OR email_reply_assigned_at IS NOT NULL;
CREATE TABLE support_skills (
 user_id uuid NOT NULL REFERENCES app_users(id) ON DELETE CASCADE,
 skill varchar(50) NOT NULL, PRIMARY KEY(user_id,skill)
);
CREATE TABLE handoff_notices (
 event_id uuid PRIMARY KEY REFERENCES communication_events(id), ticket_id uuid NOT NULL REFERENCES tickets(id),
 integration_id uuid NOT NULL REFERENCES integration_configs(id), destination text NOT NULL, account text NOT NULL,
 group_key uuid REFERENCES wa_support_groups(id) ON DELETE CASCADE, provider_id text,
 status text NOT NULL DEFAULT 'READY', updated_at timestamptz NOT NULL DEFAULT now()
);

-- A reply can supersede an automatic suggestion once. Manual routing takes precedence.
CREATE FUNCTION claim_first_reply(tid uuid, agent uuid, reply_at timestamptz) RETURNS boolean LANGUAGE plpgsql AS $$
BEGIN
 UPDATE tickets t SET assigned_user_id=agent,first_responder=agent,updated_at=now(),version=version+1
 WHERE t.id=tid AND t.deleted_at IS NULL AND t.status IN ('OPEN','IN_PROGRESS')
   AND NOT routing_locked AND first_responder IS NULL AND reply_at>=date_trunc('second',t.created_at)
   AND EXISTS(SELECT 1 FROM app_users u JOIN user_departments d ON d.user_id=u.id
     WHERE u.id=agent AND d.department_id=t.department_id AND u.active AND u.deleted_at IS NULL);
 IF NOT FOUND THEN RETURN false; END IF;
 UPDATE ticket_tasks SET assigned_user_id=agent,updated_at=now(),version=version+1
 WHERE ticket_id=tid AND assigned_user_id IS NULL AND status IN ('OPEN','IN_PROGRESS');
 INSERT INTO audit_events(id,actor_id,action,entity_type,entity_id)
 VALUES(gen_random_uuid(),agent,'FIRST_REPLY','TICKET',tid);
 RETURN true;
END $$;

CREATE FUNCTION set_mail_thread() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE j email_identity_jobs%ROWTYPE; parent uuid;
BEGIN
 SELECT * INTO j FROM email_identity_jobs WHERE source_key=NEW.source_key AND external_event_id=NEW.external_event_id;
 IF NOT FOUND OR NEW.event_id IS NULL THEN RETURN NEW; END IF;
 IF j.parent_message_id IS NOT NULL THEN
   SELECT e.id INTO parent FROM communication_events e
    JOIN communication_receipts r ON r.event_id=e.id
    JOIN email_identity_jobs p USING(source_key,external_event_id)
    WHERE e.ticket_id=NEW.ticket_id AND p.source_key=j.source_key AND lower(p.sender)=lower(j.sender)
    AND lower(p.recipient)=lower(j.recipient) AND p.original_message_id=j.parent_message_id AND e.id<>NEW.event_id
    ORDER BY e.occurred_at DESC LIMIT 1;
   IF parent IS NULL THEN
    SELECT o.event_id INTO parent FROM outbound_messages o WHERE o.ticket_id=NEW.ticket_id
      AND 'INTEGRATION:'||o.integration_id::text=j.source_key AND o.channel='EMAIL' AND o.status='SENT'
      AND lower(o.recipient)=lower(j.sender) AND lower(o.sender)=lower(j.recipient)
      AND o.provider_message_id=j.parent_message_id LIMIT 1;
   END IF;
 END IF;
 UPDATE communication_events SET parent_event_id=parent,mail_subject=j.subject,
   thread_key=coalesce((SELECT thread_key FROM communication_events WHERE id=parent),
     md5(j.source_key||':'||lower(j.sender)||':'||coalesce(j.graph_conversation_id,j.external_event_id)))
   WHERE id=NEW.event_id;
 RETURN NEW;
END $$;
CREATE TRIGGER mail_thread AFTER UPDATE OF event_id ON communication_receipts
 FOR EACH ROW WHEN (NEW.external_event_id LIKE 'graph:%' OR NEW.external_event_id LIKE 'imap:%')
 EXECUTE FUNCTION set_mail_thread();
