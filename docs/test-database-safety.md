# Test database safety

Run default tests with the Maven Wrapper or the IDE test runner. Test startup selects the default `test` profile before configuration import. Tests use the fixed in-memory H2 database, explicit embedded H2 fixtures, or mocks. The `test` and `isolated-pg` profiles do not import `.env`. Keep shared database credentials out of test run configurations.

`DatabaseSafetyGuard` checks the profile, JDBC URL, driver, dialect, and schema generation mode before datasource initialization and again before ordinary Spring beans are created. It rejects alternate datasource targets and unsafe schema initialization overrides. Outside isolated H2, Hibernate schema changes are prohibited. Keep both safety checks enabled.

## PostgreSQL integration tests

Use Bash on Linux or WSL, a Java 21 JDK in `JAVA_HOME`, and native PostgreSQL 17 server and client tools on `PATH` (`initdb`, `pg_ctl`, `createdb`, `psql`, `pg_dump`, and `pg_restore`). Run as an ordinary user in a Git checkout without `.env` that includes the schema revision listed below. Windows developers can use a separate checkout and the Linux tools inside WSL.

### Recreate the synthetic fixture

Run the builder from the repository root with a new output path in an existing directory.

```sh
bash scripts/create-synthetic-garage-fixture.sh /tmp/richcomes-synthetic-garage.dump
```

The [fixture builder](../scripts/create-synthetic-garage-fixture.sh) initializes a private, socket-only cluster with a fresh database. It prepares the `garage` schema by applying the reviewed SQL from Git revision `e3aff35f810e0cb188d3e346fcff6336fd4b83cc` in numeric order with `psql`. This includes the startup guard's customer verification and recovery constraints, notification delivery columns, and UUID technician relationship. The builder reads those files directly from Git history.

The same SQL seeds the `OWNER`, `CASHIER`, `ADMIN`, and `CUSTOMER` roles, permission definitions (including `vehicle:read` and `report:read`), and role-to-permission mappings. Keep the seed mappings intact so the tests can verify both default access and delegated grants. The archive starts without user accounts or customer records. The tests create their own synthetic employees, customers, accounts, and access grants. Keep production credentials, real customer records, and private database backups out of this workflow.

Before export, the builder runs [Customer fixture SQL](../scripts/prepare-synthetic-customer-fixture.sql) in a single transaction with an explicit fixture session setting. It drops the historical `customer_type` and `city` columns on the empty test table and replaces the type-dependent NIC check with a nullable NIC format check. The Customer API tests can then insert a record with only name, mobile, and address. Rebuild archives made before this step. This SQL is for the disposable fixture only.

The builder exports schema and data using `pg_dump --format=custom --schema=garage --no-owner --no-acl` and removes the temporary cluster. The resulting `.dump` is ignored by Git. To rebuild it, use a new filename or remove your previous synthetic export. Keep `pg_dump` and `pg_restore` on the same major version for the export and validation.

### Run the checks

```sh
bash scripts/validate-spring-context-isolated.sh /path/to/synthetic-garage.dump
```

The optional second argument sets the local PostgreSQL port (default `15432`). The runner creates a fresh cluster and the `garage` schema before restoring objects into `richcomes_context`. It applies [restricted runtime grants](../scripts/setup-isolated-runtime-role.sql), verifies permitted and denied SQL operations in a rolled-back transaction, and runs `GarageApplicationTests`, `ServiceCategoryControllerTest`, `CashierPermissionPostgresIT`, and `CustomerPostgresIT`. The tests use the `isolated-pg` profile, a `richcomes_runtime` login on `127.0.0.1`, generated credentials, and the repository's test JWT keys. Never forward the loopback port to a shared database.

Use `./mvnw clean verify` (Windows `.\mvnw.cmd clean verify`) for manual Java 21 compilation, unit and H2 tests, and packaging. The standard Maven run skips the opt-in PostgreSQL tests. For backup and incident recovery, use the [database backup and restore guidance](database-backup-restore.md).
