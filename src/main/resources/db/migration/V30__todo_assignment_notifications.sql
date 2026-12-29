ALTER TABLE workspace_todo_assignees
    ADD COLUMN notified_at timestamptz,
    ADD COLUMN read_at timestamptz;

CREATE INDEX workspace_todo_assignees_notifications
    ON workspace_todo_assignees(user_id,notified_at DESC,todo_id)
    WHERE notified_at IS NOT NULL;
