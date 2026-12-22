-- Only installations without any store need a starting location.
INSERT INTO garage.store_locations (store_code, store_name)
SELECT 'MAIN', 'Main Store'
WHERE NOT EXISTS (SELECT 1 FROM garage.store_locations);
