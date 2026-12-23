INSERT INTO app_modules(id,created_at,updated_at,version,code,name,system_module,active)
VALUES (gen_random_uuid(),now(),now(),0,'SALES_DOCUMENTS','Sales customers and estimates',true,true);

CREATE TABLE sales_company (
    singleton boolean PRIMARY KEY DEFAULT true CHECK(singleton),
    profile jsonb NOT NULL DEFAULT '{}',
    version bigint NOT NULL DEFAULT 0
);
INSERT INTO sales_company DEFAULT VALUES;
CREATE TABLE sales_customers (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    profile jsonb NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX sales_customer_recent ON sales_customers(updated_at DESC,id);
CREATE TABLE sales_estimates (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    serial_no bigint GENERATED ALWAYS AS IDENTITY UNIQUE,
    customer_id uuid NOT NULL REFERENCES sales_customers(id),
    billing jsonb NOT NULL,
    company jsonb NOT NULL,
    document jsonb NOT NULL,
    total numeric(26,2) NOT NULL CHECK(total>=0),
    status varchar(10) NOT NULL DEFAULT 'DRAFT' CHECK(status IN ('DRAFT','SENT','ACCEPTED','DECLINED')),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX sales_estimate_customer ON sales_estimates(customer_id);
