-- Store the message before advancing IMAP UID, then resolve its customer identity.
CREATE TABLE email_identity_jobs (
 source_key varchar(100) NOT NULL, external_event_id varchar(200) NOT NULL,
 department_id uuid NOT NULL REFERENCES departments(id), subject varchar(250) NOT NULL,
 sender varchar(254) NOT NULL, recipient varchar(250), message_body text, occurred_at timestamptz NOT NULL,
 status varchar(20) NOT NULL DEFAULT 'READY' CHECK(status IN ('READY','PROCESSING','RETRY','SUCCEEDED')),
 attempts integer NOT NULL DEFAULT 0 CHECK(attempts>=0), next_attempt_at timestamptz NOT NULL DEFAULT now(),
 lease_token uuid, lease_until timestamptz, ticket_id uuid REFERENCES tickets(id), last_error varchar(80),
 PRIMARY KEY(source_key,external_event_id),
 CHECK((status='PROCESSING')=(lease_token IS NOT NULL AND lease_until IS NOT NULL)),
 CHECK((status='SUCCEEDED')=(ticket_id IS NOT NULL))
);
CREATE INDEX idx_email_identity_due ON email_identity_jobs(status,next_attempt_at,lease_until);
