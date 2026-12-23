ALTER TABLE sales_estimates DROP CONSTRAINT sales_estimates_status_check;
ALTER TABLE sales_estimates ADD CONSTRAINT sales_estimates_status_check
    CHECK (status IN ('DRAFT','SENT','ACCEPTED','DECLINED','INVOICED'));

CREATE TABLE sales_invoices (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    serial_no bigint GENERATED ALWAYS AS IDENTITY UNIQUE,
    estimate_id uuid UNIQUE REFERENCES sales_estimates(id),
    customer_id uuid NOT NULL REFERENCES sales_customers(id),
    billing jsonb NOT NULL,
    company jsonb NOT NULL,
    document jsonb NOT NULL,
    issued date NOT NULL,
    due date NOT NULL CHECK(due>=issued),
    payment_mode varchar(60) NOT NULL DEFAULT '',
    total numeric(26,2) NOT NULL CHECK(total>0),
    paid numeric(26,2) NOT NULL DEFAULT 0 CHECK(paid BETWEEN 0 AND total),
    sent boolean NOT NULL DEFAULT false,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX sales_invoice_customer ON sales_invoices(customer_id);
CREATE TABLE sales_payments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    invoice_id uuid NOT NULL REFERENCES sales_invoices(id),
    amount numeric(26,2) NOT NULL CHECK(amount>0),
    paid_on date NOT NULL,
    method varchar(60) NOT NULL,
    reference varchar(120),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX sales_payments_invoice ON sales_payments(invoice_id,paid_on);
