# Central integration contract and schema requirements register
Status: REVISION 04 COORDINATION PROPOSAL — 5 December 2026. Section 8 is the current execution register and supersedes older status/evidence. Records reported agreements and conditional implementation decisions. Not final acceptance, migration allocation, hosted access, merge or release approval. See section 7 for updated candidate evidence and outstanding decisions.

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

Conditional appointment/job lock strategy (supersedes earlier general appointment-first proposal): creation locks appointment before linkage validation and insertion; completion locks existing job then appointment; cancellation/manual completion lock appointment then perform a non-write-lock linkage query. No appointment-first path may subsequently wait for an existing job write lock, including through ORM flushes or FK constraints. Prove with real PostgreSQL concurrent transactions and stop/revise on reverse dependencies. Stock paths lock job then stock items in deterministic order then store balances in deterministic order. Billing create/close must serialize on job then invoice; invoice-only payment/issue/cancel operations must not acquire job after invoice if any path uses job then invoice. Validate actual FK locks and all other paths (GRN, adjustment, transfer, appointment cancel) before adoption. Re-read association/status under lock. Do not hold DB locks over network calls.

Use authenticated AccountPrincipal.accountId() for staff-originated events and propagate it into automatic history/reminder writes caused by that request. Employee technician identity is UUID, not account ID. Genuine scheduler/provider operations need a separately accepted SYSTEM identity/actor-kind contract; GUEST only for specifically authorized anonymous operations. No arbitrary numeric ID, OWNER/ADMIN fallback, or fabricated actor. Legacy unknown actors remain unknown; no rewrite. Mandatory Job Card, linked Appointment, history and required audits join one transaction; propagate failures. External delivery after commit with durable retry, consent recheck and idempotency; do not send live notifications during acceptance.

Inventory removal must verify original STOCK_OUT quantity, item, store, arithmetic and absence of previous restoration before any increment; reject ambiguous legacy records. Repeated/concurrent removal and missing/mismatched ledger tests required. Global/store deltas must agree with existing inventory paths; do not silently repair historical discrepancies. Current PR #93 does not yet verify original STOCK_OUT in removal and accepts client unitPrice/totalAmount. Server calculates monetary fields using agreed precision and approved discount rules.

## 4. Schema requirements — unallocated proposals

Source baseline V1–V33; previously observed hosted recovery V31 only, not rechecked in this review. Source V32 adds delivery_status, delivered_at, provider_error_code, last_callback_at. Source V33 rejects ANY populated service_history before changing technician_id BIGINT to UUID and adding employee FK. Neither resolves the following sixteen mapped-field gaps after V33. The previously observed hosted V31 baseline additionally lacks the four V32 delivery fields and requires the V33 technician type/FK change. This is not an exhaustive hosted schema certification.

| ID | Table | Missing mapped fields | Owner | Acceptance notes |
|---|---|---|---|---|
| S01 | service_jobs | job_no, assigned_employee_id, job_date, expected_completion_date, actual_completion_date, complaint_description, notes | 03/04 | PR #93 local SQL draft: legacy ID-based number and created_at copy; verify collision-safe allocation, nullable unknown employee, FK/index, data preservation, timestamp semantics |
| S02 | service_items | description, standard_labour_hours, default_labour_rate, is_active | 03/05 | Existing price NUMERIC(10,2) NOT NULL unmapped; define legitimate pricing/backfill, preserve legacy values; category_id nullable in V8 vs required Java |
| S03 | service_categories | is_active | 03 | Decide legacy active semantics and default with owner |
| S04 | notifications | updated_at, retry_count, next_retry_at, provider_message_id | 06 | Distinct from V32; review retry states, legacy unknowns, timestamp types, provider uniqueness and consent |

Additional requirements (not included in sixteen):
- S05 (02/03): design-level approval for nullable appointment_id BIGINT (verify referenced type), FK to appointments and uniqueness for non-null; no destructive cascade; walk-ins remain possible. Member03 owns unversioned SQL coordinated with Member04 S01; no official version allocated.
- S06 (01/03/04/05): reconcile V8 SERIAL/INTEGER service job/catalogue IDs with Long entity and dependent V13/V14 integer FKs; assess customer/vehicle BIGINT relationships; no blind widening or data deletion.
- S07 (03/06): V9 already has UNIQUE job_id; preserve it. Review actual job/invoice FK relationships and V33 populated-history guard; do not fake technician mapping. Existing service history total_cost and odometer NOT NULL require approved real values/unknown representation.
- S08 (01/06): V11 actor_user_id BIGINT NOT NULL, no actor-kind column in source; design USER/SYSTEM/GUEST and legacy unknown provenance before migration. Preserve separate security audit.
- S09 (05): V14 nullable unique invoice_no; require assigned number before issue, one active invoice/job, DB-level duplicate payment/idempotency design, exact monetary scale. V30 amount NUMERIC(19,2) > 0 and nullable reference_no; normalize references and handle retries; no new constraint without legacy preflight.
- S10 (02/03/06): proposed authoritative ownership periods with UTC inclusive start/exclusive end, one active period and no overlap; explicit audited transfer updates current owner and period rows atomically under vehicle/ownership locks. Current verified period only, including A->B->A (first A period stays hidden). Date alone cannot distinguish same-day transfer; require authoritative service instant or period reference. Do not invent legacy start dates or expose ambiguous records. Preserve original job/invoice customer associations; coordinate active jobs/appointments/invoices before transfer. Dedicated customer-visible summary; endpoint remains disabled. Member02 owns transfer/access, Member03 job association, Member06 history filtering/DTO, Member01 security/schema.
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

- 02/03: reported agreement on appointment method and restrictions; conditional implementation acceptance only. Confirm real PostgreSQL lock graph and source implementation (section 7).
- 03/04: cancellation compensation, consumed stock versus unused, number allocation, terminal state protection.
- 03/05: authoritative pricing, immutable completion snapshot, zero-total/credit policy and CLOSED gate.
- 03/06/01: same-transaction actor-aware history creation, known history values and no fake system ID.
- 02/06: ownership-period filtering, customer-visible summary, consent invalidation and safe notification retry.
- All: exact reviewed SHAs, evidence of isolated PG tests (including actual executed/skipped counts), proposed migration SQL outside active Flyway directory, and independent sign-off.

Draft for coordination only. This document changes no application behavior. No shared Supabase access, historical migration edits, official migration allocation, production deployment, or main merge is authorized.

## 7. Updated decisions and independently verified candidate evidence — 4 December 2026

### Independent Member01 candidates

| PR | Pinned head | Evidence |
|---|---|---|
| [#95](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/95) | ae7c97faf9f0c5d4c9e3dffb1dc6b8c65c48dbbe | [CI 47175363543](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/47175363543): both pass, 1213 regression incl. 7 new, 9 baseline PG; validation only, DO NOT MERGE |
| [#96](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/96) | b644e3ed8adb085ebca6a33b17f484c86bbf724f | [CI 47178859219](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/47178859219): both pass, 1217 regression incl. 11 new, 9 baseline PG; internal suspension helper not wired into CustomerService |
| [#97](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/97) | 1cb7ae0079e2e47d82241f6908b8389055d5142b | [CI 47193836381](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/47193836381): both pass, 1215 regression incl. 9 new, 9 baseline PG; internal actor type and USER-only bridge, no callers wired |

All three runs have zero failures/errors/skips in the reported suites; overlapping totals are not additive and are not combined integration evidence. #95 uses actual signed JWT/filter/controllers with mocked business services; #96 and #97 focused tests do not prove real DB rollback or concurrency. Prior #94 CI 47174479328 passed both on the previous head; fresh checks required for this revision. Main and member branch pins in section 1 remain unchanged.

### Appointment and job integration
Members02/03 report agreement on completeFromJobCard(Long appointmentId, Long jobCardId, AccountPrincipal actor). Member02 owns appointment implementation and Member03 orchestration/linkage. Internal method joins existing transaction (MANDATORY preferred). Validate trusted actor, permissions and actual linkage; linked COMPLETED job transitions APPROVED appointment to DONE atomically, preserving notes/metadata and exactly one audit per actual transition. Reject staff/customer cancellation, manual completion and conflicting terminal changes after linkage with 409; eligible unlinked manual completion remains available. Walk-ins permitted. Repeat successful completion preserves timestamps and creates no duplicate audits/history. Conditional lock order in section 3 requires actual PG verification, not proof by assertion. Member04 stock validation joins completion without second deduction; Member05 confirms CLOSED/payment and zero-total cases; Member06 confirms required history/audit rollback.

### Suspension / reactivation
Member01 #96 proposes revokeForCustomerSuspension(Customer lockedCustomer, AccountPrincipal actor). Member02 calls once before ACTIVE -> SUSPENDED, after customer write lock, in one READ_COMMITTED transaction; lock account second, refresh clean account, increment credential version, invalidate outstanding challenges, append security audit, then persist status and required business audit. Repeat suspension no-op; no-account status change still allowed. Preserve password/proof, enabled flag, recovery identity/throttle and grants. Reactivation must never automatically enable or bypass onboarding. Pre-adoption suspended accounts may have unrevoked tokens. Proposed additional revocation/challenge invalidation at each genuine SUSPENDED -> ACTIVE transition awaits Member02 agreement and separate review; not implemented by #96. No release with unsafe legacy reactivation. Verify signed login/me, both race orderings, challenge issue/redeem, contact changes, actual rollback and idempotency. Original Member02 local authorization remains pinned; new candidates need separate synchronization authorization.

### Timestamp standard
Business schedules, dates and report day boundaries use Asia/Colombo with injected Clock. Actual event instants (cancel/reject/create/update/audit/delivery/retry) target UTC Instant and TIMESTAMPTZ for new contracts; display in Colombo. Preserve existing timezone-less TIMESTAMP/LocalDateTime semantics until historical compatibility is assessed; never silently reinterpret or rewrite legacy values. Deterministic tests across JVM default timezones and UTC/Colombo midnight. Member02 owns appointment clock review, Member06 audit/notification/report timing, Member01 coordination. No conversion authorized by this document.

### Audit attribution and remaining confirmations
#97 AuditActor is attribution, not authorization. Same authenticated USER principal for staff-triggered job/history/reminder writes, including nested calls. Existing V11 USER bridge requires transaction; SYSTEM/GUEST writes refused until separately approved persistence schema. Do not substitute arbitrary positive system ID. Preserve separate security audit. Legacy provenance unverified unless evidence exists. Actual rollback, privacy and concurrent history tests remain required.

Member04 reports acceptance of #93 review corrections; new commit and independent Inventory PG run pending. Member05 confirmed restored reporting methods and CI; real billing concurrency pending. Member06 acknowledges priorities; published scoped implementation/evidence pending. #95 characterized current service:create part issue and service:update job status boundary; Member01/03/04/05 must decide action-specific permissions before release, no broadening authorized. Member02 legacy revocation agreement pending. Ownership transfer/schema/privacy and timestamp compatibility remain proposals, not final implementation approval. No migration number or hosted access authorized.


## 8. Release execution register — 5 December 2026 (Revision 04)

This section supersedes outdated evidence/status in sections 1, 5 and 7; earlier sections are retained as historical design context. All proposals remain conditional. This revision authorizes no merge, shared Supabase access, schema migration, endpoint activation or deployment.

### 8.1 Candidate evidence and ownership

| Gate | Pinned evidence | Current decision |
|---|---|---|
| Authentication helper #99 | adc7262e5609fc68e143ee5634e3cda79dde1077; [CI 47204996947](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/47204996947) | 1225 executed regression + 13 isolated full-context tests passed; both mandatory checks green; helper candidate frozen, independent review and production caller pending |
| Billing #86 | f485c5dcdb93895402e979115ff458168017ba9e; [CI 47475569204](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/47475569204) | 1233 executed regression + 17 isolated full-context tests passed (8 billing incl guard); concurrency milestone accepted; adapter, permissions, settlement and financial audit pending |
| Combined #100 | de5adc673cfd89b83434c03225cd32f088e0db18; [CI 47494625729](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/47494625729) | 1252 executed regression + 21 isolated full-context tests = 1273 passed, 0 failures/errors; both checks green; validation-only DO NOT MERGE |
| Member02 | published 1b5094fab0b0d8f7a41317cb9c23b89de92f8ba3; finalization branch not found in current GitHub search | Prior approved local synchronization SHA/evidence missing; reported C01 suspension 25/25 and V03 525/525 incl 48 focused are not independently verified |
| Member03 | 775f203460672e615444edb9c28b69fdd1f0ab0e (last verified) | Requires synchronized lifecycle and schema proposal |
| Member04 | #93 0a9c18b6d79055bdbb20bef55980dd7012e50b4f | Corrected source and real PG evidence pending |
| Member06 | #97 1cb7ae0079e2e47d82241f6908b8389055d5142b is Member01 dependency only | Actual history/actor/privacy and reminder integration pending |

Billing ITs (8) were intentionally skipped during non-PG regression and all executed in PG phase. Never add overlapping independent PR totals or the repeated poisoned-environment regression. #100 is compatible code in one build, not proof of end-to-end business integration.

### 8.2 Customer status and vehicle ownership

Member02 explicitly agrees to the legacy reactivation safeguard. Proposed scoped implementation uses exact #99 helper `revokeForCustomerReactivation(Customer lockedCustomer, AccountPrincipal actor)` before SUSPENDED -> ACTIVE; MANDATORY within authorized customer-first/account-second transaction; preserve account state/password/proof; invalidate credential version/challenges, write security and CUSTOMER_ACTIVATED business audit atomically. Authorized repeats no-op. Separate from previously authorized local synchronization; confirm baseline SHA and obtain coordinator authorization before incorporating the new dependency. Require actual login/HTTP status transitions, recovery/onboarding/contact races, PostgreSQL rollback and real lock waits.

V03 is a sensitive operation separate from normal vehicle PUT. Proposed PATCH /api/v1/vehicles/{id}/owner remains disabled. Require exclusively OWNER role, vehicle:update, trusted business principal with employee UUID, no linked customer identity; reject mixed roles and anonymous/customer/technical/cashier. Both customers ACTIVE and vehicle active; distinct target, verified reason. Block PENDING, IN_PROGRESS, COMPLETED jobs and PENDING/APPROVED appointments or unresolved linked guest bookings. CLOSED alone is insufficient: verify financial settlement and no contradictory legacy state. CANCELLED requires completed compensation. Preserve historical job/invoice/customer links. One verified current ownership period, no overlap, UTC boundaries and repeated A->B->A privacy; no fabricated legacy dates. Suppress previous-owner pending reminders without rewriting history; recheck consent and ownership before new delivery. USER audit from accountId, not technician UUID or system fallback. Proposed customer locks ascending IDs then vehicle lock, re-read relationship; other writers must share a compatible protocol. This is not a proven global lock order: validate against job->appointment, job->stock and job->invoice paths and FK/ORM locks. Keep V03 and customer history disabled pending owner agreement, schema and real PG tests.

### 8.3 Financial and lifecycle decisions requiring sign-off

- Initial supported transitions: PENDING -> IN_PROGRESS -> COMPLETED -> CLOSED. No direct status shortcuts, terminal reopen or mutation of frozen billable lines. Cancellation only after approved stock/appointment/finance compensation contract.
- At COMPLETED: stock verification without additional deduction, actual linked appointment completion, history exactly once, trusted actor audit, all mandatory writes in one transaction. No swallowed mandatory history failures. Job number generation must be collision-safe across walk-ins and different appointments.
- At CLOSED: exactly one noncancelled valid settled invoice with original job/customer/vehicle identity and exact total = payments. Current #86 helper selects latest noncancelled invoice without proving uniqueness or acquiring the closure lock. Use job->invoice order, re-read after locking, reject ambiguous duplicate invoices. Invoice-only paths must not acquire job after invoice.
- Zero total: current issue() makes ISSUED but payment >0 forbids settlement. Proposed legitimate authorized zero-total issuance settles atomically without inserting a fake payment; explicit reason/audit. Until joint decision, reject zero total issuance rather than strand invoices. No new refund/reversal scope.
- Financial API mapping per existing central API matrix: billing:read/create/issue/cancel and payment:create/read; initial OWNER-only for new operations, retain delegated billing:calculate only. No new seed or route activation before sign-off. #86 draft creation race uses mocked JobBillingAdapter; require real adapter with authoritative persisted price/rate snapshots and real service schema. Reference normalization/scope/idempotency and DB uniqueness still require M05 decision.

### 8.4 Schema reconciliation handoff (not executable migration)

| Concern | Source fact / risk | Required evidence before approving an unversioned proposal |
|---|---|---|
| Job identifiers and numbering | V8 SERIAL/INTEGER; V13 job item/part and V14 invoice FKs INTEGER. M04 local draft backfills JOB-<id>, but does not solve concurrent allocation. | M03/04/05 agree retain or widen IDs as a single FK-compatible decision; inspect current values, dependent FKs/indexes, collision/overflow and numbering initialization; prove concurrent create uniqueness; no blind ID widening. |
| Job customer/vehicle/employee | V8 customer_id, vehicle_id INT nullable; Java Long, employee UUID; local draft adds UUID column without employee FK. | Verify actual referenced types, null/orphan counts, verified mapping, and delete semantics; never invent staff assignments. |
| Appointment linkage | Absent in V8 and M04 draft; M03 proposes nullable unique non-null link. | Confirm referenced type, FK restrict/no destructive cascade, duplicate preflight, walk-ins and create/cancel race. |
| Job time and details | M04 draft copies created_at to job_date and adds fields; historical date semantics not established. | M03 approve interpretation, unknown/null preservation, timestamp semantics and collision-free legacy backfill. |
| Catalogue and stock | V8 price required, V13 labour/part qty DOUBLE PRECISION and nullable price fields; existing mapped catalogue gaps. | M03/04/05 agree authoritative source, rounding/scale, legacy values, part ledger validation and immutable snapshot. No default invented price. |
| Finance | V14 job index nonunique; V30 positive payment amount, nullable reference, no uniqueness constraint. | Verify duplicate active invoices and reference conflicts; decide normalized key, retry behaviour and constraint strategy without deleting legacy rows. |
| History | V9 job_id UNIQUE; V33 explicitly refuses any populated service_history before technician UUID conversion. | For nonempty pre-V33 state, STOP: verified employee mapping and separately reviewed recovery strategy required; never edit V33 or bypass its guard. Preserve historical rows, actual odometer/cost and provenance. |
| Audit/ownership/reminders | V11 USER FK requires valid actor; typed SYSTEM/GUEST persistence unresolved; ownership period and reminder schema not approved. | Agree actor/legacy unknown representation, exact period references, privacy-safe query, old reminder suppression and delivery race evidence. |

Preflight must be on verified disposable PostgreSQL first, with schema inventory (columns, types, defaults, indexes, constraints, dependencies and Flyway versions/checksums), aggregate counts for orphans/duplicates/nulls/legacy history, and synthetic populated upgrade fixtures. Do not export personal data into review comments. Compare fresh install and populated upgrade, preserve valid rows and associations, reject invalid legacy cases without partial changes; rehearse rollback/restore. If target is not verified disposable, stop. Hosted preflight and migration require separate authorization. No SQL is applied by this document; the local M04 draft is not a release migration.

### 8.5 Critical path / definition of done

| Gate | Lead / dependencies | Exit evidence |
|---|---|---|
| G1 customer/appointment foundation | 02 + 01 | Authorized local integration SHA; preserve 68-method union and six-suite runner; then scoped C01 actual caller/HTTP/concurrency acceptance |
| G2 workshop and schema design | 03 + 04 + 05 + 06 | Joint corrected source for shared ServiceJobServiceImpl and tests; agreed unversioned schema proposal, strict lifecycle and lock graph; isolated schema fixture acceptance |
| G3 stock/finance/history business flow | 03/04/05/06 + 01 | Real adapter, ledger restoration/price consistency, job->invoice clearance, atomic appointment/history/audit; no duplicate completion, injected write failures roll back |
| G4 security and privacy release boundary | 01 + 02/06 | Signed JWT exact route/permission tests; generic update bypass denied; V03 and customer history remain gated unless separately accepted; no live providers |
| G5 final combined acceptance | all | Pin all heads, reconcile overlaps, preserve all required suites (six Member02 plus billing and accepted stock/history); actual executed counts, no skipped required cases; fresh/populated disposable DB acceptance and frontend synthetic smoke |
| G6 controlled release | coordinator | Independent review, explicit merge order/authorization; separately approved hosted backup/schema preflight, migration and deployment; no shared tests |

Current blocker: no accessible Member02 finalization head or local candidate evidence, no corrected #93 head, no confirmed integrated M03/M06 source. G2 design can proceed in parallel with G1, but no speculative feature branches or release-ready claim. Review responses should identify precise gate, exact SHA, changed paths, raw test evidence, remaining limitations and required owner decision. Preserve protected main and reviewed branch pins until separate integration authorization.


## 9. Release convergence checkpoint — 6 December 2026

This section supersedes older evidence/status tables, not the safety constraints. No release authorization, Flyway allocation, or production activation is implied. Stop adding independent proof branches for primitives already rehearsed; prefer one synchronized candidate when reviewed dependency heads arrive.

### 9.1 Frozen evidence and incoming dependencies

| Candidate | Exact revision / CI | Evidence and scope |
|---|---|---|
| #103 C01 | `03e5419bec0bb4e5a4b29793355df15832a1caff`; [47503384975](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/47503384975) | 1329 regression + 48 isolated PG = 1377 executed; 68 security methods and 25 customer PG cases passed. Not the newly reported Member02 78-method revision. |
| #104 IAM/customer/billing | `9823728c32561d75b6e1e850c387c704acdebe51`; [47503752821](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/47503752821) | 1370 regression + 56 isolated PG = 1426; eight billing concurrency and eight signed-JWT boundary cases passed; real job adapter and new financial routes remain gated. |
| #105 actor/history | `f7a30feecf25b2adc7f412a455ec6cd4b2382263`; [47506823982](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/47506823982) | Preferred next integration reference, 1385 regression + 58 isolated PG = 1443. Actual history/audit constraint rollback with synthetic SQL job fixture; no real workshop caller or reminder delivery proven. |
| #94 schema | `03b9a073c9d565089cedd5aa162a36cad4221a28`; [47610917178](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/47610917178) | 1206 regression + 9 isolated PG, successful unallocated schema, catalogue, ownership, sequence rehearsals and V33 restore/readiness. These are SQL primitives, not production migrations or integrated application acceptance. |

Both mandatory CI jobs succeeded on each revision. Counts are executed tests per candidate, not cumulative across overlapping runs. Do not sum these numbers. Protected main remains `e3aff35f810e0cb188d3e346fcff6336fd4b83cc`. Member02 review branch remains `14bd7f283282ebf167370ae4e98b3995c45aa45c`; reported 78 SecurityFlowTest methods / 38 isolated PG await a new published SHA and independent evidence. Member03 remains `775f203460672e615444edb9c28b69fdd1f0ab0e`; local service-code commit `5cf3c9a30b6a7cbb12088dd3b0f0b424a9f23f7c` unavailable during GitHub comparison. Member04 #93 remains `0a9c18b6d79055bdbb20bef55980dd7012e50b4f`; Member05 #86 remains `f485c5dcdb93895402e979115ff458168017ba9e`. No new teammate acceptance inferred.

### 9.2 Proposed release scope freeze (coordinator and module owners to confirm)

Minimum operational release target: authenticated staff/customer flows already approved, authorized catalogue operations with reconciled legacy schema, Appointment -> Job Card -> labour/stock -> COMPLETED history/audit -> invoice/payment -> CLOSED. Financial and privacy constraints cannot be deferred simply to obtain a release date.

Recommend keeping ownership transfer (Member02 V11/V03), customer-facing history, guest/public booking, provider callbacks/delivery, deposits/refunds/reversals, branch capacity and new rescheduling gated. Service codes and FIXED/HOURLY/FREE expansion remain separate optional catalogue design unless explicitly included in release scope; baseline catalogue inserts and authoritative labour/part snapshots are mandatory. If flexible pricing is included, genuine zero-total issuance needs joint financial policy: no fabricated payment, auditable reason, exact reconciliation, no weakening positive payment constraint. Otherwise disable zero-total issuance explicitly. No unapproved feature removal or endpoint change is performed by this document.

The prior proposed A-B-A current-period-only history query is conservative and requires owner agreement. Do not auto-create a known ownership period from legacy vehicle.created_at, or classify legacy service price as FIXED/HOURLY without reviewed evidence. Catalogue rehearsal proves old price NOT NULL still prevents inserts that omit it; final compatibility strategy is a release blocker. No V34/V35 or other version allocation in this checkpoint.

### 9.3 Single integration queue and required evidence

| Order | Exit criterion | Dependency / owner | Current disposition |
|---|---|---|---|
| 1 | Publish isolated C01 delta, preserve original 68 method bodies and reconcile newer 78-method suite; rerun selected PG classes including actual contact-first overlap | 02 + 01 | Waiting on exact head; no force push |
| 2 | Pin joint schema proposal resolving all required mapped columns, legacy catalogue price, job number sequence, appointment unique FK and existing identifier types. Validate fresh and populated disposable V33 upgrade, no false defaults | 03 + 04 + 05 + 06 + 02 | Primitives passed; joint production design pending |
| 3 | Strict job transitions, authenticated actor, locked labour edits, verified original stock-out/restoration and authoritative price snapshots; jointly reconcile shared ServiceJobServiceImpl and tests | 03 + 04 | Corrected heads pending |
| 4 | Internal linked-appointment completion, prevent cancel/complete/not-completed bypass, use same transaction; actual history adapter on genuine COMPLETED, preserve provenance and rollback | 02 + 03 + 06 | #105 bridge passed, caller pending |
| 5 | Exactly one valid settled invoice on job lock, real billing adapter, authorized financial routes and auditable payment; zero-total decision | 05 + 03 + 01 | Financial clearance/real adapter pending |
| 6 | Combined signed JWT + real PG end-to-end flow, fresh and populated migration/restore checks and frontend synthetic smoke; independent review | All | Blocked on 1-5 |
| 7 | Separate controlled merge, hosted backup/preflight, migration and deployment authorizations | Coordinator | Not authorized |

Use the exact #105 reference for integration development; preserve original branches. Do not merge validation-only PRs directly. Incorporate the reviewed schema rehearsal runner separately, preserving the union of all guarded application suites rather than replacing the eight-suite runner with #94's original three-suite runner. No shared-database tests. The final candidate must contain only reviewed source deltas and authorized schema changes, not every historical validation branch.

### 9.4 Required contention and failure matrix

| Real PostgreSQL case | Required invariant |
|---|---|
| Same appointment linked concurrently; staff/customer cancellation or manual completion races | Exactly one linked job; losing operation rejects; no inconsistent appointment status; actual pg_blocking_pids evidence |
| Labour add/remove and stock issue/restore versus completion | Parent job lock serializes changes; terminal lines immutable; no double deduction/restoration; valid snapshots retained |
| Two stock issues from different jobs; removal with missing/duplicate original movement | Ordered item/balance locks; no oversell or unjustified restoration; atomic ledger/balance rollback |
| Completion followed by mandatory appointment/history/business audit failure | Entire job transition rolls back; no duplicate history or appointment audit on retry |
| Invoice draft/issue/pay/close overlap | Job then invoice lock where both needed; no reverse invoice-to-job lock; one valid invoice; exact paid amount; no premature closure |
| Ownership transfer versus appointment/job/billing creation or customer suspension (only if V11 enabled) | Shared compatible lock protocol and expected-owner revalidation; no stale eligibility or misattributed historical snapshot; prove both orderings |
| Previous-owner reminder and history access (only if feature enabled) | Period ID and current eligibility revalidated, no silent redirect or external delivery; fail closed on ambiguous legacy provenance |

Existing customer-first/vehicle lock proposal is NOT a global lock-order proof. Review each participating writer, actual FK/ORM locks, deadlock/timeouts and transaction isolation before introducing any reverse dependency. Where a feature remains disabled, prove default deny and no alternate bypass rather than expanding the release scope.

Next concrete input required: new scoped Member02 SHA and corrected Member03/04/05/06 dependencies plus central schema decision. No repeated synthetic proof work required unless it resolves an identified release blocker. Status: production release blocked, no permission/migration/deployment changes.
