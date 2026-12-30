# Member 01 cross-module acceptance gates

Engineering review checklist for authorization, safety, and module integration. The route table is the reviewed proposal. Confirm current behavior against the implementation and obtain module-owner approval before changing access.

## Billing / Member 05

Reviewed routes and proposed exact authority mappings:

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

Treat proposed authorities as review items until their grants and route policy are approved. No CUSTOMER or technical ADMIN access; no new CASHIER grant by default. Future cashier operations need explicit business approval and scoped data exposure. Keep refund/reversal/ledger adjustment denied until contracts exist. Require exact route/method positive and negative signed-JWT tests, accidental role/direct grant tests, and immediate revocation. Owner must not gain a new route through a wildcard. Before enabling: shared invoice lock for issue/cancel/payment, database idempotency and one-active-invoice invariants, invoice number uniqueness, audit actor, cancellation/reversal rules, Member03 job status and Member04 stock boundary. Coordinate overlapping repository files with Member06; never blindly rebase or replace.

## Audit / Member 06

Existing SystemAuditActor accepts a configured positive ID but does not prove it represents an approved system identity; default zero fails closed when called. Never substitute an OWNER, ADMIN or fabricated user. Proposed durable model: explicit actor kind USER/GUEST/SYSTEM, authenticated account reference required for USER, no fabricated account reference for GUEST/SYSTEM; trusted server entry points only, no caller-supplied actor. Agree attribution for initiated operations versus genuine background work; preserve Member01 security audit separately. Review schema changes and legacy attribution with Member 06 before implementation; do not infer old actor kinds. Keep business mutation and required audit atomic, avoid duplicate/no-op entries, redact contact and credential data. Current LocalDateTime.now() and timestamp-without-zone storage do not prove UTC. Agree storage/mapping and historical handling before any change; business scheduling Asia/Colombo, security timestamps UTC.

## Customer / Member 02

Published main CustomerService still lacks the auth-side revocation hook. Reported local branch feature/member02-customer-contact-security and commits 9e7c042 / 1a1f778 were not retrievable from connected repository at review time. Preserve and publish exact source, then review independently. Conditional engineering acceptance of reported onboarding tests only; deployment disabled. Require actual PostgreSQL overlap for contact-first suspension/reactivation, customer-first/account-second locking, rollback, old JWT/challenge rejection and no proof resurrection. Customer history stays denied: verified current ownership period only, safe separate summary, hide ambiguous legacy records, A-B-A transfer must not revive earlier period. Member02 owns ownership lifecycle, Member06 history query/summary, Member03 event context.

## Notifications / Member 02 + 06

Queue/claim/retry and final dispatch authorization validate active customer, verified current recipient and consent. Current worker checks within claim then sends outside transaction: potential contact-change race, not a demonstrated delivery incident. Define serialization/cutoff so revocation committed before final authorization blocks dispatch; acknowledged in-flight submissions cannot be guaranteed recallable. Never auto-redirect stale recipient or revive invalidated messages on reactivation. SYSTEM internal only, invalid customer IDs fail closed for customer-facing notifications. Keep providers, worker and callback disabled until policy and integration evidence. Callback route remains default-denied; review exact signature, correlation, replay and status transitions before public exposure. No real provider calls in tests.

## Job, inventory and service history

Require schema and entity alignment, appointment-first locking shared with cancellation, unique appointment links, support for walk-ins, valid transitions, and job number concurrency checks. Verify atomic history and inventory updates and repeat-completion behavior. Verify technician UUID foreign keys and review any unmatched existing rows before a schema change. Require stock and goods-receipt concurrency, rollback and recovery evidence. Financial reports must distinguish recorded payments from ledger cash flow and treat unavailable metrics as unavailable.

## Acceptance execution

Use the reviewed commit, synthetic data, disposable H2 or PostgreSQL, and mocked providers. Check signed JWT authorization, schema compatibility, concurrency, rollback and end-to-end flows. See the [backend release gates](merge-release-gates.md) for backup, deployment and OWNER handover approvals.
