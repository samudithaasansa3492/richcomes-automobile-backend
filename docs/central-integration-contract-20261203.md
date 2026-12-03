# Central integration contract and schema requirements register
Status: PROPOSAL FOR MODULE-OWNER REVIEW — 3 December 2026. Not implementation acceptance, migration allocation, hosted access, merge or release approval.

## 1. Pinned evidence and scope

Protected main: `e3aff35f810e0cb188d3e346fcff6336fd4b83cc`. PRs #89, #90 and #91 merged; main CI [46378551511](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/46378551511) passed. Documentation PR #85 approved but held to preserve the exact main revision for Member02 local synchronization. PR #92 is validation only; never merge.

| Owner | Reviewed published revision | Evidence boundary |
|---|---|---|
| 02 | `1b5094fab0b0d8f7a41317cb9c23b89de92f8ba3` | Local integration against pinned main authorized; candidate evidence not received, publication not authorized |
| 03 | `775f203460672e615444edb9c28b69fdd1f0ab0e` | Appointment link proposal; lifecycle and actor/stock integration pending |
| 04 | `0a9c18b6d79055bdbb20bef55980dd7012e50b4f` [PR #93](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/93) | CI 47162734481: 1222 executed regressions passed, 11 inventory PG tests skipped, 9 baseline PG passed; local 52/52 reported only |
| 05 | `f9b53b0c194be31cd07ee5f7ffcdc2d32c5dc66c` [PR #86](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/86) | CI 47098573078: 1233 executed regressions passed, 1 billing PG safety test skipped, 9 baseline PG passed; five reporting methods restored; actual billing concurrency unimplemented |
| 06 | `24f7dbd2de26d070c81dea06bd28b361b60680e0` | PR #88 source on main; current audit/history/provider contracts not accepted for release |

No new tests or hosted queries were executed to prepare this register. Observations are source/CI review, not runtime certification. See [main source](https://github.com/samudithaasansa3492/richcomes-automobile-backend/tree/e3aff35f810e0cb188d3e346fcff6336fd4b83cc) and [Member01 handover PR #85](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/85).

## 2. Proposed initial-release lifecycle

| Transition | Preconditions and atomic effects | Owner |
|---|---|---|
| Create PENDING | Trusted staff actor; validate customer/vehicle and optional approved appointment; serialize linkage with appointment cancellation; one non-null appointment per job; allocate unique number without last-row race | 02/03 |
| PENDING -> IN_PROGRESS | Valid assigned workflow; no terminal-state reopening | 03 |
| PENDING / IN_PROGRESS part or labour changes | Lock parent job, validate status, then stock item and store balance for stock changes; server-derived price/rate snapshots and approved rounding; preserve ledger movements | 03/04/05 |
| IN_PROGRESS -> COMPLETED | Validate stock ledger without another deduction, valid technician UUID, service details, required history and audit; freeze billable data; linked appointment DONE in same transaction, preserve notes; create history once | 02/03/04/06 |
| COMPLETED -> CLOSED | Proposed initial release: exactly one valid fully settled invoice, no outstanding balance, no direct shortcut or mutation of completed lines; define zero-total invoices explicitly | 03/05 |
| PENDING / IN_PROGRESS -> CANCELLED | Proposed only; confirm consumed versus unused stock, compensation ledger, linked appointment disposition, actor/reason and no financial conflict; fail closed until policy accepted | 02/03/04/05 |

Repeat same successful transition without duplicate events or timestamp changes; invalid status transitions rejected. No reopening, hard deletion with dependent records, refunds, reversals or credit settlement until separately agreed. No new endpoint or permission authorized here. Do not conflate workshop completion with payment. History is created at COMPLETED, not CLOSED. Financial information may be reconciled into the same history record once authoritative data exists; no fictitious zero cost, zero odometer or invoice ID. Existing history NOT NULL constraints require a valid known value or an approved schema/contract change, not a guessed placeholder.

## 3. Transaction and concurrency contract

Proposed common ordering: appointment (when linked) -> job -> stock item(s) in ascending ID order -> store balance(s) in deterministic order -> dependent business records. Billing create/close must serialize on job then invoice; invoice-only payment/issue/cancel operations must not acquire job after invoice if any path uses job then invoice. Validate actual FK locks and all other paths (GRN, adjustment, transfer, appointment cancel) before adoption. Re-read association/status under lock. Do not hold DB locks over network calls.

Use authenticated AccountPrincipal.accountId() for staff-originated events and propagate it into automatic history/reminder writes caused by that request. Employee technician identity is UUID, not account ID. Genuine scheduler/provider operations need a separately accepted SYSTEM identity/actor-kind contract; GUEST only for specifically authorized anonymous operations. No arbitrary numeric ID, OWNER/ADMIN fallback, or fabricated actor. Legacy unknown actors remain unknown; no rewrite. Mandatory Job Card, linked Appointment, history and required audits join one transaction; propagate failures. External delivery after commit with durable retry, consent recheck and idempotency; do not send live notifications during acceptance.

Inventory removal must verify original STOCK_OUT quantity, item, store, arithmetic and absence of previous restoration before any increment; reject ambiguous legacy records. Repeated/concurrent removal and missing/mismatched ledger tests required. Global/store deltas must agree with existing inventory paths; do not silently repair historical discrepancies. Current PR #93 does not yet verify original STOCK_OUT in removal and accepts client unitPrice/totalAmount. Server calculates monetary fields using agreed precision and approved discount rules.

## 4. Schema requirements — unallocated proposals

Source baseline V1–V33; previously observed hosted recovery V31 only, not rechecked in this review. Source V32 adds delivery_status, delivered_at, provider_error_code, last_callback_at. Source V33 rejects ANY populated service_history before changing technician_id BIGINT to UUID and adding employee FK. Neither resolves the following sixteen mapped-field gaps.

| ID | Table | Missing mapped fields | Owner | Acceptance notes |
|---|---|---|---|---|
| S01 | service_jobs | job_no, assigned_employee_id, job_date, expected_completion_date, actual_completion_date, complaint_description, notes | 03/04 | PR #93 local SQL draft: legacy ID-based number and created_at copy; verify collision-safe allocation, nullable unknown employee, FK/index, data preservation, timestamp semantics |
| S02 | service_items | description, standard_labour_hours, default_labour_rate, is_active | 03/05 | Existing price NUMERIC(10,2) NOT NULL unmapped; define legitimate pricing/backfill, preserve legacy values; category_id nullable in V8 vs required Java |
| S03 | service_categories | is_active | 03 | Decide legacy active semantics and default with owner |
| S04 | notifications | updated_at, retry_count, next_retry_at, provider_message_id | 06 | Distinct from V32; review retry states, legacy unknowns, timestamp types, provider uniqueness and consent |

Additional requirements (not included in sixteen):
- S05 (02/03): nullable appointment_id, FK matching actual appointment ID type and unique for non-null; no destructive cascade; walk-ins remain possible.
- S06 (01/03/04/05): reconcile V8 SERIAL/INTEGER service job/catalogue IDs with Long entity and dependent V13/V14 integer FKs; assess customer/vehicle BIGINT relationships; no blind widening or data deletion.
- S07 (03/06): V9 already has UNIQUE job_id; preserve it. Review actual job/invoice FK relationships and V33 populated-history guard; do not fake technician mapping. Existing service history total_cost and odometer NOT NULL require approved real values/unknown representation.
- S08 (01/06): V11 actor_user_id BIGINT NOT NULL, no actor-kind column in source; design USER/SYSTEM/GUEST and legacy unknown provenance before migration. Preserve separate security audit.
- S09 (05): V14 nullable unique invoice_no; require assigned number before issue, one active invoice/job, DB-level duplicate payment/idempotency design, exact monetary scale. V30 amount NUMERIC(19,2) > 0 and nullable reference_no; normalize references and handle retries; no new constraint without legacy preflight.
- S10 (02/06): customer history restricted to current ownership period including transfer A->B->A; approved customer-facing summary separate from confidential notes or reviewed sanitization. Endpoint remains disabled. Define ownership periods and history access tests before schema choice.
- S11 (03/04/05): V13 part quantity DOUBLE PRECISION and prices nullable NUMERIC(19,2); evaluate precision alignment with stock NUMERIC(14,3), server-authoritative labour/part snapshots and completed-job immutability. Verify V24–V28 multi-store and movement linkage rather than assume compatibility.

Source references: [V8](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V8__create_service_and_job_tables.sql), [V9](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V9__create_service_history.sql), [V10](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V10__create_notifications.sql), [V11](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V11__create_audit_logs.sql), [V13](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V13__create_job_items_and_parts.sql), [V14](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V14__create_invoice_tables.sql), [V30](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V30__create_payments.sql), [V32](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V32__add_notification_delivery_tracking.sql), [V33](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/e3aff35f810e0cb188d3e346fcff6336fd4b83cc/src/main/resources/db/migration/V33__align_service_history_technician_uuid.sql), [Member04 draft](https://github.com/samudithaasansa3492/richcomes-automobile-backend/blob/0a9c18b6d79055bdbb20bef55980dd7012e50b4f/local-job-schema-draft.sql).

## 5. Acceptance gates and order

1. Member02: complete exact authorized local candidate and six-suite isolated runner; preserve original branch and 68-method security union; provide evidence, no push. Permanent suspension token invalidation/re-enable, contact invalidation rollback and consent concurrency must be covered.
2. Members03/04/06 agree lifecycle, appointment and actor contract. Member04 fix restoration integrity and coordinate pricing, strengthen disposable-container proof, run all 11 inventory PG tests without skips plus new edge cases; PR #93 independent review pending.
3. Member05 completes real PG payment, issuance/cancel, duplicate reference, concurrent draft and overpayment/rounding/rollback tests; preserve all Member06 report methods, audit and permission contracts. PR #86 stays draft.
4. Member06 demonstrates exactly-once history, mandatory rollback, actor propagation, owner-period filtering, notification consent/callback/retry and authoritative reports; keep unapproved routes/providers gated.
5. Coordinator consolidates unversioned SQL proposals, conflict register and actual schema preflight plan. No migration number yet. Require module-owner agreement, exact migration/source checksums, fresh and populated disposable upgrade, data/constraint verification, rollback/restore rehearsal and approved current encrypted backup. Any hosted access/write requires separate central permission.
6. Build combined candidate only after separately approved source synchronization; preserve all existing tests and six Member02 suites plus accepted inventory/billing/history suites with isolated schema-specific fixtures; do not globally enable gated tests or apply a draft to shared baseline. Test actual signed JWT routes and role boundaries, job/appointment races, inventory/finance rollback, history and audit atomicity, owner preservation, consent revocation. No test-count inflation from skips or repeated runs.
7. Frontend contract acceptance: staff login, delegated operations, appointment -> job -> stock -> history -> invoice -> payment -> close, negative permission paths; no real data/provider traffic. Manual Postman and demo remain outstanding.
8. Separate review/authorization per merge; PR #85 held until Member02 synchronization coordination. Production release only after all gates, verified backup and approved release configuration. Quarantined project remains untouched.

## 6. Decisions required from module owners

- 02/03: appointment cancellation/DONE, linkage, lock order and direct appointment completion semantics.
- 03/04: cancellation compensation, consumed stock versus unused, number allocation, terminal state protection.
- 03/05: authoritative pricing, immutable completion snapshot, zero-total/credit policy and CLOSED gate.
- 03/06/01: same-transaction actor-aware history creation, known history values and no fake system ID.
- 02/06: ownership-period filtering, customer-visible summary, consent invalidation and safe notification retry.
- All: exact reviewed SHAs, evidence of isolated PG tests (including actual executed/skipped counts), proposed migration SQL outside active Flyway directory, and independent sign-off.

Draft for coordination only. This document changes no application behavior. No shared Supabase access, historical migration edits, official migration allocation, production deployment, or main merge is authorized.
