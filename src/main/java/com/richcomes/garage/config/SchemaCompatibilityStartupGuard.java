package com.richcomes.garage.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Refuse to expose the current API without required V23 and V32/V33 schema features.
 * A healthy DB connection alone does not mean the schema supports this release.
 * This checks PostgreSQL metadata without requiring the runtime role to
 * read or mutate the protected public.flyway_schema_history table.
 * <p>
 * This guard is only active for PostgreSQL (production-like) environments.
 * It is disabled for the 'test' profile which uses H2.
 */
@Component
@Profile("!test")
public final class SchemaCompatibilityStartupGuard implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    public SchemaCompatibilityStartupGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer columnCount = jdbc.queryForObject("""
                SELECT COUNT(DISTINCT attname)
                FROM pg_attribute
                WHERE attrelid = to_regclass('garage.user_accounts')
                  AND attnum > 0 AND NOT attisdropped
                  AND attname IN ('customer_verified_at', 'customer_verified_by',
                      'customer_verification_ref', 'customer_verified_email',
                      'customer_password_set_at')
                """, Integer.class);
        Boolean initialChallengeAllowed = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM pg_constraint
                    WHERE conrelid = to_regclass('garage.recovery_challenges')
                      AND conname = 'recovery_challenges_purpose_check'
                      AND pg_get_constraintdef(oid) LIKE '%INITIAL_PASSWORD%'
                )
                """, Boolean.class);
        if (columnCount == null || columnCount != 5 || !Boolean.TRUE.equals(initialChallengeAllowed)) {
            throw new IllegalStateException(
                    "Richcomes schema is not compatible with this API release. "
                    + "Apply reviewed V15-V23 separately after verified backup/restore. "
                    + "Never turn on Flyway in the normal application service to bypass this guard.");
        }

        // PR #88 maps these fields unconditionally. Disabled notification
        // providers do not make their entity mappings compatible with V31.
        // Read PostgreSQL catalogs only; the runtime role need not read Flyway history.
        Boolean notificationSchemaReady = jdbc.queryForObject("""
                SELECT COUNT(*) = 4
                FROM pg_attribute
                WHERE attrelid = to_regclass('garage.notifications')
                  AND attnum > 0 AND NOT attisdropped
                  AND (
                    (attname = 'delivery_status' AND atttypid = 'varchar'::regtype
                      AND atttypmod = 34 AND attnotnull)
                    OR (attname = 'delivered_at' AND atttypid = 'timestamptz'::regtype)
                    OR (attname = 'provider_error_code' AND atttypid = 'varchar'::regtype
                      AND atttypmod = 104)
                    OR (attname = 'last_callback_at' AND atttypid = 'timestamptz'::regtype)
                  )
                """, Boolean.class);
        Boolean historySchemaReady = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM pg_attribute a
                    JOIN pg_constraint c ON c.conrelid = a.attrelid
                    JOIN pg_attribute e ON e.attrelid = c.confrelid
                    WHERE a.attrelid = to_regclass('garage.service_history')
                      AND a.attnum > 0 AND NOT a.attisdropped
                      AND a.attname = 'technician_id' AND a.atttypid = 'uuid'::regtype
                      AND a.attnotnull
                      AND c.contype = 'f' AND c.convalidated
                      AND c.confrelid = to_regclass('garage.employees')
                      AND c.conkey = ARRAY[a.attnum] AND c.confkey = ARRAY[e.attnum]
                      AND e.attnum > 0 AND NOT e.attisdropped
                      AND e.attname = 'id' AND e.atttypid = 'uuid'::regtype
                )
                """, Boolean.class);
        if (!Boolean.TRUE.equals(notificationSchemaReady) || !Boolean.TRUE.equals(historySchemaReady)) {
            throw new IllegalStateException(
                    "Richcomes schema is not compatible with this API release: "
                    + "required V32 notification columns or V33 technician UUID relationship missing. "
                    + "Stop deployment; obtain separately reviewed migration and backup/restore approval. "
                    + "Never turn on Flyway in the normal application service to bypass this guard.");
        }

        Boolean portalReady = jdbc.queryForObject("""
                SELECT to_regclass('garage.service_job_number_seq') IS NOT NULL
                   AND to_regclass('garage.independent_payment_requests') IS NOT NULL
                   AND to_regclass('garage.cash_ledger_entries') IS NOT NULL
                   AND EXISTS (SELECT 1 FROM pg_attribute
                        WHERE attrelid = to_regclass('garage.sales_invoices')
                        AND attname = 'request_id' AND NOT attisdropped)
                   AND EXISTS (SELECT 1 FROM pg_attribute
                        WHERE attrelid = to_regclass('garage.grns')
                        AND attname = 'invoice_number' AND NOT attisdropped)
                """, Boolean.class);
        if (!Boolean.TRUE.equals(portalReady)) {
            throw new IllegalStateException("Richcomes schema is not compatible with the portal. "
                    + "Check V34–V38 and the approved database migration plan.");
        }
    }
}
