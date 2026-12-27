# Test database safety

Run default tests with the Maven Wrapper or the IDE test runner. Test startup selects the default `test` profile before configuration import. Tests use the fixed in-memory H2 database, explicit embedded H2 fixtures, or mocks. The `test` and `isolated-pg` profiles do not import `.env`. Keep shared database credentials out of test run configurations.

`DatabaseSafetyGuard` checks the profile, JDBC URL, driver, dialect, and schema generation mode before datasource initialization and again before ordinary Spring beans are created. It rejects alternate datasource targets and unsafe schema initialization overrides. Outside isolated H2, Hibernate schema changes are prohibited. Keep both safety checks enabled.

## PostgreSQL integration tests

Use a POSIX shell, a Java 21 JDK in `JAVA_HOME`, and native PostgreSQL server and client tools on `PATH`. Use a checkout without `.env`. Supply a trusted PostgreSQL custom-format archive with the compatible `garage` schema, synthetic role and permission seed data, and no user accounts or real customer data.

```sh
bash scripts/validate-spring-context-isolated.sh /path/to/synthetic-garage.dump
```

The optional second argument sets the local PostgreSQL port (default `15432`). The runner creates a fresh cluster, restores the fixture, and runs `GarageApplicationTests`, `ServiceCategoryControllerTest`, and `CashierPermissionPostgresIT`. It uses the `isolated-pg` profile, the `richcomes_context` database on `127.0.0.1`, synthetic credentials, and the repository's test JWT keys. The normal Maven run skips these opt-in tests. Never forward the loopback port to a shared database.

The PostgreSQL path checks the real startup schema guard and database behavior. The H2 suite covers a different scope. For backup and incident recovery, use the [database backup and restore guidance](database-backup-restore.md).
