CREATE TABLE sales_invoice_schedules (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    source_invoice_id uuid UNIQUE REFERENCES sales_invoices(id) ON DELETE SET NULL,
    source_number bigint NOT NULL,
    customer_id uuid NOT NULL REFERENCES sales_customers(id),
    billing jsonb NOT NULL,
    company jsonb NOT NULL,
    document jsonb NOT NULL,
    payment_mode varchar(60) NOT NULL,
    total numeric(26,2) NOT NULL CHECK(total>0),
    due_days integer NOT NULL CHECK(due_days>=0),
    frequency varchar(12) NOT NULL CHECK(frequency IN ('WEEKLY','MONTHLY','QUARTERLY','YEARLY')),
    first_on date NOT NULL,
    next_on date NOT NULL,
    occurrence integer NOT NULL DEFAULT 0 CHECK(occurrence>=0),
    active boolean NOT NULL DEFAULT true
);
CREATE INDEX sales_invoice_schedules_due ON sales_invoice_schedules(next_on,id) WHERE active;

ALTER TABLE sales_invoices ADD COLUMN recurring_schedule_id uuid REFERENCES sales_invoice_schedules(id);
CREATE UNIQUE INDEX sales_invoices_schedule_occurrence ON sales_invoices(recurring_schedule_id,issued)
    WHERE recurring_schedule_id IS NOT NULL;
