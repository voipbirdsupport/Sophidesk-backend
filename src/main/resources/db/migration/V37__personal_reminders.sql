CREATE TABLE personal_reminders (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES app_users(id),
    title varchar(250) NOT NULL CHECK (length(btrim(title)) > 0),
    remind_at timestamptz NOT NULL,
    acknowledged_at timestamptz
);
CREATE INDEX personal_reminders_active ON personal_reminders(user_id, remind_at, id)
    WHERE acknowledged_at IS NULL;
