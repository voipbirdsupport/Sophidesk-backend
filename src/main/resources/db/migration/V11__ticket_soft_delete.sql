-- Soft-deletion preserves communications, tasks and webhook deduplication receipts.
ALTER TABLE tickets ADD COLUMN deleted_at timestamptz;
ALTER TABLE tickets ADD COLUMN deleted_by uuid REFERENCES app_users(id);
ALTER TABLE tickets ADD CONSTRAINT chk_ticket_delete_actor CHECK((deleted_at IS NULL)=(deleted_by IS NULL));
CREATE INDEX idx_live_ticket_dept_phone ON tickets(department_id,phone,created_at DESC) WHERE deleted_at IS NULL AND status IN ('OPEN','IN_PROGRESS');
