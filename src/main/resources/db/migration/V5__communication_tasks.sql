-- Provider deliveries are unique per integration, not per ticket.
CREATE TABLE communication_receipts (
 source_key varchar(100) NOT NULL, external_event_id varchar(200) NOT NULL,
 event_fingerprint varchar(64) NOT NULL, ticket_id uuid REFERENCES tickets(id),
 event_id uuid UNIQUE REFERENCES communication_events(id),
 task_id uuid UNIQUE REFERENCES ticket_tasks(id) ON DELETE SET NULL,
 PRIMARY KEY(source_key,external_event_id)
);
-- Preserve idempotency for tickets created before this migration.
INSERT INTO communication_receipts(source_key,external_event_id,event_fingerprint,ticket_id)
 SELECT source_key,external_event_id,event_fingerprint,id FROM tickets;
ALTER TABLE communication_events ADD COLUMN channel varchar(20);
UPDATE communication_events e SET channel=t.channel FROM tickets t WHERE e.ticket_id=t.id;
ALTER TABLE communication_events ALTER COLUMN channel SET NOT NULL;
ALTER TABLE communication_events ADD CONSTRAINT communication_channel_check CHECK(channel IN ('CALL','WHATSAPP','EMAIL','SOCIALMEDIA'));
ALTER TABLE ticket_tasks ADD COLUMN communication_event_id uuid UNIQUE REFERENCES communication_events(id);
CREATE INDEX idx_ticket_active_phone ON tickets(department_id,phone,created_at DESC) WHERE status IN ('OPEN','IN_PROGRESS');
CREATE INDEX idx_ticket_active_email ON tickets(department_id,lower(email),created_at DESC) WHERE status IN ('OPEN','IN_PROGRESS');
CREATE INDEX idx_ticket_active_handle ON tickets(department_id,source_key,contact_handle,created_at DESC) WHERE status IN ('OPEN','IN_PROGRESS');
