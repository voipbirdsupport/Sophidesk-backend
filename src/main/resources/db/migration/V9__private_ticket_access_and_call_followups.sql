ALTER TABLE tickets ADD COLUMN customer_owner_extension varchar(8);
CREATE INDEX idx_tickets_assignee_dept ON tickets(assigned_user_id,department_id);
CREATE INDEX idx_tasks_assignee_ticket ON ticket_tasks(assigned_user_id,ticket_id);
CREATE TABLE call_followups (
 event_id uuid PRIMARY KEY REFERENCES communication_events(id),
 ticket_id uuid NOT NULL REFERENCES tickets(id),
 task_id uuid NOT NULL REFERENCES ticket_tasks(id),
 user_id uuid NOT NULL REFERENCES app_users(id),
 created_at timestamptz NOT NULL DEFAULT now(),
 acknowledged_at timestamptz
);
CREATE INDEX idx_call_followups_pending ON call_followups(user_id,created_at,event_id) WHERE acknowledged_at IS NULL;
