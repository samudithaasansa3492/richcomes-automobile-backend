# Member01 — final automated HTTP acceptance evidence (2026-11-30)

## Verified result

[GitHub Actions run 46354313412](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/46354313412) completed successfully on validation-only commit `7530cdefaa2adf67f6322eebfbe26defd242a0b3`, PR #92. Both required jobs passed. Java/PostgreSQL job 141634730580 and poisoned-environment job 141634730880 logs independently inspected: 1,206 regression tests (duplicated across jobs, counted once), nine isolated PostgreSQL context tests, all zero failures/errors/skips; 54 real sequential HTTP requests passed with response assertions on a running disposable Docker Spring Boot/PostgreSQL backend. This is Python-based HTTP acceptance, not execution of the Postman collection or the student's own laptop. No additional runtime or production validation is claimed.

Exact candidate production-code union remains `e4a63357c214188d9dad51dc17ea29b4e3d9a3f8` (green run 46353105346). The subsequent validation commit adds only the acceptance script and its invocation in the existing CI smoke step. Do NOT merge PR #92.

## Actual HTTP log evidence

The following labels and statuses are extracted from the successful run, not merely expected results. Error status responses are deliberate negative tests.

| # | Scenario | Actual HTTP | Result |
|---|---|---:|---|
| 01 | readiness | 200 | PASS |
| 02 | owner login | 200 | PASS |
| 03 | owner identity | 200 | PASS |
| 04 | cashier login | 200 | PASS |
| 05 | cashier identity | 200 | PASS |
| 06 | invalid password | 401 | PASS |
| 07 | missing bearer | 401 | PASS |
| 08 | tampered bearer | 401 | PASS |
| 09 | owner employees | 200 | PASS |
| 10 | cashier employees denied | 403 | PASS |
| 11 | account page | 200 | PASS |
| 12 | cashier accounts denied | 403 | PASS |
| 13 | owner self-disable denied | 403 | PASS |
| 14 | owner self-role change denied | 403 | PASS |
| 15 | initial grants empty | 200 | PASS |
| 16 | vehicle before grant denied | 403 | PASS |
| 17 | grant vehicle read | 200 | PASS |
| 18 | same token sees grant | 200 | PASS |
| 19 | cashier self-grant denied | 403 | PASS |
| 20 | employee permission delegation denied | 400 | PASS |
| 21 | revoke vehicle read | 200 | PASS |
| 22 | same token sees revocation | 200 | PASS |
| 23 | vehicle after revoke denied | 403 | PASS |
| 24 | cashier audit denied | 403 | PASS |
| 25 | grant registration | 200 | PASS |
| 26 | same token sees registration grant | 200 | PASS |
| 27 | cashier activation denied | 403 | PASS |
| 28 | revoke registration | 200 | PASS |
| 29 | same token sees registration revoke | 200 | PASS |
| 30 | staff customer profile denied | 403 | PASS |
| 31 | unapproved invoice list denied | 403 | PASS |
| 32 | unknown history route denied | 403 | PASS |
| 33 | create synthetic employee | 201 | PASS |
| 34 | read employee | 200 | PASS |
| 35 | duplicate employee denied | 409 | PASS |
| 36 | update employee | 200 | PASS |
| 37 | ADMIN assignment denied | 400 | PASS |
| 38 | create disabled account | 201 | PASS |
| 39 | account metadata | 200 | PASS |
| 40 | disabled login denied | 401 | PASS |
| 41 | replace role set | 200 | PASS |
| 42 | enable account | 200 | PASS |
| 43 | synthetic account login | 200 | PASS |
| 44 | synthetic cashier identity | 200 | PASS |
| 45 | disable account | 200 | PASS |
| 46 | old JWT denied | 401 | PASS |
| 47 | reactivate account | 200 | PASS |
| 48 | old JWT still denied after reactivation | 401 | PASS |
| 49 | fresh login after reactivation | 200 | PASS |
| 50 | fresh JWT identity | 200 | PASS |
| 51 | disable again | 200 | PASS |
| 52 | deactivate synthetic employee | 200 | PASS |
| 53 | inactive employee enable denied | 409 | PASS |
| 54 | owner preserved | 200 | PASS |

## Safety and scope

The test script runs only with CI opt-in; inspects disposable Compose labels, private tmpfs database and backend loopback binding, exact internal JDBC target, local synthetic credential file permissions and disabled provider/onboarding/recovery flags; emits status/labels without token or raw response bodies. CI logs confirm V31/V32 startup rejection, V33 populated-legacy preservation rejection and successful V33 isolated startup, fresh/upgrade migration tests and isolated restore. No shared Supabase connection was configured. No new migration, shared database write, main merge or deployment occurred in this acceptance work.

This closes the automated HTTP acceptance evidence for the tested IAM candidate. It does not close all cross-member schema gaps, real customer onboarding/recovery, provider callbacks, full production acceptance or academic rubric requirements. Postman runtime and live lecturer demonstration remain separate.

## Integration status update — 30 November 2026

Protected main is now `e3aff35f810e0cb188d3e346fcff6336fd4b83cc`. PR #91 (merge `d2b00c2335820476aebde10d7f71ca59edf23d21`), #89 (merge `840e1430c8c954d91fef62b3f7e5324f48b252ca`) and #90 (merge `e3aff35f810e0cb188d3e346fcff6336fd4b83cc`) were separately approved and merged. Main's complete source tree equals the successful combined snapshot `e4a63357c214188d9dad51dc17ea29b4e3d9a3f8`. #91 and #89 post-merge checks passed. #90 [post-merge CI 46378551511](https://github.com/samudithaasansa3492/richcomes-automobile-backend/actions/runs/46378551511) was triggered; completion must be verified separately. PR #85 is documentation review only; #92 remains validation only and must not be merged. No hosted migration or deployment authorization. Member02's published contact-security branch and other modules remain separately pending acceptance. The older evidence below is historical, not the current branch status.

## Historical controlled review gate at HTTP evidence capture

Main at verification: `71d6a4815132ee4d49aa151554fa256d19583e1f`, protected.
- PR #91: ready for independent review; workflow-only. No human approval recorded.
- PR #89: security candidate `61d0a7bce2dd8a119437f0d317e6cb6e8553ce21`, individual and exact combined CI passed; draft.
- PR #90: targeted schema guard `198ec2b768c1ebd38c918ce5254a60756b46d8c6`, individual and exact combined CI passed; draft.
- PR #85: documentation handover, no code merge.
- PR #92: validation only; never merge.

Obtain independent approval and explicit integration authorization. Revalidate required checks on current base after each approved merge. Preserve pending teammates' work; no release or database authorization implied.
