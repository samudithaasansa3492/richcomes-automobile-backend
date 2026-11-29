#!/usr/bin/env bash
# CI-only source-derived migration preflight. The caller creates a disposable localhost PostgreSQL.
# No shared Supabase or Railway connections. Guard remains enabled in the application.
set -euo pipefail
set +x

[[ "$#" == 4 ]] || { echo "STOP: disposable container, port, synthetic password and workdir required" >&2; exit 2; }
name="$1"
port="$2"
password="$3"
workdir="$4"

[[ "$name" =~ ^richcomes-context-[A-Za-z0-9]+$ ]] ||
  { echo "STOP: unexpected CI container name" >&2; exit 2; }
[[ "$port" =~ ^[0-9]{4,5}$ ]] ||
  { echo "STOP: invalid localhost port" >&2; exit 2; }
[[ "$workdir" == /tmp/richcomes-context-validation.* && -d "$workdir" && ! -L "$workdir" ]] ||
  { echo "STOP: invalid CI-only working directory" >&2; exit 2; }
[[ -n "$password" && "$password" == synthetic-* ]] ||
  { echo "STOP: not a synthetic CI password" >&2; exit 2; }
test ! -e .env || { echo "STOP: .env is not allowed in isolated CI"; exit 2; }
command -v docker >/dev/null
[[ "$(docker inspect -f '{{.State.Running}}' "$name")" == true ]] ||
  { echo "STOP: disposable database container is not running" >&2; exit 2; }

# Refuse an externally published DB; only the already-checking caller may bind to loopback.
binding="$(docker port "$name" 5432/tcp)"
[[ "$binding" == "127.0.0.1:$port" ]] ||
  { echo "STOP: CI Postgres port is not localhost-only" >&2; exit 2; }

latest="$(python3 scripts/check-flyway-source-versions.py --latest)" || {
  echo "FAIL: source migration audit did not validate" >&2
  exit 1
}
[[ "$latest" =~ ^[0-9]+$ && "$latest" -ge 33 ]] ||
  { echo "STOP: V33 or newer source required for schema guard rehearsal" >&2; exit 2; }

url="jdbc:postgresql://127.0.0.1:${port}/richcomes_context?sslmode=disable"
mkdir -p "$workdir/libs"
echo "=== Compile and prepare isolated PostgreSQL Flyway classpath ==="
if ! env -i HOME="$HOME" USER="${USER:-runner}" PATH="$PATH" JAVA_HOME="$JAVA_HOME" \
  ./mvnw -B -DskipTests compile dependency:copy-dependencies \
    -DincludeScope=runtime -DoutputDirectory="$workdir/libs" > "$workdir/flyway-compile.log" 2>&1; then
  grep -E 'ERROR|BUILD FAILURE' "$workdir/flyway-compile.log" | tail -n 12 || true
  echo "FAIL: CI-only Flyway runtime classpath build failed"
  exit 1
fi

cat > "$workdir/CiFlywayMigrate.java" <<'JAVA'
import com.richcomes.garage.config.SchemaCompatibilityStartupGuard;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class CiFlywayMigrate {
    private static Flyway flyway(String url, String password, String target) {
        var config = Flyway.configure()
                .dataSource(url, "postgres", password)
                .locations("classpath:db/migration")
                .defaultSchema("public")
                .cleanDisabled(true);
        if (target != null) {
            config.target(MigrationVersion.fromVersion(target));
        }
        return config.load();
    }

    private static void verifyHistory(JdbcTemplate jdbc, int version) {
        String actual = jdbc.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE success)::text || ':' ||
                       MAX(version::int) FILTER (WHERE success)::text || ':' ||
                       COUNT(*) FILTER (WHERE NOT success)::text
                FROM public.flyway_schema_history
                WHERE version ~ '^[0-9]+$'
                """, String.class);
        if (!(version + ":" + version + ":0").equals(actual)) {
            throw new IllegalStateException("Unexpected disposable migration history: " + actual);
        }
    }

    private static void requireRejection(SchemaCompatibilityStartupGuard guard, int version) {
        try {
            guard.run(null);
        } catch (IllegalStateException expected) {
            if (expected.getMessage() == null ||
                !expected.getMessage().contains("required V32 notification columns or V33 technician UUID relationship missing")) {
                throw new AssertionError("Wrong startup guard rejection at V" + version, expected);
            }
            System.out.println("PASS: real PostgreSQL V" + version + " schema rejected by startup guard");
            return;
        }
        throw new AssertionError("Startup guard incorrectly accepted disposable V" + version);
    }

    // A synthetic metadata-only role is deliberately less privileged than
    // the deployed application role. All fixture DDL is rolled back.
    // The caller already validated the disposable container and loopback URL.
    private static void requireLimitedRoleAcceptance(DriverManagerDataSource dataSource, int version)
            throws java.sql.SQLException {
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                var jdbc = new JdbcTemplate(
                        new org.springframework.jdbc.datasource.SingleConnectionDataSource(connection, true));
                jdbc.execute("CREATE ROLE richcomes_ci_guard_reader NOLOGIN NOINHERIT NOSUPERUSER "
                        + "NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS");
                jdbc.execute("GRANT USAGE ON SCHEMA garage, public TO richcomes_ci_guard_reader");
                jdbc.execute("SET LOCAL ROLE richcomes_ci_guard_reader");

                String actor = jdbc.queryForObject("SELECT current_user", String.class);
                Boolean historyReadable = jdbc.queryForObject(
                        "SELECT has_table_privilege(current_user, 'public.flyway_schema_history', 'SELECT')",
                        Boolean.class);
                if (!"richcomes_ci_guard_reader".equals(actor) || !Boolean.FALSE.equals(historyReadable)) {
                    throw new AssertionError("Synthetic guard role is not isolated from Flyway history");
                }
                new SchemaCompatibilityStartupGuard(jdbc).run(null);
                System.out.println("PASS: real PostgreSQL V" + version
                        + " schema accepted by metadata-only role without Flyway history SELECT");
            } finally {
                connection.rollback();
            }
        }
    }

    // Clone the disposable V32 database, not a hosted database. The main CI
    // fixture remains empty; the populated clone is discarded with the container.
    private static void verifyV33PreservesLegacyHistory(String url, String password) {
        String maintenanceUrl = url.replace("/richcomes_context?", "/postgres?");
        String fixtureUrl = url.replace("/richcomes_context?", "/richcomes_v33_preservation?");
        var maintenance = new JdbcTemplate(new DriverManagerDataSource(maintenanceUrl, "postgres", password));
        maintenance.execute("CREATE DATABASE richcomes_v33_preservation TEMPLATE richcomes_context");
        var fixture = new JdbcTemplate(new DriverManagerDataSource(fixtureUrl, "postgres", password));
        verifyHistory(fixture, 32);
        Long customerId = fixture.queryForObject("""
                INSERT INTO garage.customers (customer_type, name, address, mobile, city)
                VALUES ('COMPANY', 'CI synthetic V33 customer', 'Synthetic address', '0700000000', 'Test city')
                RETURNING id
                """, Long.class);
        Long vehicleId = fixture.queryForObject("""
                INSERT INTO garage.vehicles (customer_id, vehicle_number, vehicle_type)
                VALUES (?, 'CI-0001', 'CAR') RETURNING id
                """, Long.class, customerId);
        Long historyId = fixture.queryForObject("""
                INSERT INTO garage.service_history
                    (vehicle_id, job_id, service_date, odometer, summary, technician_id, total_cost)
                VALUES (?, 900001, DATE '2026-01-01', 12345, 'Synthetic legacy history', 900002, 12.34)
                RETURNING id
                """, Long.class, vehicleId);
        String rowQuery = "SELECT to_jsonb(h)::text FROM garage.service_history h WHERE id = ?";
        String historyQuery = "SELECT jsonb_agg(to_jsonb(h) ORDER BY installed_rank)::text FROM public.flyway_schema_history h";
        String beforeRow = fixture.queryForObject(rowQuery, String.class, historyId);
        String beforeHistory = fixture.queryForObject(historyQuery, String.class);
        if (beforeRow == null || beforeHistory == null) {
            throw new AssertionError("Missing committed preservation fixture");
        }

        boolean rejected = false;
        try {
            flyway(fixtureUrl, password, "33").migrate();
        } catch (org.flywaydb.core.api.FlywayException expected) {
            for (Throwable cause = expected; cause != null; cause = cause.getCause()) {
                if (cause instanceof java.sql.SQLException sql
                        && "P0001".equals(sql.getSQLState())
                        && sql.getMessage() != null
                        && sql.getMessage().contains("Technician UUID migration blocked: existing service history requires verified employee ID mapping.")) {
                    rejected = true;
                    break;
                }
            }
            if (!rejected) {
                throw new AssertionError("V33 failed for an unexpected reason", expected);
            }
        }
        if (!rejected) {
            throw new AssertionError("V33 unexpectedly migrated populated legacy service history");
        }

        verifyHistory(fixture, 32);
        String afterRow = fixture.queryForObject(rowQuery, String.class, historyId);
        String afterHistory = fixture.queryForObject(historyQuery, String.class);
        Boolean legacySchemaPreserved = fixture.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM pg_attribute
                    WHERE attrelid = to_regclass('garage.service_history')
                      AND attname = 'technician_id' AND NOT attisdropped
                      AND atttypid = 'bigint'::regtype AND attnotnull
                ) AND NOT EXISTS (
                    SELECT 1 FROM pg_constraint
                    WHERE conrelid = to_regclass('garage.service_history')
                      AND conname = 'fk_service_history_technician'
                ) AND to_regclass('garage.idx_service_history_technician') IS NULL
                """, Boolean.class);
        if (!beforeRow.equals(afterRow) || !beforeHistory.equals(afterHistory)
                || !Boolean.TRUE.equals(legacySchemaPreserved)
                || !Long.valueOf(1).equals(fixture.queryForObject(
                        "SELECT count(*) FROM garage.service_history", Long.class))) {
            throw new AssertionError("Rejected V33 changed committed legacy history or schema");
        }
        System.out.println("PASS: real PostgreSQL V33 rejected populated V32; legacy row, schema and Flyway history preserved");
    }

    public static void main(String[] args) throws java.sql.SQLException {
        if (args.length != 3 ||
            !args[0].matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/richcomes_context\\?sslmode=disable") ||
            !args[1].startsWith("synthetic-") ||
            !args[2].matches("[0-9]+") || Integer.parseInt(args[2]) < 33) {
            throw new IllegalArgumentException("Only disposable CI localhost with V33+ source is allowed");
        }
        var dataSource = new DriverManagerDataSource(args[0], "postgres", args[1]);
        var jdbc = new JdbcTemplate(dataSource);
        var guard = new SchemaCompatibilityStartupGuard(jdbc);

        flyway(args[0], args[1], "31").migrate();
        verifyHistory(jdbc, 31);
        requireRejection(guard, 31);

        flyway(args[0], args[1], "32").migrate();
        verifyHistory(jdbc, 32);
        requireRejection(guard, 32);
        verifyV33PreservesLegacyHistory(args[0], args[1]);
        verifyHistory(jdbc, 32);
        if (!Long.valueOf(0).equals(jdbc.queryForObject(
                "SELECT count(*) FROM garage.service_history", Long.class))) {
            throw new AssertionError("Preservation fixture leaked into main disposable database");
        }

        var current = flyway(args[0], args[1], null);
        current.migrate();
        current.validate();
        int latest = Integer.parseInt(args[2]);
        verifyHistory(jdbc, latest);
        guard.run(null);
        System.out.println("PASS: real PostgreSQL V" + latest + " schema accepted by startup guard");
        requireLimitedRoleAcceptance(dataSource, latest);
        Boolean fixtureRemaining = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'richcomes_ci_guard_reader')",
                Boolean.class);
        if (!Boolean.FALSE.equals(fixtureRemaining)) {
            throw new AssertionError("Synthetic metadata role was not rolled back");
        }
        System.out.println("PASS: real PostgreSQL synthetic metadata role rolled back");
        System.out.println("PASS: Flyway current-source migration and checksum validation");
    }
}
JAVA

cp="target/classes:$workdir/libs/*:$workdir"
"$JAVA_HOME/bin/javac" -cp "$cp" -d "$workdir" "$workdir/CiFlywayMigrate.java"
if ! env -i HOME="$HOME" USER="${USER:-runner}" PATH="$PATH" JAVA_HOME="$JAVA_HOME" \
  "$JAVA_HOME/bin/java" -cp "$cp" CiFlywayMigrate "$url" "$password" "$latest" \
  > "$workdir/flyway-migrate.log" 2>&1; then
  grep -E 'FlywayException|ERROR|Caused by:|Migration |AssertionError|IllegalStateException' "$workdir/flyway-migrate.log" | tail -n 15 || true
  echo "FAIL: disposable migrations failed (source database untouched)"
  exit 1
fi

grep -F 'PASS: real PostgreSQL ' "$workdir/flyway-migrate.log"

history="$(docker exec "$name" psql -X -qAt -v ON_ERROR_STOP=1 \
  -U postgres -d richcomes_context -c \
  "SELECT COUNT(*)::text || ':' || MAX(version::int)::text
   FROM public.flyway_schema_history WHERE success AND version ~ '^[0-9]+$'")"
[[ "$history" == "$latest:$latest" ]] ||
  { echo "FAIL: expected exactly V1-V$latest migrations in disposable CI, found $history"; exit 1; }

# Additional metadata diagnostics after exercising the actual startup guard.
# Include V29 appointment cancellation constraint to detect partial migrations.
guard_ready="$(docker exec "$name" psql -X -qAt -v ON_ERROR_STOP=1 \
  -U postgres -d richcomes_context -c "
    SELECT
       (SELECT COUNT(DISTINCT attname) FROM pg_attribute
         WHERE attrelid=to_regclass('garage.user_accounts')
           AND attnum > 0 AND NOT attisdropped
           AND attname IN ('customer_verified_at','customer_verified_by',
                           'customer_verification_ref','customer_verified_email',
                           'customer_password_set_at')) = 5
       AND EXISTS (SELECT 1 FROM pg_constraint
         WHERE conrelid=to_regclass('garage.recovery_challenges')
           AND conname='recovery_challenges_purpose_check'
           AND pg_get_constraintdef(oid) LIKE '%INITIAL_PASSWORD%')
       AND (
         $latest < 29 OR EXISTS (SELECT 1 FROM pg_constraint
         WHERE conrelid=to_regclass('garage.appointments')
           AND conname='chk_appointment_cancellation'
           AND pg_get_constraintdef(oid) LIKE '%CANCELLED%')
       )
    ")"
[[ "$guard_ready" == t ]] ||
  { echo "FAIL: V23 security metadata or required post-V28 schema constraints absent"; exit 1; }
echo "PASS: CI-only V1-V$latest Flyway history and V23 security schema verified"
