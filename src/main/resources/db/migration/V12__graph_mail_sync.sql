-- Graph delta cursor is separate from legacy IMAP UID state. Existing migrations are unchanged.
CREATE TABLE graph_mail_sync (
    integration_id uuid NOT NULL REFERENCES integration_configs(id),
    mailbox_key varchar(64) NOT NULL,
    cursor_url text NOT NULL,
    not_before timestamptz NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY(integration_id,mailbox_key)
);
