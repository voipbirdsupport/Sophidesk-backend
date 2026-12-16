CREATE TABLE integration_configs (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 provider varchar(40) NOT NULL CHECK(provider IN ('THREE_CX','WHATSAPP_CLOUD','EMAIL_SMTP_IMAP','FACEBOOK_MESSENGER','INSTAGRAM','GENERIC_SOCIAL','ALI_SONS')),
 name varchar(120) NOT NULL, active boolean NOT NULL, department_id uuid REFERENCES departments(id), webhook_key_hash varchar(64),
 UNIQUE(provider,name), CHECK((provider='ALI_SONS')=(department_id IS NULL)),
 CHECK((provider='ALI_SONS')=(webhook_key_hash IS NULL))
);
CREATE TABLE integration_public_settings (
 integration_id uuid NOT NULL REFERENCES integration_configs(id) ON DELETE CASCADE,
 key_name varchar(64) NOT NULL, setting_value text NOT NULL, PRIMARY KEY(integration_id,key_name)
);
CREATE TABLE integration_credentials (
 integration_id uuid NOT NULL REFERENCES integration_configs(id) ON DELETE CASCADE,
 key_name varchar(64) NOT NULL, ciphertext text NOT NULL, PRIMARY KEY(integration_id,key_name)
);
