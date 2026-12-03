# Member 01 integration acceptance gates — post-PR #88

Review candidate based on main 71d6a4815132ee4d49aa151554fa256d19583e1f. This is an engineering review proposal, not release approval or permission to merge. Preserve teammate work and the V31 hosted recovery baseline.

## Verified baseline and restrictions

PR #88 merged five commits with 98 changed files, including V32 notification delivery tracking and V33 service-history technician UUID. Latest PR-head CI run 46259961690 passed both jobs; full independent diff review remains incomplete (26 file patches unavailable in the initial retrieval). Recovery database was last verified at V31, 34 application tables and zero failed history entries. Do not use a V33 app against the V31 shared schema as if compatible. Do not modify V1–V31, allocate or apply migrations, use shared databases for tests, deploy, or merge without separate central review. Preserve the exact V31 recovery tooling. Main protection and its two required checks were verified enabled; admin-detail endpoint unavailable. Required review by the integration coordinator remains a team process, not guaranteed by one generic reviewer.

## Billing / Member 05

Reviewed draft PR #86 head 748049917c5b22497e70677c8392eccf8a5f3891 and its permission matrix. Current routes and proposed exact authority mapping:

| Method / path | Authority | Current release policy |
| --- | --- | --- |
| POST /api/v1/billing/calculate | billing:calculate | Existing OWNER or individually delegated CASHIER |
| GET /api/v1/billing/invoices/{id} | billing:read | Existing OWNER only |
| GET /api/v1/billing/invoices | billing:read (review bulk scope) | Denied pending approval |
| POST /api/v1/billing/invoices/drafts | billing:create | Denied |
| POST /api/v1/billing/invoices/{id}/issue | billing:issue | Denied |
| POST /api/v1/billing/invoices/{id}/cancel | billing:cancel | Denied |
| POST /api/v1/billing/invoices/{invoiceId}/payments | payment:create | Denied |
| GET /api/v1/billing/invoices/{invoiceId}/payments | payment:read | Denied |
| GET /api/v1/billing/invoices/{invoiceId}/payments/summary | payment:read | Denied |

Proposed new authorities are not migration allocations or grants. No CUSTOMER or technical ADMIN access; no new CASHIER grant by default. Future cashier operations need explicit business approval and scoped data exposure. Keep refund/reversal/ledger adjustment denied until contracts exist. Require exact route/method positive and negative signed-JWT tests, accidental role/direct grant tests, and immediate revocation. Owner must not gain a new route through a wildcard. Before enabling: shared invoice lock for issue/cancel/payment, database idempotency and one-active-invoice invariants, invoice number uniqueness, audit actor, cancellation/reversal rules, Member03 job status and Member04 stock boundary. Coordinate overlapping repository files with Member06; never blindly rebase or replace.

## Audit / Member 06

Existing SystemAuditActor accepts a configured positive ID but does not prove it represents an approved system identity; default zero fails closed when called. Never substitute an OWNER, ADMIN or fabricated user. Proposed durable model: explicit actor kind USER/GUEST/SYSTEM, authenticated account reference required for USER, no fabricated account reference for GUEST/SYSTEM; trusted server entry points only, no caller-supplied actor. Agree attribution for initiated operations versus genuine background work; preserve Member01 security audit separately. Design migration and legacy attribution with Member06 before implementation; do not infer old actor kinds. Keep business mutation and required audit atomic, avoid duplicate/no-op entries, redact contact and credential data. Current LocalDateTime.now() and timestamp-without-zone storage do not prove UTC. Agree storage/mapping and historical handling before any change; business scheduling Asia/Colombo, security timestamps UTC.

## Customer / Member 02

Published main CustomerService still lacks the auth-side revocation hook. Reported local branch feature/member02-customer-contact-security and commits 9e7c042 / 1a1f778 were not retrievable from connected repository at review time. Preserve and publish exact source, then review independently. Conditional engineering acceptance of reported onboarding tests only; deployment disabled. Require actual PostgreSQL overlap for contact-first suspension/reactivation, customer-first/account-second locking, rollback, old JWT/challenge rejection and no proof resurrection. Customer history stays denied: verified current ownership period only, safe separate summary, hide ambiguous legacy records, A-B-A transfer must not revive earlier period. Member02 owns ownership lifecycle, Member06 history query/summary, Member03 event context.

## Notifications / Member 02 + 06

Queue/claim/retry and final dispatch authorization validate active customer, verified current recipient and consent. Current worker checks within claim then sends outside transaction: potential contact-change race, not a demonstrated delivery incident. Define serialization/cutoff so revocation committed before final authorization blocks dispatch; acknowledged in-flight submissions cannot be guaranteed recallable. Never auto-redirect stale recipient or revive invalidated messages on reactivation. SYSTEM internal only, invalid customer IDs fail closed for customer-facing notifications. Keep providers, worker and callback disabled until policy and integration evidence. Callback route remains default-denied; review exact signature, correlation, replay and status transitions before public exposure. No real provider calls in tests.

## Job / inventory / history / migration

Member03 appointment-link branch overlaps Member06 UUID changes; preserve both. Require exact schema/entity alignment, appointment-first locking shared with cancellation, unique appointment link, walk-ins, valid transitions, job number concurrency, atomic history/inventory boundary and repeat-completion behavior. V33 only changes history technician ID, not missing job columns; it refuses existing history rows pending verified mapping. Never delete data or weaken guard to pass. Member04 to supply stock/GRN concurrency, rollback and restoration evidence. Member05/06 financial report must distinguish recorded payments from ledger cash flow; unavailable metrics are not zero. V32/V33 are committed pending review, not approved or applied. Maintain migration registry and exact applied checksums; review new schema requirements together without allocating versions.

## Acceptance execution

Separate feature branches, exact commit references, synthetic data, disposable H2/PostgreSQL only, mocked providers. Required signed-JWT regression, migration validation, concurrency, transaction rollback and full end-to-end evidence. New regression test pins currently denied routes; this is not implementation of their final authorization policy. The existing CI pull_request path filter may skip docs-only PRs, so mandatory checks may not report for PR #85; consider a separate review of workflow triggers, not bypassing checks. Final release requires all module reviews, backup/restore, approved migration plan, real OWNER handover and explicit deployment approval.
