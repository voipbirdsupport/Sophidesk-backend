-- Historical thread messages are a separate projection, not fabricated task/KPI events.
ALTER TABLE email_identity_jobs ADD COLUMN graph_mailbox_key varchar(64),
 ADD COLUMN graph_conversation_id varchar(512), ADD COLUMN graph_discovery_after timestamptz NOT NULL DEFAULT now();
CREATE INDEX idx_graph_anchor_discovery ON email_identity_jobs(graph_discovery_after) WHERE external_event_id LIKE 'graph:%' AND graph_conversation_id IS NULL;
CREATE TABLE graph_email_threads (
 id uuid PRIMARY KEY, ticket_id uuid NOT NULL REFERENCES tickets(id),
 integration_id uuid NOT NULL REFERENCES integration_configs(id), mailbox_key varchar(64) NOT NULL,
 conversation_id varchar(512) NOT NULL, customer_email varchar(254) NOT NULL,
 cursor_url text, next_poll_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(ticket_id,integration_id,mailbox_key,conversation_id), UNIQUE(integration_id,mailbox_key,conversation_id)
);
CREATE INDEX idx_graph_threads_due ON graph_email_threads(integration_id,mailbox_key,next_poll_at);
CREATE TABLE graph_email_thread_messages (
 id uuid PRIMARY KEY, thread_id uuid NOT NULL REFERENCES graph_email_threads(id) ON DELETE CASCADE,
 message_key varchar(64) NOT NULL, internet_message_id varchar(512), sender varchar(254), from_address varchar(254),
 to_addresses text NOT NULL, cc_addresses text NOT NULL, subject varchar(250) NOT NULL, body text NOT NULL,
 body_kind varchar(20) NOT NULL CHECK(body_kind IN ('UNIQUE','FULL','PREVIEW')),
 occurred_at timestamptz NOT NULL, direction varchar(20) NOT NULL CHECK(direction IN ('INBOUND','OUTBOUND','OTHER')),
 actor_user_id uuid REFERENCES app_users(id), event_id uuid REFERENCES communication_events(id), UNIQUE(thread_id,message_key)
);
CREATE UNIQUE INDEX uq_graph_thread_internet_id ON graph_email_thread_messages(thread_id,internet_message_id) WHERE internet_message_id IS NOT NULL;
CREATE INDEX idx_graph_thread_message_time ON graph_email_thread_messages(thread_id,occurred_at DESC,id DESC);
ALTER TABLE tickets ADD COLUMN email_reply_assigned_at timestamptz;
