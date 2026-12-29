CREATE TABLE employee_salary_increments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    employee_id uuid NOT NULL REFERENCES employees(id),
    amount numeric(16,2) NOT NULL CHECK (amount > 0),
    effective_on date NOT NULL,
    previous_salary numeric(16,2) NOT NULL CHECK (previous_salary >= 0),
    new_salary numeric(16,2) NOT NULL CHECK (new_salary = previous_salary + amount),
    currency char(3) NOT NULL,
    recorded_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX employee_salary_increments_history
    ON employee_salary_increments(employee_id, effective_on DESC, recorded_at DESC, id);
