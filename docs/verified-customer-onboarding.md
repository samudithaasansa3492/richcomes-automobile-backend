# Verified CUSTOMER onboarding

## Why this replaces the former enrollment flow

The legacy account enrollment let staff supply a password and later enabled an account after an unrecorded identity check. Neither staff-supplied secrets nor an OWNER role by itself proves a garage customer's identity. Enrollment records non-document identity-proof metadata and uses a one-use customer-controlled challenge to set the initial password. The backend **rejects CUSTOMER authentication, including legacy mistakenly enabled accounts, unless both proof and customer-chosen initial password are recorded**.

## Staff enrollment flow

1. Trusted OWNER or individually delegated CASHIER creates an **existing ACTIVE Customer** identity via `POST /api/customer-accounts`, with `{"customerId":12,"username":"customer.one"}`. This creates a **disabled** account with a random cryptographically generated, unknown placeholder password hash. **The enrollment request has no password property.** Staff never choose or read the customer's initial secret.
2. OWNER personally verifies the claimant against the pre-existing garage Customer record **in person** (approved physical government-ID verification procedure, document authenticity and face match, reference kept in a separately controlled case system), confirms that the email on the Customer business record belongs to the claimant, and records the approved non-PII case reference via `POST /api/customer-accounts/{accountId}/verify-and-invite` with `{"caseReference":"CASE-00123"}`. Only OWNER + effective `customer:register` authority is accepted at both the JWT filter and service layer. A CASHIER with delegated registration **cannot** attest identity or send invitations.
3. The transaction records `customer_verified_at`, `customer_verified_by`, `customer_verification_ref` and `customer_verified_email`, revokes older tokens, and sends a 15-minute single-use token to the existing, verified Customer email through the configured TLS SMTP recovery service. The browser/customer never receives token material in API responses. If email delivery is unavailable the transaction fails and no verification/invitation is persisted. Reissuing an invite is throttled to once per minute. Raw identity documents, NIC, tokens and credentials must **not** be placed in the case reference, logs or audit event.
4. Customer visits the **client-owned HTTPS** setup page and posts `{"token":"<single-use-secret>","password":"<customer-chosen-strong-password>"}` to `POST /api/auth/recovery/initial-password`. The token is SHA-256 hashed in the database, stored only with 15-minute expiry and `INITIAL_PASSWORD` purpose, and is account-bound and credential-version-bound. It is consumed once; a reset or verify-email token cannot be substituted. Passwords must be between 15 and 72 Java characters, and no more than 72 UTF-8 bytes (BCrypt). Customer chooses the password without staff knowing it.
5. **Account remains disabled after password setup.** OWNER reviews the verified case and explicitly calls `PATCH /api/customer-accounts/{id}/activate`. The service rejects activation if proof is missing, customer email changed, account was not set up by the customer, Customer is inactive or actor is not OWNER. Only now can the customer log in with existing `POST /api/auth/login` and access `GET /api/customer/me`.

## Policy and deployment safeguards

- This implementation enforces an OWNER's auditable **attestation** and ownership of an email mailbox; **it cannot itself prove a person was physically identified**. A real garage-approved identity-proofing SOP, training, evidence custody, verification of business-customer email, privacy/retention rules and an authenticated client-facing HTTPS setup page are required before real customers are invited. A made-up case reference is not independent identity proof.
- Recovery and initial-password links use email. The recovery sender is **disabled by default** (`app.recovery.enabled=false`); it must be configured with a reviewed TLS SMTP sender, a legitimate from address and fixed client-owned `app.recovery.page` HTTPS URL. Without this, invitations fail closed.
- Customer status SUSPENDED invalidates login, email changes invalidate the existing recorded proof, and password setup does not enable the account. All sensitive response paths use `Cache-Control: no-store`; token/setup failures return generic responses without disclosing the target account.
- Password recovery for already enabled accounts continues via existing verified recovery-email routes; initial-password tokens are a separate purpose and cannot be redeemed for ordinary password recovery.
- Startup checks for the required proofing columns and initial-password challenge constraint. Use an approved compatible schema and confirm backup and restore readiness before rollout.
- OWNER can manually attest through the API, so operational signoff of the proof verification workflow remains a release gate. Never mark Issue #32 fully resolved until this SOP and actual customer-facing setup page are approved.


## First-party HTTPS account setup/recovery page (shipping code; deployment still required)

The backend now includes a dependency-free, same-origin page at `GET /account-setup.html` plus the exact public `/account-setup.js` and `/account-setup.css` assets. The page supports **all three recovery challenge purposes** used by the existing SMTP sender:

- `INITIAL_PASSWORD` → `POST /api/auth/recovery/initial-password` (new customer chooses the initial password; OWNER must separately activate afterward).
- `RESET_PASSWORD` → `POST /api/auth/recovery/reset`.
- `VERIFY_EMAIL` → `POST /api/auth/recovery/email/confirm`.

All three use the existing `#purpose=...&token=...` URL fragment. The page immediately removes the fragment from the visible address, refuses non-secure origins using `window.isSecureContext`, uses same-origin `fetch`, avoids cookies, local storage, analytics, external JS/CSS and password/token logging, and clears password input fields after submission. Its CSP disallows third-party resources and form navigation. Spring Security permits **only these three GET paths** anonymously; no business endpoint is opened.

**Deployment configuration:** serve Spring Boot behind an approved HTTPS origin with appropriate TLS termination, response caching controls, restrictive reverse-proxy referrer policy, and the correct public origin. Set `app.recovery.page=https://<approved-same-origin>/account-setup.html` (no query/fragment) and enable `app.recovery.enabled=true` **only with reviewed TLS SMTP**. Verify all purpose links in a disposable test environment, test delivery and client access across supported browsers, and confirm the exact URL in email templates. A page committed to GitHub is **not** a deployed HTTPS client; external DNS/TLS/SMTP configuration and operational verification are still outstanding. Customer enrollment remains gated separately by `CUSTOMER_ONBOARDING_ENABLED=false` until Issue #32 is signed off.

## Independent rollout feature flag (default OFF)

`CUSTOMER_ONBOARDING_ENABLED=false` (the default if unset) now blocks disabled-account enrollment, OWNER identity attestation/invitation, account activation, and customer initial-password setup. These fail before database changes or email delivery. Staff recovery email delivery can be configured independently; **`app.recovery.enabled=true` alone must not enable onboarding.**

Before setting `CUSTOMER_ONBOARDING_ENABLED=true` in a controlled deployment, obtain the physical identity verification SOP and evidence custodian signoff (Issue #32), the reviewed customer-owned HTTPS password setup frontend and sender domain, audited private TLS SMTP delivery, an approved compatible schema and verified backup and restore, and approved record retention and incident response. The feature flag never constitutes identity verification. Disable the flag immediately if the proofing process is suspended. The code still rejects all customer logins unless the individual account has recorded proof and a customer-chosen password.
