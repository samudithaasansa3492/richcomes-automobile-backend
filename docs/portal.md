# Garage portal

## Local check

Use JDK 21, Docker with a local Unix socket, Bash, curl, Python 3.9+ and OpenSSL. Run from a checkout without a .env file.

```sh
bash scripts/run-portal-local.sh
```

The script packages the API, creates a new loopback-only PostgreSQL container, applies the migrations and runs the API as a restricted runtime user. It exercises bookings, jobs, stock, invoices and payments, then prints three temporary local sign-ins. The server listens at http://127.0.0.1:18081. Ctrl+C removes its database. To run only the checks use `PORTAL_SMOKE_ONLY=1 bash scripts/run-portal-local.sh`. Email and SMS are disabled. Never copy fixture identities into an installation.

In the frontend checkout, use a current Node 22 LTS or newer and run

```sh
npm ci
API_TARGET=http://127.0.0.1:18081 npm run dev
```

## Deployment

- Publish the frontend dist directory with SPA fallback. Send /api/ to the API on the same HTTPS origin without stripping the prefix. Route /account-setup.html, /account-setup.js and /account-setup.css to Spring for the password setup flow. Keep actuator and database connections private.
- The API requires PostgreSQL and the full V1 through V38 schema. Validate the existing migration history and test restoring a current backup before upgrading. V33 rejects populated legacy service history. Reconcile technician identities and preserve that history before proceeding. V35 rejects duplicate active job invoices or reused external payment references. Check legacy service rates, store balances, and job/customer associations before opening writes.
- Use a separate migration process with schema-owner access. Stop that process when it finishes. Leave FLYWAY_ENABLED=false for the normal service. For fresh plain PostgreSQL, create the NOLOGIN browser roles in scripts/team-dev-supabase-roles.sql if absent. On a fresh V38 database the operator scripts are ops/security/lock-down-public-flyway-history.sql followed by ops/security/configure-v38-runtime-role.sql. The second script creates a NOLOGIN role. Provision its login and password privately. For existing roles review and apply the new sequence grants and ledger and payment policies through the DBA. Do not rerun fresh-only scripts over existing installations.
- Configure DB_URL, DB_USERNAME, DB_PASSWORD, JWT_ISSUER, JWT_AUDIENCE and file-based JWT_PRIVATE_KEY_LOCATION and JWT_PUBLIC_KEY_LOCATION through the environment. Use a dedicated key pair. Set RICHCOMES_INDEPENDENT_BILLING_ENABLED=true to expose the financial endpoints to authorized owners. Verify readiness, a signed login and a receipt in staging before cutover.
- Follow the existing owner bootstrap and recovery process. CUSTOMER_ONBOARDING_ENABLED and the recovery mail settings are separate controls. Customer sign-in requires owner verification, customer password setup and activation. No credentials or email provider are bundled.
- Both direct and completed-job invoices support draft review and issue. Direct parts leave stock on issue. Job parts leave stock on the job. The direct VAT rate is 18 percent. NORMAL, QT and QNT have zero VAT. Review the tax treatment before issuing real invoices. Only drafts can be cancelled. Post-issue credit notes and sales returns need a separate workflow.
