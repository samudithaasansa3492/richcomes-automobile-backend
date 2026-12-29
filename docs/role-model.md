# Staff and customer access model

| Identity | Access |
| --- | --- |
| OWNER | Business administration through explicitly assigned business permissions |
| CASHIER | Operational permissions approved by OWNER and explicitly delegated to the account |
| ADMIN | Technical recovery through an independent technical account |
| CUSTOMER | The customer's own profile and approved self-service operations |
| TECHNICIAN | Employee position for job assignments. It grants no login or system role. |

## Account and role boundaries

The staff account API assigns only OWNER and CASHIER. It excludes independent technical ADMIN accounts. Account creation, enablement, role reassignment and login reject technicians. Account creation and employee position updates serialize on the OWNER role lock. A linked account prevents changing that employee to TECHNICIAN.

An ADMIN has no effective business permission, even with an accidental direct grant. Independent technical accounts must have only the ADMIN role to authenticate. The trusted operator provisions these through `DeveloperAdminCommand`. See [developer identity and recovery](developer-identity-recovery.md).

An OWNER has explicit business permissions and is subject to the last-active-owner safeguard. `FirstAdminCommand` is the existing entry point for the [first OWNER procedure](first-admin-provisioning.md). It requires the literal confirmation `CREATE FIRST OWNER`.

A CASHIER has no blanket business grants. High-impact permissions and sensitive data stay outside its allowlist. See the [delegation policy](owner-cashier-module-permission-policy.md). CUSTOMER uses a separate [proofing and onboarding workflow](verified-customer-onboarding.md).

Deployment, database administration, and backup custody require separate operator access. Application ADMIN cannot impersonate an OWNER or gain access to shell, SQL, credentials or backups through the API.

## Verification

From a clean checkout of the reviewed commit with Java 21 configured in `JAVA_HOME`:

```sh
bash scripts/validate-role-separation.sh <full-reviewed-commit-sha>
```

The script verifies the checkout, compiles, and checks the results of 12 named Java/H2 test classes. Validate PostgreSQL constraints and permissions, overlapping OWNER operations, and signed JWT access separately in the [isolated test environment](test-database-safety.md).

Employee position `OWNER` and API codes `LAST_ACTIVE_OWNER`, `OWNER_ROLE_NOT_CONFIGURED`, and `OWNER_ALREADY_EXISTS` use the business role vocabulary.
