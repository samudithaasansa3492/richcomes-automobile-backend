# Member 1 backend — isolated validation evidence (2026-11-15)

## Scope and evidence basis

Reviewed source commit: `7e26ebc57dad29fdfc11a291551319fffa2c7d8a` on `feature/developer-identity-recovery`.

This historical record covers isolated results reported by the developer on 2026-11-15. The Java runner is `scripts/validate-developer-recovery.py`. The PostgreSQL, HTTP and SMTP harnesses were temporary. These results apply only to the revision and environment reviewed at the time.

The environment used Java 21, Spring Boot 4.1.2, Hibernate 7.4.13.Final and disposable PostgreSQL 17.12 with no published database port or shared database access.

## Observed successful checks

| Area | Observed result |
| --- | --- |
| Source regression | Java 21 compile succeeded; **153 selected tests passed**, 0 failures, 0 errors and 0 skips using the checked-in validation runner |
| SQL/schema restrictions | Identity constraints, role seeds and browser-role/RLS grants were checked on disposable PostgreSQL |
| Technical operator provisioning | Real interactive `DeveloperAdminCommand` created enabled, Employee-independent, sole-ADMIN account plus audit; duplicate username refused with unchanged account/audit counts |
| Login and access | Real HTTP login issued JWT; `/api/auth/me` returned technical identity and only `technical:recovery`; technical ADMIN was forbidden from GET `/api/employees` (403) |
| JWT revocation | Original JWT accepted (200); changing `credential_version` on cloned database rejected old JWT (401) while newly issued JWT worked (200) |
| Recovery JPA transaction/locking | Real PostgreSQL verified-email enrollment, delivery-failure rollback, challenge issuance, exactly-one concurrent reset, audit atomicity and replay rejection |
| Recovery disabled HTTP boundaries | Public known/unknown requests both 202; invalid tokens 400; anonymous protected endpoints 401; technical ADMIN permitted; disabled enrollment rejected; DB state unchanged |
| First OWNER concurrency | Two competing provisioning requests visibly waited on OWNER role lock; exactly one created OWNER and one refused `OWNER_ALREADY_EXISTS` |
| Enabled recovery HTTP end-to-end | Verified-email enrollment/confirmation, cooldown, request/reset, token replay prevention, former JWT invalidated and new-password JWT accepted; expected account state and audit preserved |
| SMTP STARTTLS transport | Local capture SMTP successfully received email with trusted TLS; untrusted certificate and no-STARTTLS listener were refused; negative cases captured no message |
| Last OWNER concurrency | Real PostgreSQL simultaneous account disable vs Employee deactivation waited on role lock; exactly one operation succeeded, other rejected `LAST_ACTIVE_OWNER`, one active OWNER remained |

For SMTP tests, a self-signed certificate was trusted **only** by the disposable Java test process. No production mail provider, actual customer mailbox or Internet mail delivery was tested. For enabled recovery HTTP tests, a capture-only `JavaMailSender` received links; real SMTP STARTTLS was tested separately.

## Boundaries and remaining rollout work

1. **Database approval and recoverability:** Review compatible schema, backed-up data, restored privileges, and ordered application rollout separately.
2. **External configuration:** Supply real deployment SMTP credentials, sender identity and TLS configuration; verify actual provider delivery and DNS/operational requirements. Set up protected RSA signing keys, issuer/audience, connection secrets and environment management without committing secrets.
3. **Client-side flow:** Implement and review the client-owned HTTPS recovery page and support nullable `employeeId`; protect recovery link fragments from analytics, logs, link previews and unsafe redirects.
4. **Perimeter and retention:** Configure IP/gateway abuse rate limits, monitoring and retention cleanup for expired recovery challenges and security audit events. Plan operational access control and incident recovery.
5. **Broader quality gates:** Repeat applicable tests on the reviewed release revision and perform approved environment-specific smoke checks.
6. **Operational cleanup:** Remove only the specifically identified disposable test resources.

## Security outcomes and caveats

- The isolated tests demonstrate that independent ADMIN authentication does **not** imply business data access or OWNER rights.
- Public recovery requests deliberately return generic 202 responses so user existence is not disclosed; invalid link handling remains generic.
- Account-role isolation, durable per-account cooldown, token hashing and single-use redemption were exercised through the intended service or HTTP boundaries.
- Test harnesses ran with synthetic identities/passwords and `.invalid` addresses; interactive account passwords were entered into terminals, not captured in this evidence file.
- This is **review evidence**, not a statement that the application has already been deployed or fully certified production-ready.
