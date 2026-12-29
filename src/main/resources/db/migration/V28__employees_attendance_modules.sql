CREATE TABLE workspace_features (
    code text PRIMARY KEY,
    enabled boolean NOT NULL
);
INSERT INTO workspace_features VALUES ('SALES',true),('EMPLOYEES',false),('ATTENDANCE',false);

CREATE TABLE employees (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid UNIQUE REFERENCES app_users(id),
    name varchar(150) NOT NULL CHECK (length(btrim(name))>0),
    email varchar(254),
    phone varchar(60),
    department varchar(120),
    job_title varchar(120),
    joined_on date NOT NULL,
    exited_on date CHECK (exited_on>=joined_on),
    notes varchar(4000),
    salary numeric(16,2) CHECK (salary>=0),
    currency char(3) NOT NULL DEFAULT 'AED',
    version bigint NOT NULL DEFAULT 0
);

CREATE TABLE employee_documents (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    employee_id uuid NOT NULL REFERENCES employees(id),
    filename varchar(180) NOT NULL,
    media_type varchar(40) NOT NULL,
    content bytea NOT NULL CHECK (octet_length(content) BETWEEN 1 AND 5242880),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX employee_documents_employee ON employee_documents(employee_id,created_at DESC);

CREATE TABLE attendance_office (
    singleton boolean PRIMARY KEY DEFAULT true CHECK(singleton),
    opens_at time NOT NULL DEFAULT '09:00',
    closes_at time NOT NULL DEFAULT '18:00',
    CHECK (opens_at<>closes_at)
);
INSERT INTO attendance_office DEFAULT VALUES;

CREATE TABLE attendance_shifts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    employee_id uuid NOT NULL REFERENCES employees(id),
    started_at timestamptz NOT NULL,
    ended_at timestamptz CHECK (ended_at>=started_at),
    office_opens time NOT NULL,
    office_closes time NOT NULL
);
CREATE UNIQUE INDEX attendance_one_open_shift ON attendance_shifts(employee_id) WHERE ended_at IS NULL;
CREATE INDEX attendance_started ON attendance_shifts(started_at);

CREATE TABLE attendance_events (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    shift_id uuid NOT NULL REFERENCES attendance_shifts(id),
    action varchar(12) NOT NULL CHECK (action IN ('CLOCK_IN','BREAK','RESUME','CLOCK_OUT')),
    occurred_at timestamptz NOT NULL,
    latitude double precision NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude double precision NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    accuracy double precision NOT NULL CHECK (accuracy>=0 AND accuracy<='100000'::double precision)
);
CREATE INDEX attendance_events_shift ON attendance_events(shift_id,id);
