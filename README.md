# Richcomes Automobile Garage Backend

Java 21 and Spring Boot REST API for garage operations. Spring MVC serves the API, Spring Security handles RS256 bearer authentication and authorization, and Spring Data JPA/Hibernate persists application data in the PostgreSQL `garage` schema.

| Area | Covers |
| --- | --- |
| Identity and access | Staff and customer accounts, roles, permissions, verified onboarding, and email recovery |
| Garage operations | Employees, customers, vehicles, appointments, service jobs, and service history |
| Inventory and finance | Stock, suppliers, goods receipts, billing, and reporting |
| Operational support | Reminders, email and SMS notifications, and audit events |

The application uses a pre-provisioned PostgreSQL schema and a dedicated, least-privilege database role. Startup checks database configuration and required schema features. Hibernate schema generation is disabled for runtime PostgreSQL.

## Run the backend

1. Select a Java 21 JDK. The Maven Wrapper is included.
2. Prepare an approved development PostgreSQL database with a compatible `garage` schema and the required role and permission seeds. Use a disposable local database for development and testing. The repository does not ship a PostgreSQL schema installer.
3. Use [`.env.example`](.env.example) to set the application database connection, JWT issuer and audience, and one matching RSA key pair. Set database and JWT values in a private local `.env` or in the process environment. Set optional recovery and delivery values through the deployment environment and keep those features disabled until their dependencies are configured and approved.
4. Run the application from the project root.

   ```sh
   ./mvnw spring-boot:run
   ```

   On Windows, use `.\mvnw.cmd spring-boot:run`. The default port is `8080`.

`GET /actuator/health/liveness` and `GET /actuator/health/readiness` expose minimal health information. Obtain an access token from `POST /api/auth/login` and send it in the `Authorization: Bearer <token>` header. `GET /api/auth/me` returns the current identity and permissions. Creating the first business OWNER is a separate, [operator-approved procedure](docs/first-admin-provisioning.md).

## Test

Run `./mvnw test` (Windows `.\mvnw.cmd test`) for the default suite. The suite uses mocks or isolated H2 fixtures. PostgreSQL integration tests are opt-in and require a compatible synthetic archive. [Test database safety](docs/test-database-safety.md) documents the runner and fixture requirements. [Local test accounts](docs/intellij-local-test-accounts.md) covers manual JWT checks.

## Reference

- [Identity model](docs/auth-foundation.md), [JWT and API access](docs/auth-jwt.md), [roles and permissions](docs/role-model.md), and [account management](docs/account-management.md)
- [Customer onboarding](docs/verified-customer-onboarding.md) and [verified-email recovery](docs/developer-identity-recovery.md)
- [Module permission review](docs/business-permission-controller-review.md), [audit contract](AUDIT_INTEGRATION_CONTRACT.md), and [history, notification, and reporting contracts](MEMBER06_INTEGRATION_CONTRACTS.md)
- [Database backup and restore](docs/database-backup-restore.md) and [release gates](docs/merge-release-gates.md)
