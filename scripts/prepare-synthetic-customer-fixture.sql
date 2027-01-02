-- Run only against the empty, disposable richcomes_fixture database before export.
DO $fixture$
BEGIN
    IF current_database() <> 'richcomes_fixture'
        OR current_user <> 'postgres'
        OR current_setting('garage.synthetic_fixture', true) IS DISTINCT FROM 'on'
        OR (inet_server_addr() IS NOT NULL AND inet_server_addr() <> inet '127.0.0.1')
        OR EXISTS (SELECT 1 FROM garage.customers)
        OR EXISTS (SELECT 1 FROM garage.user_accounts)
    THEN
        RAISE EXCEPTION 'Use a fresh local synthetic fixture with no customer or account data';
    END IF;
END
$fixture$;

ALTER TABLE garage.customers
    DROP CONSTRAINT chk_customer_nic_rule,
    DROP COLUMN customer_type,
    DROP COLUMN city,
    ADD CONSTRAINT chk_customer_nic_format
        CHECK (nic IS NULL OR nic ~ '^([0-9]{9}[VvXx]|[0-9]{12})$');
