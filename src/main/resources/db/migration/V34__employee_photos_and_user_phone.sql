ALTER TABLE app_users ADD COLUMN phone varchar(60);

CREATE TABLE employee_photos (
    employee_id uuid PRIMARY KEY REFERENCES employees(id) ON DELETE CASCADE,
    media_type text NOT NULL CHECK (media_type IN ('image/jpeg','image/png')),
    content bytea NOT NULL CHECK (octet_length(content) BETWEEN 1 AND 2097152)
);
