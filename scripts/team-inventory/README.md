# Local inventory setup

Use Git Bash with PostgreSQL 17. Create a dedicated local development database first or use your existing local team database. Back up existing work. From the backend root run

    bash scripts/team-inventory/setup.sh

Enter the database, port, local schema owner and confirmation. Enter your local password at the psql prompt. Defaults are richcomes_dev, 5432 and postgres. Use only a trusted local development database. No credentials are stored here.

The transaction creates missing inventory tables in garage and adds catalogue and receipt fields to a compatible existing base. It adds the MAIN store and ten vehicle options when missing. It leaves existing business records alone. Duplicate codes or invoices, inactive MAIN or incompatible structures may require manual review. Never reset a teammate's database to resolve an error.

For a read-only check run

    bash scripts/team-inventory/setup.sh check

Choose the backend runtime user to check read access and visible reference data. This does not test writes or every constraint. If you use a separate runtime role, apply the team's approved schema, table, identity sequence and RLS permissions for that role. This setup does not grant privileges or change policies.

Use the same local DB in your backend configuration. A blank DB with these 12 tables alone cannot start the full application. Provision the team's shared base schema, customer verification and recovery constraints, accounts and local configuration separately. Keep the startup guard enabled. Git does not run setup automatically or sync records. No Flyway history or personal data is included.
