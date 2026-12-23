ALTER TABLE integration_configs ADD COLUMN archived boolean NOT NULL DEFAULT false;
UPDATE integration_configs i SET archived=true,name='Archived '||i.id
 WHERE NOT active AND NOT EXISTS(SELECT 1 FROM integration_public_settings s WHERE s.integration_id=i.id)
 AND NOT EXISTS(SELECT 1 FROM integration_credentials c WHERE c.integration_id=i.id)
 AND EXISTS(SELECT 1 FROM audit_events a WHERE a.entity_id=i.id AND a.action='DEACTIVATE_AND_CLEAR');

CREATE TABLE ai_prompts (
 integration_id uuid PRIMARY KEY REFERENCES integration_configs(id),
 provider varchar(20) NOT NULL, model varchar(100) NOT NULL, instructions text NOT NULL,
 catalog boolean NOT NULL, enabled boolean NOT NULL, account text NOT NULL,
 revision uuid NOT NULL
);
CREATE TABLE ai_turns (
 seq bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 integration_id uuid NOT NULL REFERENCES integration_configs(id),
 department_id uuid NOT NULL REFERENCES departments(id),
 sender varchar(20) NOT NULL, account text NOT NULL, message_key varchar(128) NOT NULL,
 body text NOT NULL, occurred_at timestamptz NOT NULL, revision uuid NOT NULL,
 state text NOT NULL DEFAULT 'READY', updated_at timestamptz NOT NULL DEFAULT now(),
 reply text, ticket_id uuid REFERENCES tickets(id),
 UNIQUE(integration_id,message_key)
);
CREATE INDEX ai_pending ON ai_turns(state,seq);
CREATE INDEX ai_thread ON ai_turns(integration_id,sender,seq);
CREATE INDEX ai_handoff ON ai_turns(ticket_id) WHERE ticket_id IS NOT NULL;
