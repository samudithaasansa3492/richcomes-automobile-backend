# Identity and staff administration handover

The backend provides staff login, employee management, role assignment, account enablement and last-active-owner protection. It uses database-backed permissions on each authenticated request. Customers and independent technical ADMIN accounts follow separate identity flows.

| Route | Authentication or authority | Expected behavior |
| --- | --- | --- |
| `POST /api/auth/login` | Public | Returns a short-lived RS256 token for an eligible account. Invalid credentials return 401. |
| `GET /api/auth/me` | Authenticated | Returns account identity, current roles and effective permissions. |
| `GET /api/employees` and `GET /api/employees/{id}` | `employee:read` | Reads employee metadata. A CASHIER with no applicable grant receives 403. |
| `POST /api/employees` | `employee:create` | Creates an employee. |
| `PUT /api/employees/{id}` | `employee:update` | Updates an employee. |
| `PATCH /api/employees/{id}/deactivate` | `employee:deactivate` | Applies access and last-owner safeguards. |
| `GET /api/accounts` and `GET /api/accounts/{id}` | `account:read` | Returns business account metadata. |
| `POST /api/accounts` | `account:create` | Creates a disabled business account. |
| `PUT /api/accounts/{id}/roles` | `account:manage` | Replaces supported business roles. |
| `PATCH /api/accounts/{id}/enable` or `/disable` | `account:manage` | Applies the guarded account lifecycle. |

API consumers should handle 400 for invalid requests, 401 for missing or invalid authentication, 403 for insufficient authority, 404 for missing resources, and 409 for conflicting state or last-owner protection. Disabled onboarding or missing role configuration can return 503. Login failures do not disclose whether a username exists.

Use [local synthetic accounts](intellij-local-test-accounts.md) for manual login checks and [test database safety](test-database-safety.md) for regression and PostgreSQL integration. Use the [first OWNER procedure](first-admin-provisioning.md) only as an approved operator. For rollout, review the [module access decisions](business-permission-controller-review.md), [customer proofing SOP](customer-identity-proofing-operations.md), and [release gates](merge-release-gates.md).
