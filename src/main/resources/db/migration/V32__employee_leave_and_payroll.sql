ALTER TABLE employees ADD COLUMN bank_details_encrypted text;

CREATE TABLE employee_leave_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    employee_id uuid NOT NULL REFERENCES employees(id),
    kind text NOT NULL CHECK (kind IN ('ANNUAL','SICK','UNPAID','OTHER')),
    starts_on date NOT NULL,
    ends_on date NOT NULL CHECK (ends_on >= starts_on AND ends_on - starts_on < 366),
    note varchar(500),
    status text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    requested_at timestamptz NOT NULL DEFAULT now(),
    reviewed_at timestamptz,
    reviewed_by uuid REFERENCES app_users(id),
    CHECK ((status = 'PENDING') = (reviewed_at IS NULL AND reviewed_by IS NULL))
);
CREATE INDEX employee_leave_period ON employee_leave_requests(employee_id,starts_on,ends_on);
CREATE INDEX employee_leave_inbox ON employee_leave_requests(status,requested_at DESC);

CREATE TABLE employee_payroll (
    employee_id uuid NOT NULL REFERENCES employees(id),
    period date NOT NULL CHECK (extract(day FROM period)=1),
    currency char(3) NOT NULL,
    amount numeric(16,2) NOT NULL CHECK (amount>=0),
    paid_on date,
    version bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (employee_id,period)
);
