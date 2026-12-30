CREATE TABLE attendance_reentry (
    employee_id uuid NOT NULL REFERENCES employees(id),
    attendance_date date NOT NULL,
    granted_by uuid NOT NULL REFERENCES app_users(id),
    reason varchar(500) NOT NULL CHECK (length(btrim(reason)) > 0),
    granted_at timestamptz NOT NULL DEFAULT now(),
    consumed_at timestamptz,
    PRIMARY KEY (employee_id, attendance_date)
);
