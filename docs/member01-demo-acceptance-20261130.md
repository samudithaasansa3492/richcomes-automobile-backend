# Member01 — Deadline demo and acceptance checklist

**Scope:** local disposable demonstration of Employee, Account, Role, Permission and JWT behavior. Not a production rollout. [Combined engineering evidence](member01-final-engineering-handover-20261130.md) records the exact accepted CI snapshot; the manual steps below are prepared, not independently executed on the student's computer.

## Current source status
The pinned combined source tree is now identical to the merged protected main at `e3aff35f810e0cb188d3e346fcff6336fd4b83cc`. The 54-request [independent Python HTTP acceptance](member01-final-http-acceptance-evidence-20261130.md) passed in isolated CI; the manual demo is still unexecuted on the student's computer. Keep the historical exact checkout pin for reproducibility.

## 1. Safe setup

Use a separate clean checkout of validation branch `validation/member01-post-pr88-combined`, pinned to commit `e4a63357c214188d9dad51dc17ea29b4e3d9a3f8`. Do not merge this branch. Use WSL/Linux with Docker Compose v2, OpenSSL, curl and Python 3. Do not use a real .env, Supabase URL, real credentials or personal data. The existing team-dev script uses a fixed Compose project name per OS user and a fixed local state directory; if another teammate/demo fixture is running under that user, stop and coordinate before starting a new fixture. Never remove somebody else's data.

From the clean validation checkout, after confirming there is no existing fixture to preserve:

```bash
git rev-parse HEAD
bash scripts/team-dev.sh up
bash scripts/team-dev.sh verify
bash scripts/seed-team-dev-accounts.sh create
```

Wait for readiness before seeding; if verify fails, inspect local logs and resolve the failure, do not change authorization or enable shared Flyway. If already seeded in this exact disposable fixture use the seed script's verify mode instead. The database is private Docker tmpfs; the backend is loopback port 18080 by default. Use the private randomly generated local credentials file identified by the seed script. Never include passwords or JWTs in screenshots, screen sharing, exported Postman collections, Git or chat.

## 2. Core demonstration (Postman or equivalent HTTP client)

Base URL: http://127.0.0.1:18080 (default). Store tokens in private local variables only. Clear them after the session. Expected statuses are acceptance criteria, not a new execution report.

| Step | Request | Expected result |
| --- | --- | --- |
| 1 | GET /actuator/health/readiness | 200, UP |
| 2 | POST /api/auth/login with test.owner and local password | 200, Bearer accessToken, expiresIn 900 |
| 3 | GET /api/auth/me with OWNER token | 200, OWNER and current permissions, numeric accountId, UUID employeeId |
| 4 | GET /api/employees without token | 401 |
| 5 | GET /api/employees with OWNER token | 200 |
| 6 | GET /api/accounts?page=0&size=20 with OWNER token | 200, no password/hash |
| 7 | POST /api/auth/login with test.cashier and local password | 200; retain this exact token for delegation demo |
| 8 | GET /api/employees with CASHIER token | 403 |
| 9 | GET /api/v1/vehicles with CASHIER token | 403 before delegation |
| 10 | OWNER PUT /api/accounts/{cashierAccountId}/permissions, body below | 200, vehicle:read included |
| 11 | GET /api/auth/me with unchanged CASHIER token | 200, vehicle:read included |
| 12 | OWNER PUT same permissions endpoint, enabled false | 200, vehicle:read absent |
| 13 | GET /api/auth/me with same CASHIER token | 200, vehicle:read absent |
| 14 | GET /api/v1/vehicles with same CASHIER token | 403 |
| 15 | CASHIER GET /api/v1/audit-logs | 403 |
| 16 | OWNER PATCH /api/accounts/{ownAccountId}/disable | 403, self-protection |
| 17 | GET /api/auth/me with a tampered bearer token | 401 |

Step 10 JSON: `{"permissionCode":"vehicle:read","enabled":true}`; step 12 uses the same code and `false`. Obtain cashierAccountId from authenticated cashier /api/auth/me, never use the employee UUID. Optional step after granting: GET /api/v1/vehicles with the same token; expect 200 only if Member02's actual controller/database read is compatible. If it fails, record the integration failure separately; do not broaden grants. Step 13 directly demonstrates current database-backed permissions without depending on another module.

## 3. Employee and account lifecycle extension

Use a fresh synthetic employee and a separate randomly chosen local password (15–72 characters, at most 72 UTF-8 bytes). Example employee request for POST /api/employees:

```json
{"employeeCode":"DEMO-03","nic":"000000000V","firstName":"Demo","lastName":"Cashier","phone":"0700000000","position":"CASHIER","paymentRate":0}
```

Use a unique synthetic code/NIC for each run. Expect 201 and UUID id. GET by UUID, PUT with updated synthetic fields, then create an account using POST /api/accounts with that employeeId, unique username, local password and roleCodes ["CASHIER"]. Expect 201, enabled false, no password/hash. Login before enable must fail (401); OWNER PATCH /api/accounts/{id}/enable, then login must succeed. OWNER PATCH /api/accounts/{id}/disable; the earlier JWT must return 401 on /api/auth/me. Re-enable the synthetic account, verify the same old JWT still returns 401, log in again and verify the new JWT returns 200 on /api/auth/me; disable the synthetic account again. OWNER PATCH /api/employees/{uuid}/deactivate should return active false for this separate fixture employee. Do not disable or deactivate the seeded owner. Do not create a real owner or technical ADMIN via these tests.

## 4. Evidence and cleanup

Record exact commit, actual status codes and redacted response field names, not secrets. Distinguish manual local execution from existing CI evidence. Combined CI run 46353105346 passed 1,206 regression tests and 9 full-context PostgreSQL tests, plus isolated Docker smoke; those counts are not an assertion that every manual row above ran. Additional Member02–06 schema and integration requirements remain in the handover. Swagger UI is not required and is not a public route on this snapshot.

After evidence is captured, run `bash scripts/team-dev.sh down` ONLY for your own disposable fixture, knowing it removes the database and local synthetic keys/credentials. Never point these commands at a hosted database.
