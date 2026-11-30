# Member01 — IAM architecture and frontend integration contract
30 November 2026 | Review-ready engineering handover, not production authorization.

## Source and status
This guide describes [combined validation snapshot e4a63357](https://github.com/samudithaasansa3492/richcomes-automobile-backend/commit/e4a63357c214188d9dad51dc17ea29b4e3d9a3f8), not an assertion that all changes are merged. [CI 46353105346](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/46353105346) passed both mandatory checks: 1,206 selected regression tests (47 SecurityFlowTest, 32 UserAccountServiceTest and 8 SchemaCompatibilityStartupGuardTest included), plus 9 isolated PostgreSQL context tests (4 CashierPermissionPostgresIT included), zero failures/errors/skips. Counts are not additive across the two jobs' duplicated regression runs. Latest main verified e3aff35f810e0cb188d3e346fcff6336fd4b83cc; PRs #89–91 merged after individual approval. Its full source tree equals the pinned combined snapshot. PR #85 is still subject to separate review. PR #92 is validation only, DO NOT MERGE. Historical handover retains earlier evidence; this guide supersedes its older snapshot for the demo.

## Authentication and authorization architecture

```mermaid
flowchart TD
    A[Frontend login] --> B[AuthController]
    B --> C[AuthenticationService]
    C --> D[Database account + BCrypt verification]
    D --> E[AccessTokenService: RS256 signed JWT, 900 seconds]
    E --> F[Bearer header on later API request]
    F --> G[JwtDecoder: signature, issuer, audience, time and subject]
    G --> H[AccountJwtAuthenticationConverter]
    H --> I[Reload account, employee or customer, roles, grants, credential version]
    I --> J[AccountAccessPolicy]
    J --> K[AccountPrincipal and current authorities]
    K --> L[Method and path authorization: SecurityConfig]
    L --> M[Controller and service domain checks]
    M --> N[Transactional repositories / PostgreSQL]
```

JWT is a signed bearer credential, not encrypted data and not a permission cache. No Supabase Auth token, frontend-generated role or actor ID may replace the application's principal. Tokens contain account subject, issuer, audience, issued/not-before/expiry, token ID and credential version; the server ignores token role claims. Stateless bearer API; no server session, form login, Basic authentication or refresh-token endpoint in the reviewed contract. Browser logout clears client token; it does not alone revoke a stolen bearer. Password changes, customer identity invalidation and enabled business-account suspension advance credential version. Account disable revokes direct grants; re-enable requires fresh login, while active-account permission grant/revoke remains effective with the same JWT. Already-authorized in-flight requests are not retroactively cancelled.

## Identity model and relationships

```mermaid
erDiagram
    EMPLOYEES ||--o| USER_ACCOUNTS : linked_staff
    CUSTOMERS ||--o| USER_ACCOUNTS : linked_customer
    USER_ACCOUNTS ||--o{ USER_ACCOUNT_ROLES : assigned
    ROLES ||--o{ USER_ACCOUNT_ROLES : defines
    ROLES ||--o{ ROLE_PERMISSIONS : includes
    PERMISSIONS ||--o{ ROLE_PERMISSIONS : defined
    USER_ACCOUNTS ||--o{ ACCOUNT_PERMISSIONS : direct_grants
    PERMISSIONS ||--o{ ACCOUNT_PERMISSIONS : defined
    USER_ACCOUNTS ||--o{ RECOVERY_CHALLENGES : recovery
```

Logical identity relationships only; not a complete physical ERD. Technical identities have neither employee nor customer link. Employee.id UUID; UserAccount.id Long; Customer.id Long. Never pass UUID as accountId or use numeric accountId as technicianId. Business accounts allow OWNER/CASHIER assignments; ADMIN is technical only, CUSTOMER is separately enrolled. TECHNICIAN is an employee position, not a login role. OWNER role authority and employee position are not interchangeable. Roles and permission definitions are migration-seeded; no general role/permission definition CRUD API is approved. Owner delegates allowlisted exact permissions per cashier, not role-wide. CUSTOMER receives customer:self; technical ADMIN receives technical:recovery, not business permissions. Backend is always authoritative; hiding buttons is only UX.

## Frontend API contract

Local fixture URL http://127.0.0.1:18080; use approved HTTPS URL only when deployment is authorized. Never configure browser direct access to garage tables or embed DB/service credentials, RSA keys or provider secrets. Cross-origin deployment needs an explicit reviewed CORS/reverse-proxy configuration; do not relax global security to solve frontend connectivity.

| Method and route | Body / input | Expected successful result / access |
| --- | --- | --- |
| POST /api/auth/login | username, password | 200: accessToken, tokenType=Bearer, expiresIn=900 |
| GET /api/auth/me | Bearer token | 200: accountId, employeeId (nullable), username, roles[], permissions[], customerId (nullable) |
| GET /api/employees | none | 200 array; employee:read |
| GET /api/employees/{employeeUuid} | UUID | 200; employee:read |
| POST /api/employees | EmployeeRequest | 201; employee:create |
| PUT /api/employees/{employeeUuid} | complete EmployeeRequest | 200; employee:update |
| PATCH /api/employees/{employeeUuid}/deactivate | no body | 200; employee:deactivate |
| GET /api/accounts?page=0&size=20 | page >=0, size 1–100 | 200 paginated business accounts; account:read |
| GET /api/accounts/{accountId} | numeric account ID | 200; account:read |
| POST /api/accounts | employeeId, username, password, roleCodes | 201, Location header; starts disabled; account:create |
| PUT /api/accounts/{accountId}/roles | roleCodes array | 200; replaces entire set; account:manage |
| PATCH /api/accounts/{accountId}/enable | no body | 200; account:manage |
| PATCH /api/accounts/{accountId}/disable | no body | 200; account:manage |
| GET /api/accounts/{cashierId}/permissions | none | 200 accountId, grantedPermissions[]; OWNER with permission:delegate |
| PUT /api/accounts/{cashierId}/permissions | permissionCode, enabled boolean | 200 accountId, grantedPermissions[]; OWNER with permission:delegate |
| PUT /api/accounts/{cashierId}/permissions/customer-registration | enabled boolean | 200 accountId, registrationPermitted; authorized OWNER with customer:delegate_register |

EmployeeRequest: employeeCode, nic, firstName, lastName, phone, position (OWNER/CASHIER/TECHNICIAN), paymentRate (nonnegative). All fields required; no employee ID in request. Response: id, employeeCode, firstName, lastName, phone, position, paymentRate, active. NIC is not returned; do not invent it or blindly send a blank field on full update. Obtain approved UI input for required NIC. AccountResponse: id, employeeId, username, enabled, roleCodes[], createdAt, updatedAt. Account page envelope: content[], page, size, totalElements, totalPages. Never expect password/hash. Username normalized lower-case 3–80 allowed characters (letters/digits/dot/underscore/hyphen, starts alphanumeric); account password 15–72 Java characters and at most 72 UTF-8 bytes, never trim or truncate. Treat numeric IDs as opaque identifiers; JS consumers must preserve integer precision if IDs ever exceed safe integer range. Do not invent API fields or endpoints.

Example request shapes (placeholders, not secrets):

```json
{"username":"test.owner","password":"<local-private-password>"}
```

```json
{"employeeId":"<employee-uuid>","username":"demo.cashier","password":"<private-password>","roleCodes":["CASHIER"]}
```

```json
{"permissionCode":"vehicle:read","enabled":true}
```

Use same permission body with enabled:false for revocation. Do not grant employee/account/audit/technical/financial reporting permissions to cashiers. See CashierDelegatablePermissions.java for exact allowlist and SecurityConfig.java for authoritative routes. Do not assume each defined permission or any unapproved endpoint is available.

## UI behavior
Use Authorization: Bearer <accessToken>. Prefer in-memory token storage for this university demo; never log, sync or place token in URL, commit or screenshots. On login success call /api/auth/me; render screens using current permissions, not decoded JWT roles. Recheck identity after relevant permission changes. Handle 401 by clearing token and requiring login; 403 means valid identity lacks authorization, not necessarily expired token; refresh /me if appropriate, do not retry forbidden mutation automatically. 400 validation, 404 missing resource, 409 conflicting state (including LAST_ACTIVE_OWNER), 503 unavailable/config/feature gate. Some business controllers use different error bodies; handle status first, known code/message when present, generic fallback. Never display stack traces or raw database errors. Disable duplicate UI submissions while pending; do not assume network failure means write rolled back. Reconcile via safe read before retry. No destructive deletion of staff accounts; disable/deactivate as applicable. Last active OWNER protection is server-side and serializes removal operations using OWNER role row lock. Self-disable, self-role replacement and own linked employee deactivation are denied.

## Customer onboarding / recovery — gated, not demo happy path
- POST /api/customer-accounts: customerId, username; authorized customer:register; creates disabled customer identity, not a staff-chosen password.
- POST /api/customer-accounts/{id}/verify-and-invite: caseReference; OWNER with customer:register; 202 when accepted. Case reference only, no raw NIC or proof image.
- PATCH /api/customer-accounts/{id}/activate: OWNER with customer:register; only after verified proof and customer-chosen password.
- GET /api/customer/me: customer:self, own profile only.
- POST /api/auth/recovery/email: authenticated, password/email; POST /api/auth/recovery/email/confirm: token; POST /api/auth/recovery/request: username; POST /api/auth/recovery/reset and /api/auth/recovery/initial-password: token/password. POST /api/technical/recovery/request: username and technical:recovery. Recovery controller uses 202 accepted for successful/generic request handling, not delivery confirmation. No enumeration or automatic approval from 202.
Keep actual onboarding and recovery delivery OFF until independent business proofing/provider approval. No live SMS/email, real identity proof or customer-history exposure. Contact update must wire Member02's transactional invalidation hook; no assumptions that pending changes are merged.

## Development, integration and release
```mermaid
flowchart LR
    A[Feature branch] --> B[Pull request]
    B --> C[Required CI checks]
    C --> D[Independent review and central authorization]
    D --> E[Protected main]
    E --> F[Separate approved release gate]
```
Both required contexts: Database safety / poisoned environment regression; Java 21 regression / PostgreSQL / Flyway. No force push or bypass, no shared DB testing, migration allocation, or automatic deployment. Merged PR #91 expands CI triggers to documentation PRs. Runtime ddl-auto none and Flyway disabled by default; V31 shared recovery is not compatible with the reviewed V33 target. V32/V33 source not approved/applied to hosted database. Targeted startup guard does not establish full ORM compatibility. Preserve historical migration checksums and data; resolve the 16 previously identified mapped-field gaps and additional legacy constraints with module owners. CI proves isolated database behavior only, not full cross-module release acceptance.

Use [demo checklist](member01-demo-acceptance-20261130.md) and [Postman pack](postman/README.md) with this exact snapshot. Postman 54-request pack is statically validated, manual Postman runtime execution outstanding. [Independent Python HTTP acceptance](member01-final-http-acceptance-evidence-20261130.md) passed 54/54 real requests on the separate validation-only CI snapshot; this is not a Postman execution. Real OWNER handover, remaining module approvals, current backup/release approval and academic rubric sign-off remain outstanding.
