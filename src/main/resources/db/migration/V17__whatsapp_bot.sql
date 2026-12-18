-- Per WhatsApp integration configuration, with optimistic edits and session snapshots.
CREATE TABLE whatsapp_bot_configs (
 integration_id uuid PRIMARY KEY REFERENCES integration_configs(id),
 config_json text NOT NULL, version bigint NOT NULL DEFAULT 0, updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE whatsapp_bot_sessions (
 integration_id uuid NOT NULL REFERENCES integration_configs(id), sender varchar(20) NOT NULL,
 session_id uuid NOT NULL UNIQUE, department_id uuid NOT NULL REFERENCES departments(id),
 account_id varchar(30) NOT NULL, config_json text NOT NULL,
 state varchar(16) NOT NULL CHECK(state IN ('COLLECTING','HANDED_OFF')),
 question_index integer NOT NULL DEFAULT 0, customer_name varchar(250),
 last_at timestamptz NOT NULL, updated_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(integration_id,sender)
);
CREATE TABLE whatsapp_bot_messages (
 integration_id uuid NOT NULL REFERENCES integration_configs(id), message_key varchar(128) NOT NULL,
 session_id uuid NOT NULL, sender varchar(20) NOT NULL, body text NOT NULL,
 occurred_at timestamptz NOT NULL, received_at timestamptz NOT NULL DEFAULT now(),
 question_label varchar(120), ticket_id uuid REFERENCES tickets(id), PRIMARY KEY(integration_id,message_key)
);
CREATE INDEX idx_whatsapp_bot_messages_ticket ON whatsapp_bot_messages(ticket_id,received_at) WHERE ticket_id IS NOT NULL;
CREATE INDEX idx_whatsapp_bot_messages_session ON whatsapp_bot_messages(session_id,received_at,message_key);
CREATE TABLE whatsapp_bot_outbox (
 id uuid PRIMARY KEY, integration_id uuid NOT NULL REFERENCES integration_configs(id),
 session_id uuid NOT NULL, sender varchar(20) NOT NULL, account_id varchar(30) NOT NULL,
 body text NOT NULL, status varchar(16) NOT NULL DEFAULT 'READY'
 CHECK(status IN ('READY','SENDING','SENT','FAILED','UNKNOWN','EXPIRED','CANCELLED')),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 inbound_at timestamptz NOT NULL, provider_message_id varchar(512)
);
CREATE UNIQUE INDEX uq_whatsapp_bot_outbox_sending ON whatsapp_bot_outbox(session_id) WHERE status='SENDING';
CREATE INDEX idx_whatsapp_bot_outbox_ready ON whatsapp_bot_outbox(created_at) WHERE status='READY';

-- Durable WhatsApp media metadata and bounded file storage. No provider credentials are stored here.
CREATE TABLE whatsapp_media (
 id uuid PRIMARY KEY, integration_id uuid NOT NULL REFERENCES integration_configs(id),
 ticket_id uuid NOT NULL REFERENCES tickets(id), event_id uuid REFERENCES communication_events(id),
 outbound_id uuid UNIQUE REFERENCES outbound_messages(id), provider_media_id varchar(100),
 account_id varchar(30) NOT NULL, kind varchar(20) NOT NULL, filename varchar(200) NOT NULL,
 mime varchar(100) NOT NULL, caption varchar(1024), content bytea, content_hash varchar(64),
 status varchar(16) NOT NULL CHECK(status IN ('READY','FETCHING','AVAILABLE','FAILED')),
 attempts integer NOT NULL DEFAULT 0, updated_at timestamptz NOT NULL DEFAULT now(), created_at timestamptz NOT NULL DEFAULT now(),
 CHECK((event_id IS NOT NULL) <> (outbound_id IS NOT NULL)),
 CHECK(content IS NULL OR octet_length(content)<=16777216),
 UNIQUE(event_id,provider_media_id)
);
CREATE INDEX idx_whatsapp_media_ticket ON whatsapp_media(ticket_id,created_at);
CREATE INDEX idx_whatsapp_media_ready ON whatsapp_media(updated_at) WHERE status='READY';
