# Backend release gates

Use the exact revision under review. Record the test environment and observed results.

- Run the default Java test suite and the applicable PostgreSQL integration checks on synthetic fixtures. See [test database safety](test-database-safety.md).
- Review changed endpoints with the module owners. Verify allowed actions and expected denials for OWNER, CASHIER, CUSTOMER, and technical ADMIN. Cover last-owner protection, concurrency and rollback where applicable.
- Confirm the target schema is compatible with the application release. Review PostgreSQL role grants, RLS, and the database safety and startup guards.
- Confirm an encrypted backup can be retrieved and restored to a separate authorized target. Review application data scope and the independent role, ACL, and managed-resource recovery plan. See [database backup and restore](database-backup-restore.md).
- Verify dedicated database credentials, JWT signing keys, and health probes in the approved environment. Keep customer onboarding, recovery, and outbound notifications disabled until the applicable operational approvals and delivery tests are complete.
- Obtain separate approval for any shared schema change, account provisioning, or deployment. Test and code-review evidence apply to the revision and environment actually reviewed.
