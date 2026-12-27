# Identity and access foundation

The backend owns application identities in the PostgreSQL `garage` schema. Spring Security authenticates those identities with the [JWT flow](auth-jwt.md).

## Identity and access data

- `user_accounts` stores the account ID, normalized username, password hash, enabled state, identity kind and credential version. Account IDs are BIGINT. Employee IDs are UUIDs and must remain distinct from account or audit actor IDs.
- A business account references one employee and uses the OWNER or CASHIER role. A customer account references one customer and uses the CUSTOMER role. A technical ADMIN account has neither link. Employee position alone grants no access.
- Usernames are lowercased and trimmed. The account rule accepts 3–80 ASCII letters, digits, dots, underscores and hyphens, starting with a letter or digit.
- Accounts link to roles through `user_account_roles` and roles link to permissions through `role_permissions`. Individual grants in `account_permissions` are filtered by the current [CASHIER policy](owner-cashier-module-permission-policy.md). Codes and join rows are unique.
- Shared employees, roles and permissions are never cascade-deleted with an account. The mappings use lazy relations and explicit fetch graphs for authentication.
- JPA callbacks track account creation and updates. Authorized native maintenance that changes account data must account for timestamps and preserve access-control invariants.

## Credentials and lifecycle

New business and customer accounts start disabled. Strict eligibility checks apply to enabling and login. The account service normalizes the username, validates assigned roles, and encodes passwords with BCrypt. Password inputs must be 15–72 Java characters and at most 72 UTF-8 bytes. Entities with stored hashes must remain internal to the API. See [account management](account-management.md), [customer proofing](verified-customer-onboarding.md), and [technical recovery](developer-identity-recovery.md) for lifecycle details.

Database grants must keep account data and identity sequences private to authorized server roles. Preserve row-level security where configured and avoid browser policies or direct grants that expose password hashes or recovery state. The application requires a compatible, externally prepared schema.

## Validation

```sh
./mvnw -Dtest=IdentityModelTest,IdentityPersistenceTest,UserAccountServiceTest test
```

The persistence tests use private in-memory H2 and cover uniqueness, associations, timestamps, access queries and non-cascading deletion. The service tests use mocked repositories and cover validation and password encoding. Test PostgreSQL constraints and grants separately with approved synthetic fixtures. See [test database safety](test-database-safety.md).
