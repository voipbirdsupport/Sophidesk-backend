INSERT INTO app_modules(id,created_at,updated_at,version,code,name,system_module,active)
VALUES (gen_random_uuid(),now(),now(),0,'INVENTORY','Inventory',true,true)
ON CONFLICT (code) DO NOTHING;

CREATE TABLE inventory_items (
    id uuid PRIMARY KEY,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    version bigint NOT NULL,
    product varchar(160) NOT NULL CHECK (btrim(product) <> ''),
    currency varchar(3) NOT NULL CHECK (currency IN ('AED','USD','PKR')),
    rate numeric(14,2) NOT NULL CHECK (rate >= 0 AND rate <> 'NaN')
);
CREATE UNIQUE INDEX uq_inventory_product_currency ON inventory_items(lower(product), currency);
CREATE INDEX idx_inventory_recent ON inventory_items(created_at DESC, id DESC);
