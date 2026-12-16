-- Optional explicit reminder; otherwise an existing due date is the reminder time.
ALTER TABLE ticket_tasks ADD COLUMN remind_at timestamptz;
ALTER TABLE ticket_tasks ADD COLUMN reminder_acknowledged_at timestamptz;
ALTER TABLE ticket_tasks ADD CONSTRAINT task_reminder_before_due
 CHECK (remind_at IS NULL OR due_at IS NULL OR remind_at <= due_at);
CREATE INDEX idx_task_reminders_due ON ticket_tasks ((coalesce(remind_at,due_at)),id)
 WHERE status IN ('OPEN','IN_PROGRESS') AND reminder_acknowledged_at IS NULL;
CREATE INDEX idx_ticket_department_priority ON tickets(department_id,priority,created_at DESC,id);
CREATE INDEX idx_active_ticket_assignee ON tickets(assigned_user_id,department_id)
 WHERE status IN ('OPEN','IN_PROGRESS');
CREATE INDEX idx_active_task_assignee ON ticket_tasks(assigned_user_id,ticket_id)
 WHERE status IN ('OPEN','IN_PROGRESS');
-- Clean obsolete active assignments inherited from earlier releases. Historical tasks stay intact.
UPDATE ticket_tasks k SET assigned_user_id=NULL,updated_at=now(),version=k.version+1
 FROM tickets t WHERE k.ticket_id=t.id AND k.status IN ('OPEN','IN_PROGRESS')
 AND k.assigned_user_id IS NOT NULL AND NOT EXISTS (
 SELECT 1 FROM app_users u JOIN user_departments ud ON ud.user_id=u.id
 WHERE u.id=k.assigned_user_id AND u.active AND u.deleted_at IS NULL AND ud.department_id=t.department_id);
UPDATE tickets t SET assigned_user_id=NULL,updated_at=now(),version=t.version+1
 WHERE t.status IN ('OPEN','IN_PROGRESS') AND t.assigned_user_id IS NOT NULL AND NOT EXISTS (
 SELECT 1 FROM app_users u JOIN user_departments ud ON ud.user_id=u.id
 WHERE u.id=t.assigned_user_id AND u.active AND u.deleted_at IS NULL AND ud.department_id=t.department_id);
