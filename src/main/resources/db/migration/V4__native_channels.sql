CREATE UNIQUE INDEX uq_active_ali_sons ON integration_configs(provider) WHERE active AND provider='ALI_SONS';
CREATE TABLE meta_delivery_events (
    integration_id uuid NOT NULL REFERENCES integration_configs(id),
    provider_message_id varchar(512) NOT NULL,
    status varchar(30) NOT NULL,
    occurred_at timestamptz NOT NULL,
    PRIMARY KEY(integration_id,provider_message_id,status,occurred_at)
);
CREATE TABLE email_sync_state (
    integration_id uuid NOT NULL REFERENCES integration_configs(id),
    mailbox_key varchar(64) NOT NULL,
    uid_validity bigint NOT NULL CHECK(uid_validity>0),
    last_uid bigint NOT NULL CHECK(last_uid>=0),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY(integration_id,mailbox_key,uid_validity)
);
