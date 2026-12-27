# OWNER → CASHIER business permission delegation

## Goal
Each individual CASHIER account starts with no new business-module permissions. OWNER may grant or revoke **specific actions for specific cashier accounts**. CASHIER cannot delegate, modify its own access, read audit logs, manage employee/identity accounts, or acquire any developer ADMIN privileges.

## Delegation API

- `GET /api/accounts/{cashierAccountId}/permissions` — OWNER-only; lists explicit CASHIER business grants.
- `PUT /api/accounts/{cashierAccountId}/permissions` — OWNER-only; body `{"permissionCode":"vehicle:read","enabled":true}` grants a single permission. `enabled:false` revokes it. The path account ID is taken from the URL; actor ID is taken from the validated JWT, never the request body.
- Both require `permission:delegate` and role `OWNER` at service layer. The OWNER must also hold the permission being delegated. A target must have exactly the `CASHIER` business role; granting requires it be active and enabled.
- Changes acquire the shared OWNER role lock, update `account_permissions` and append a `garage.account_permission_audit` row (actor, target, exact code, grant/revoke, timestamp) in one transaction. Idempotent re-submission does not create extra audit events.
- JWT role/permission claims are ignored; each authenticated request reloads the account permissions from the DB. Revocation is enforced on the next request.

## Route permission review

The route inventory below records the original review. Check [SecurityConfig](../src/main/java/com/richcomes/garage/auth/config/SecurityConfig.java) and [CashierDelegatablePermissions](../src/main/java/com/richcomes/garage/auth/security/CashierDelegatablePermissions.java) for current coverage and approved grants.

| Module | Action → permission |
| --- | --- |
| Customer | existing `customer:register`, `customer:read`, `customer:manage` |
| Vehicle | GET `vehicle:read`; POST `vehicle:create`; PUT/PATCH `vehicle:update` |
| Appointments | GET `appointment:read`; POST `appointment:create`; PATCH status actions `appointment:manage` |
| Inventory suppliers/categories/items/GRN | GET `inventory:read`; POST draft/create `inventory:create`; existing PUT/PATCH `inventory:update` |
| Service categories/items/jobs/job-items/job-parts | GET `service:read`; POST `service:create`; PUT/PATCH `service:update`; DELETE `service:delete` |
| Billing | GET invoice `billing:read`; POST calculation `billing:calculate` |
| Reports | JSON dashboards/analytics `report:read`; listed PDF exports `report:export` |
| Service history | GET `history:read`; POST `history:create`; PATCH `history:update`; DELETE `history:delete` |
| Reminders | GET `reminder:read`; POST `reminder:create`; PATCH `reminder:manage`; DELETE `reminder:delete` |
| Notifications | GET `notification:read`; POST send/retry `notification:send`; DELETE `notification:delete` |
| Audit trails | GET `audit:read` — **OWNER only and never CASHIER-delegatable** |

`employee:*`, `account:*`, `permission:delegate`, `audit:read`, `technical:recovery` and `customer:self` are not cashier-delegatable. CUSTOMER uses its own identity on approved self-service routes. Technical ADMIN stays limited to technical recovery.

Keep new methods denied until the module owner approves their access and tests cover the exact method and route.

## Validation and safety

- Verify `account_permission_audit` enables RLS and excludes PUBLIC and browser-role access.
- Run the Java authorization tests and the [isolated PostgreSQL context runner](test-database-safety.md) with synthetic role and permission seeds. Confirm restrictions on financial data and destructive actions with the relevant stakeholders.

## Role change and account disable safeguards

A staff account's previously delegated permissions must never reactivate accidentally after it is reassigned between `CASHIER` and `OWNER`, or disabled and subsequently re-enabled. The business account service now revokes all direct permissions when the role set **actually changes** or an account is disabled, and writes a distinct `account_permission_audit` revocation record (actor, target, permission and time) for every removed grant in the same database transaction. Assigning an unchanged role set does not remove valid grants. Re-enabling a cashier requires the OWNER to grant necessary business permissions explicitly again.

## OWNER-only administration hardening and database-level validation

Security policy now **completely ignores shared role permissions for non-OWNER business accounts**. A CASHIER receives effective permissions only from the explicit per-account allowlist and is therefore denied even if someone accidentally gives the CASHIER role `employee:read`, `employee:create`, `account:manage`, `permission:delegate` or `audit:read`. The OWNER still receives the explicitly seeded role permissions; CUSTOMER and technical ADMIN retain their distinct deny-by-default identity boundaries. New JWT filter and pure policy tests guard this.

The **opt-in `CashierPermissionPostgresIT`** is selected only by `scripts/validate-spring-context-isolated.sh`, with `RICHCOMES_LOCAL_PG_TESTS=YES` and a fresh localhost-bound, throwaway `richcomes_context` PostgreSQL database. Before writes, the test also checks the actual JDBC URL is the named local database. It validates real JPA join rows and audit events for grant, idempotent replay, rollback, revoke, and disable/re-enable revocation. Its own environment guard prevents inadvertent execution in routine Maven runs.

## JWT authorization with PostgreSQL

The opt-in `CashierPermissionPostgresIT` now also uses a signed bearer token, the **real Spring Security filter chain**, and the real `GET /api/v1/vehicles` Controller backed by the disposable PostgreSQL database. It verifies an existing token is **403 before grant**, **200 after committed OWNER grant**, **200 after a rolled-back revoke**, **403 after committed revoke**, **401 while the account is disabled**, and **403 after re-enable without a renewed grant**. No permission values are trusted from JWT claims. Run the isolated context runner on the reviewed revision to verify those outcomes.


## High-impact permissions

Pending the respective business owners' explicit approval, nine sensitive authorities are **not delegatable to CASHIER** even where an accidental shared-role or previously persisted account-level grant exists: `customer:read`, `customer:manage`, `billing:read`, `report:read`, `report:export`, `service:delete`, `history:delete`, `reminder:delete`, `notification:delete`. OWNER keeps these existing seeded rights; Spring Security continues to route-protect their endpoints. The OWNER can still remove a pre-existing grant for one of those nine exact codes through the audited delegation API, but cannot grant it anew. Other individually approved operational permissions, including `vehicle:read`, remain available to delegate.

This block is conservative **until business policy approval**, not a substitute for review of remaining PII visibility or outbound notification/reminder sends. Verify rejected grants, stale direct grants, JWT denial and audited cleanup in each relevant release.
