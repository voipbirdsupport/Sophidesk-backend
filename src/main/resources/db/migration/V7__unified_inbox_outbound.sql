-- The queue is durable; an interrupted external send is UNKNOWN, never automatically replayed.
INSERT INTO app_modules(id,created_at,updated_at,version,code,name,system_module,active)
VALUES(gen_random_uuid(),now(),now(),0,'INBOX','Omnichannel inbox',true,true)
ON CONFLICT(code) DO NOTHING;
ALTER TABLE email_identity_jobs ADD COLUMN original_message_id varchar(512);
CREATE TABLE outbound_messages (
 id uuid PRIMARY KEY, ticket_id uuid NOT NULL REFERENCES tickets(id),
 inbound_event_id uuid NOT NULL REFERENCES communication_events(id),
 integration_id uuid NOT NULL REFERENCES integration_configs(id),
 requested_by uuid NOT NULL REFERENCES app_users(id),
 channel varchar(20) NOT NULL CHECK(channel IN ('WHATSAPP','EMAIL','SOCIALMEDIA')),
 provider varchar(40) NOT NULL, sender varchar(250) NOT NULL, recipient varchar(250) NOT NULL,
 subject varchar(250) NOT NULL, reply_to_message_id varchar(512), body text NOT NULL CHECK(length(body) BETWEEN 1 AND 16000),
 status varchar(20) NOT NULL DEFAULT 'QUEUED' CHECK(status IN ('QUEUED','SENDING','SENT','FAILED','UNKNOWN')),
 provider_message_id varchar(512), failure_code varchar(80),
 lease_token uuid, lease_until timestamptz, event_id uuid UNIQUE REFERENCES communication_events(id),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 CHECK((status='SENDING')=(lease_token IS NOT NULL AND lease_until IS NOT NULL)),
 CHECK((status='SENT')=(event_id IS NOT NULL))
);
CREATE INDEX idx_outbound_queue ON outbound_messages(status,created_at,id);
CREATE INDEX idx_outbound_ticket ON outbound_messages(ticket_id,created_at DESC,id);
CREATE INDEX idx_outbound_user ON outbound_messages(requested_by,created_at DESC);
CREATE INDEX idx_outbound_provider_id ON outbound_messages(integration_id,provider_message_id);
CREATE INDEX idx_inbox_ticket_activity ON tickets(department_id,updated_at DESC,id);
