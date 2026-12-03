# Cross-module API permission and release acceptance matrix
4 December 2026. Coordination proposal; no route, seed, permission delegation, migration or deployment changes authorized. Pinned protected main e3aff35f810e0cb188d3e346fcff6336fd4b83cc; billing candidate f9b53b0c194be31cd07ee5f7ffcdc2d32c5dc66c. Source: SecurityConfig, AccountAccessPolicy, CashierDelegatablePermissions, V22/V26 and reviewed controllers. Rows group route families, not an exhaustive OpenAPI specification. Permission matching alone does not establish endpoint availability or business success.

## Identity boundary
OWNER: current inherited authorities, no automatic bypass of business validations. CASHIER: individual direct allowlisted grants only, no shared role grants; revocation applies on subsequent JWT requests. Technical ADMIN: technical:recovery only, no business data. Mixed business ADMIN grants fail closed. CUSTOMER: customer:self only, eligible current verified account, own records only. TECHNICIAN: no login. Anonymous: explicitly permitted login/recovery/static setup/health only; guest booking currently denied. Unmatched methods/routes denied. No new public API authorized.

## Current filter policy and conservative target
O = OWNER with required authority; C = CASHIER with explicit applicable grant; D = denied by current filter. Proposed role changes are NOT implemented or approved for release.

| Route / operation | Current authority / access | Proposed first-release boundary |
|---|---|---|
| GET /api/auth/me | authenticated | same |
| GET /api/customer/me; POST /api/customer/appointments; PATCH /api/customer/appointments/{id}/cancel | customer:self | own customer only, linkage guard |
| POST /api/v1/customers; POST /api/customer-accounts | customer:register O/C | same, enrollment not activation |
| POST /api/customer-accounts/{id}/verify-and-invite; PATCH /api/customer-accounts/{id}/activate | OWNER + customer:register | same |
| PUT /api/accounts/{id}/permissions/customer-registration | customer:delegate_register O | same |
| GET /api/v1/customers and descendants; PUT/PATCH descendants | customer:read/manage O | same; actor-aware suspension/revocation |
| /api/employees and /api/accounts | method-specific employee/account authorities O | preserve Member01 contract and owner safeguards |
| GET/PUT /api/accounts/{id}/permissions | permission:delegate O | same; current allowlist, audited individual changes |
| GET /api/v1/vehicles and descendants; POST collection; PUT ID; PATCH activate/deactivate | vehicle:read/create/update O/C | same; ownership transfer separately reviewed |
| GET /api/v1/appointments and descendants; POST collection | appointment:read/create O/C | same |
| PATCH appointment approve/reject/complete/not-completed/cancel | appointment:manage O/C | same, enforce linkage/status |
| GET inventory suppliers/categories/items/grns/stores/stock-transactions and descendants | inventory:read O/C | review reconciliation visibility; exact route narrowing separately |
| POST inventory suppliers/categories/items/grns | inventory:create O/C | same, no implicit stock adjustment |
| PUT inventory suppliers/categories/items ID; PATCH activate/deactivate | inventory:update O/C | review fields and mutation side effects |
| POST inventory/grns/{id}/confirm; /cancel | inventory:grn:confirm / inventory:grn:cancel O | retain separate authorities |
| POST /api/inventory/stock-transactions | inventory:stock:adjust O | retain separate authority |
| GET service-categories/items/jobs/job-items/job-parts and descendants | service:read O/C | review sensitive fields and exact routes |
| POST service-categories/items/jobs/job-items | service:create O/C | preserve safe creation, verify authoritative labour prices |
| POST /api/service-job-parts | service:create O/C | proposed separate stock-issue authority; OWNER only initially until explicit delegation approved |
| PUT service categories/items/jobs ID | service:update O/C | prevent status, price and association bypass via generic PUT |
| PATCH /api/service-jobs/{id}/status | service:update O/C | proposed distinct sensitive transition authority; OWNER only initially for complete/close/cancel until explicit delegation approved |
| DELETE service categories/items/jobs/job-items/job-parts ID | service:delete O | prefer protected cancellation/restoration; never destructive delete with dependents |
| POST /api/v1/billing/calculate | billing:calculate O/C | calculation only; authoritative inputs |
| GET /api/v1/billing/invoices/{id} | billing:read O | same; review exact numeric matcher |
| GET /api/v1/billing/invoices | D | proposed billing:read O |
| POST /api/v1/billing/invoices/drafts | D | proposed billing:create O |
| POST /api/v1/billing/invoices/{id}/issue | D | proposed billing:issue O |
| POST /api/v1/billing/invoices/{id}/cancel | D | proposed billing:cancel O, draft only |
| POST /api/v1/billing/invoices/{id}/payments | D | proposed payment:create O |
| GET /api/v1/billing/invoices/{id}/payments or /payments/summary | D | proposed payment:read O |
| Financial report reads / PDF export | report:read / report:export O | same; no fabricated zero values |
| Explicit staff history reads / create / PATCH / DELETE | history:read/create/update O/C; history:delete O | verify immutable history/ownership/privacy; review direct creation/update bypass |
| Explicit reminder routes | reminder:read/create/manage/delete O | retain restrictions, provider traffic gated |
| Explicit notification routes | notification:read/send/delete O | retain restrictions, consent/provider traffic gated |
| Explicit audit read routes | audit:read O | same, no mutation endpoint |
| GET /api/customer/vehicles/{id}/history | D | remain disabled until ownership/privacy acceptance |
| POST /api/public/appointments | D | remain disabled pending separate public/guest security acceptance |
| Provider callback routes | D | remain disabled pending verified authenticity, replay and schema acceptance |

Proposed permission names for stock issue and completion are deliberately unallocated; agree semantics before naming/seeding. New billing/payment authorities above are proposed, not in V22/V26 seeds. No existing legacy grant should silently broaden into an approval. Do not conflate account permission with actor attribution or technician employee UUID. Distinct internal actions may run under an authorized job transition without requiring the caller to have unrelated public endpoint permissions; enforce the orchestration contract, not an arbitrary numeric actor.

## Specific review findings
- PR #95 proved real signed JWT/controller reachability for delegated service:create -> part creation, service:update -> status change, and immediate revocation. It did not perform inventory writes. PR #93 changes the former route into actual stock deduction, so the existing route authority must be consciously reviewed. Stock reconciliation reads currently match inventory:read via the stock-transactions wildcard. Future routes under broad GET matchers require explicit review.
- Member05 candidate adds invoice and payment routes listed above but they are currently denied by the filter. Do not bypass via a broad /billing/** matcher. Proposed new permissions require separately approved seed/delegation decisions and actual controller security acceptance.
- Generic Job Card PUT and direct history writes must not bypass lifecycle, stock, ownership, or exactly-once rules. Public guest and provider routes are not enabled by the new AuditActor type.

## Release gates, not an execution report
A1 (01/02) signed real HTTP login, own-record checks, revoked/disabled/suspended old JWT including legacy reactivation, recovery and consent rollback.
A2 (01/03/04) no grant, read-only, delegated create/update, revoked grant, stale JWT, technical/customer/anonymous denial; owner positive actual stock/complete only after schema and business acceptance; generic PUT/status bypass and deletion denied.
A3 (02/03/04/06) appointment create/cancel/manual-complete races, unique nullable linkage, stock deduct/restore ledger, completion/history/reminder/audit actor and full required rollback; concurrent completion and no duplicate history.
A4 (03/04/05) authoritative price/precision, immutable billable snapshot, one active invoice/job, unique invoice number, issue/cancel/payment races, duplicate-reference/idempotency and overpayment; CLOSED only after approved settlement incl. zero-total decision.
A5 (02/03/06) verified current ownership period only, A->B->A, same-day transfers and ambiguous legacy deny; customer-visible summaries, no internal details; notification consent/retry/callback authenticity before enabling.
A6 (01/05/06) report reconciliation, audit redaction, immutable actor and timestamp semantics; technical admin cannot gain business rights.
A7 (all) exact reviewed SHAs and non-overlapping integration candidate; preserve existing test suites and immutable V1–V33; fresh and populated disposable upgrades, restore rehearsal, raw actual test counts and no skipped required acceptance cases. Separate hosted preflight authorization and backup/restore verification; no shared tests. No deployment/main merge without separate approval.

## Coordination
01 owns route/permission/identity security, 02 customer/appointment/ownership, 03 job lifecycle, 04 stock, 05 finance, 06 history/audit/report/notification. Keep production authorization unchanged until owners confirm operational requirements and the implementation/test plan. Current baseline source links: [SecurityConfig](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/java/com/richcomes/garage/auth/config/SecurityConfig.java), [delegation policy](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/java/com/richcomes/garage/auth/security/CashierDelegatablePermissions.java), [V22](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V22__seed_owner_delegatable_business_permissions.sql), [V26](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V26__add_inventory_permissions.sql), [billing PR #86](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/86), [stock authorization PR #95](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/95).
