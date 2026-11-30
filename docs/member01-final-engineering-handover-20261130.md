# Member 01 — Engineering completion and controlled integration handover

**Date:** 30 November 2026  
**Decision requested:** review and accept Member01 core engineering deliverables and the three tested follow-up PRs, separately from whole-system and production acceptance.  
**Not authorization to merge, migrate, provision, enable delivery or deploy.**

This document updates the status in [V31 engineering handover](member01-handover-v31.md) without altering its historical evidence. The assignment rubric has not been independently supplied; lecturer/team acceptance is still required. Do not claim all project functionality or all database mappings have been accepted.

## Integration status update — 30 November 2026

Protected main is now `e3aff35f810e0cb188d3e346fcff6336fd4b83cc`. PR #91 (merge `d2b00c2335820476aebde10d7f71ca59edf23d21`), #89 (merge `840e1430c8c954d91fef62b3f7e5324f48b252ca`) and #90 (merge `e3aff35f810e0cb188d3e346fcff6336fd4b83cc`) were separately approved and merged. Main's complete source tree equals the successful combined snapshot `e4a63357c214188d9dad51dc17ea29b4e3d9a3f8`. #91 and #89 post-merge checks passed. #90 [post-merge CI 46378551511](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/46378551511) was triggered; completion must be verified separately. PR #85 is documentation review only; #92 remains validation only and must not be merged. No hosted migration or deployment authorization. Member02's published contact-security branch and other modules remain separately pending acceptance. The older evidence below is historical, not the current branch status.

## 1. Historical Member01 deliverables at initial review

| Deliverable | Engineering status | Boundary |
| --- | --- | --- |
| Employee management and lifecycle | Core implemented on main | UUID employee identifier; separate numeric account identifier; active staff and assignment rules |
| User account management | Core implemented on main | Business/technical/customer identities, lifecycle, last active owner protection |
| Roles and permissions | Core implemented on main | OWNER, individually delegated CASHIER, technical ADMIN isolation, CUSTOMER self scope |
| Login and JWT | Core implemented on main | BCrypt, RS256, 15-minute access tokens, current DB identity and authorities, credential-version invalidation |
| Customer verification/recovery | Auth-side implementation on main | Keep real onboarding/recovery delivery disabled until approved proofing and provider handover; Member02 must wire and verify contact updates |
| Integration security | Implemented in draft #89 | Exact reviewed Member06 read paths, method-scoped authorization and billing regressions; new financial and customer-history routes remain denied |
| Database compatibility and test isolation | Implemented in draft #90 | V23/V32/V33 targeted guard; not a comprehensive ORM schema check |
| Required CI trigger | Implemented in draft #91 | All PRs run mandatory checks after approved merge |
| Combined validation | Draft #92 verified | Exact union of #89–91, validation only; do not merge |

Main remains `71d6a4815132ee4d49aa151554fa256d19583e1f`. Protection and both required status checks were verified. Original Member01 commit `e4dda452b7188b9d5af8f3b44b3744d3157beba1` has nine changed paths against its merge base. All nine path blobs and modes match main exactly, including documentation and three test files. No duplicate merge or branch deletion is necessary.

## 2. Exact acceptance evidence

| PR | Exact validated head | CI |
| --- | --- | --- |
| [#89](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/89) | `2c40f88712be3abe10eb244c3f0cdab5c87d7ac3` | [46300852998](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/46300852998) |
| [#90](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/90) | `198ec2b768c1ebd38c918ce5254a60756b46d8c6` | [46299774220](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/46299774220) |
| [#91](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/91) | `a890f488c725ee9259c47e6535df395a65dc214b` | [46297425106](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/46297425106) |
| [#92](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/92) | `cd0703a9af37cc512b5b3efefdd225d587321922` | [46304144886](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/46304144886) |

All four listed runs passed both mandatory jobs. Combined run: 1,205 selected regression tests (including 47 signed-JWT flow tests and 8 startup guard unit tests), plus 9 isolated PostgreSQL full-context tests, no failures/errors/skips. Actual V31/V32 rejection, V33 acceptance, populated legacy V32 rejection and preservation, metadata-only role without Flyway history SELECT, rollback of synthetic role, immutable source migration checksums, fresh/upgrade migration validation, 34-table isolated restore and Compose smoke passed. Source-only CRC checking and isolated fixture restore are distinct from a current hosted backup.

The hosted recovery database was separately checked read-only: applied V1–V31 ordered ranks, filenames, checksums and success flags match immutable source pins 31/31; 34 garage tables, RLS enabled on all, 122 policies, no V32/V33 applied. These observations are point-in-time metadata evidence, not exhaustive policy testing, migration authorization or a fresh recovery backup. Do not use either shared project for development tests.

## 3. Consolidated schema requirements register (not migration allocation)

| Owner | Entity/table | Verified missing mapped fields at V31 |
| --- | --- | --- |
| 03 | service_jobs | job_no, assigned_employee_id, job_date, expected_completion_date, actual_completion_date, complaint_description, notes |
| 03 | service_categories | is_active |
| 03 | service_items | description, standard_labour_hours, default_labour_rate, is_active |
| 06 | notifications | updated_at, retry_count, next_retry_at, provider_message_id |

Sixteen confirmed missing mapped fields in these reviewed entities. V32 adds four distinct delivery tracking fields; V33 aligns service_history.technician_id to UUID and rejects populated history until verified mapping. Neither resolves the sixteen above. This is not an exhaustive schema certification.

Additional requirements for review: service_items.price is NOT NULL but is not mapped by the current entity; preserve legacy price and agree pricing semantics with Members03/05 rather than inventing a backfill. Review service_items.category_id nullability and integer database IDs vs Java Long and BIGINT customer/vehicle references; reconcile related foreign keys, indexes, constraints and dependent billing/stock/history contracts. Do not blindly widen identifiers or delete existing columns/rows. Proposed nullable unique service_jobs.appointment_id is not included in the sixteen; it requires Member02/03 contract and schema approval. Confirm source and real PostgreSQL CRUD for every entity before release.

## 4. Dependency ownership and exit gates

| Owner | Required evidence before opening dependent routes or release |
| --- | --- |
| 02 | Exact published contact-security branch/commit; revocation hook wiring, both lock orderings, rollback and consent proof, no JWT or old challenge resurrection; customer ownership and appointment contracts |
| 03 | Reconcile UUID mapping from #88 with appointment linking; complete schema proposal including service_items; job number/transition/concurrency/rollback acceptance |
| 04 | Stock and GRN concurrency, decimal quantities, multi-store and job-parts integration; entity/schema acceptance |
| 05 | Reconcile #86 with #88; invoice lock, duplicate/overpayment/idempotency and ledger contract; permission matrix prior to enabling routes |
| 06 | Notification schema, trusted actor attribution, delivery eligibility/callback/retry, history completion consistency and financial-report correctness |
| 01 | Review member evidence, exact permission and audit contract, central migration plan, real OWNER handover, approved current backup/restore and release review |

Member03 reported cloud-working-copy tests; only published commit `43cec34a8a4ecbf4352ea7f2c867862eaecd55b7` is independently inspected. The actor-aware `completeFromJobCard(Long appointmentId, Long jobCardId, AccountPrincipal actor)` is conditionally accepted design, not implemented or tested evidence. Require trusted principal, validated linkage, consistent lock order, same transaction, unchanged staff notes, idempotent DONE audit and rollback on mandatory audit failure. COMPLETED/CLOSED and history timing await Members05/06.

## 5. Proposed audit actor contract (review only)

USER: trusted authenticated AccountPrincipal.accountId(), distinct from employee UUID, never from request DTO. Manual notification/reminder operations use USER attribution, including their downstream calls. SYSTEM: trusted scheduler/reconciliation/provider event after validation, not a fabricated account or current configured OWNER/ADMIN ID. GUEST: explicitly permitted unauthenticated booking or other approved entry point, no invented account ID, minimal non-sensitive correlation. Historical records of uncertain attribution remain explicitly unknown/unclassified; do not infer from current configuration or rewrite historical actor IDs. Agree durable actor-kind/reference rules, account lifecycle/retention and safe report semantics with Member06 before schema work. Preserve security audit separately. Mandatory business mutation and audit join the same transaction; duplicate/no-op requests must not duplicate events. No secrets or unredacted identity/contact information in audit snapshots. Business schedule Asia/Colombo; security time UTC; timestamp migration requires separate review.

## 6. Historical controlled review sequence — original proposal

1. Independently review #91 and obtain explicit merge authorization; retain both mandatory checks and protection. Recheck CI on exact current base/head before merge.
2. Independently review #89 and #90; require updated-base CI, preserve the exact tested changes, and obtain explicit approval for each merge. No merging of #92, no force pushes or branch deletions. Stop on any unexpected diff/conflict.
3. Keep normal runtime off the V31 hosted database for source requiring V33. Resolve all mapped schema gaps; obtain central approved additive migration plan, verified backup and rollback rehearsal before any hosted changes.
4. Verify Member02–06 exact sources and tests, execute isolated combined application acceptance and real CRUD/concurrency/rollback coverage; keep unapproved operations, real providers and customer history disabled.
5. Verify real OWNER handover without violating last-owner protection, safe configuration and current recovery plan, team/rubric acceptance and explicit release approval.

Review draft PR #92 as evidence only; close it without merge after reviewed integration acceptance. Prior passing CI on an exact snapshot does not transfer automatically to changed commits. Keep the quarantined project untouched.

**Historical disposition at initial review:** core Member01 implementation delivered on main; follow-up hardening delivered in separate unmerged PRs with combined isolated acceptance. Engineering handover is ready for review, but external dependency acceptance, authorized merges and production release remain open.
