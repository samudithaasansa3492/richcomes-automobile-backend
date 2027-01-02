-- Apply after restoring the synthetic archive, before opening the test database to the application.
DO $fixture$
BEGIN
    IF current_database() <> 'richcomes_context'
        OR current_user <> 'postgres'
        OR current_setting('garage.synthetic_fixture', true) IS DISTINCT FROM 'on'
        OR (inet_server_addr() IS NOT NULL AND inet_server_addr() <> inet '127.0.0.1')
        OR EXISTS (SELECT 1 FROM garage.vehicles)
        OR EXISTS (SELECT 1 FROM garage.user_accounts)
    THEN
        RAISE EXCEPTION 'Use an empty local synthetic test database';
    END IF;
END
$fixture$;

ALTER TABLE garage.vehicles
    ALTER COLUMN vehicle_type DROP NOT NULL,
    DROP CONSTRAINT vehicles_customer_id_fkey,
    ADD CONSTRAINT vehicles_customer_id_fkey
        FOREIGN KEY (customer_id) REFERENCES garage.customers(id) ON DELETE RESTRICT;
