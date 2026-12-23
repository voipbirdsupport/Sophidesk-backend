ALTER TABLE inventory_items DROP CONSTRAINT inventory_items_currency_check;
ALTER TABLE inventory_items ADD CONSTRAINT inventory_items_currency_check CHECK(currency IN ('AED','USD','INR','PKR'));
