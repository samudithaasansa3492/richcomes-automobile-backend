
#!/usr/bin/env bash
# Full Spring Boot tests against ephemeral local PostgreSQL.
# Never connects to shared Supabase.

set -euo pipefail
set +x

cd "$(dirname "$0")/.."

# --------------------------------------------------
# 1. Safety and environment validation
# --------------------------------------------------

test ! -e .env || {
    echo "STOP: checkout contains .env"
    exit 2
}

test -n "${JAVA_HOME:-}" && test -x "$JAVA_HOME/bin/java" || {
    echo "STOP: configure JAVA_HOME for Java 21"
    exit 2
}

"$JAVA_HOME/bin/javac" -version 2>&1 |
    grep -q '^javac 21\.' || {
        echo "STOP: Java 21 required"
        exit 2
    }

command -v docker >/dev/null &&
    docker info >/dev/null 2>&1 || {
        echo "STOP: local Docker daemon required"
        exit 2
    }

command -v openssl >/dev/null || {
    echo "STOP: openssl required"
    exit 2
}

# Never inherit external database or runtime overrides.
unset DB_URL DB_USERNAME DB_PASSWORD
unset PGHOST PGPORT PGUSER PGPASSWORD PGDATABASE
unset SPRING_DATASOURCE_URL
unset SPRING_DATASOURCE_USERNAME
unset SPRING_DATASOURCE_PASSWORD
unset SPRING_APPLICATION_JSON SPRING_CONFIG_IMPORT
unset JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS MAVEN_OPTS

# --------------------------------------------------
# 2. Create disposable workspace
# --------------------------------------------------

ROOT="$(mktemp -d /tmp/richcomes-context-validation.XXXXXX)"

NAME="richcomes-context-$(basename "$ROOT" | tr -cd '[:alnum:]')"

DB_PASSWORD="synthetic-$(date +%s)-${RANDOM}-${RANDOM}"

cleanup() {
    docker rm -f "$NAME" >/dev/null 2>&1 || true
    rm -rf -- "$ROOT"
}

trap cleanup EXIT

# --------------------------------------------------
# 3. Windows Git Bash compatibility
# --------------------------------------------------

KEY_PUBLIC_LOCATION="file:$ROOT/public.pem"
KEY_PRIVATE_LOCATION="file:$ROOT/private.pem"

TEST_TMP="$ROOT"
TEST_TMP_NATIVE="$ROOT"

if [[ "${OSTYPE:-}" == msys* ||
      "${OSTYPE:-}" == cygwin* ]]; then

    command -v cygpath >/dev/null || {
        echo "STOP: cygpath is required on Windows"
        exit 2
    }

    WIN_ROOT="$(cygpath -m "$ROOT")"

    KEY_PUBLIC_LOCATION="file:///${WIN_ROOT}/public.pem"
    KEY_PRIVATE_LOCATION="file:///${WIN_ROOT}/private.pem"

    TEST_TMP_NATIVE="$WIN_ROOT"
fi

# --------------------------------------------------
# 4. Generate disposable RSA keys
# --------------------------------------------------

echo "=== Generating disposable RSA test key pair ==="

openssl genpkey \
    -algorithm RSA \
    -pkeyopt rsa_keygen_bits:2048 \
    -out "$ROOT/private.pem" \
    >/dev/null 2>&1

openssl pkey \
    -in "$ROOT/private.pem" \
    -pubout \
    -out "$ROOT/public.pem" \
    >/dev/null 2>&1

chmod 600 "$ROOT/private.pem" "$ROOT/public.pem"

test -s "$ROOT/private.pem" || {
    echo "FAIL: private key was not generated"
    exit 1
}

test -s "$ROOT/public.pem" || {
    echo "FAIL: public key was not generated"
    exit 1
}

# --------------------------------------------------
# 5. Start isolated PostgreSQL
# --------------------------------------------------

echo "=== Starting ephemeral PostgreSQL (localhost only) ==="

docker run -d --rm \
    --name "$NAME" \
    --tmpfs /var/lib/postgresql/data:rw,nosuid,size=512m \
    -e POSTGRES_USER=postgres \
    -e POSTGRES_PASSWORD="$DB_PASSWORD" \
    -e POSTGRES_DB=richcomes_context \
    -p 127.0.0.1::5432 \
    postgres:17.12 >/dev/null

ready=0

for _ in $(seq 1 120); do

    if docker exec \
        -e "PGPASSWORD=$DB_PASSWORD" \
        "$NAME" \
        psql -X -qAt \
        -h 127.0.0.1 \
        -U postgres \
        -d postgres \
        -c 'SELECT 1' 2>/dev/null |
        grep -qx 1; then

        ready=1
        break
    fi

    sleep 0.5
done

test "$ready" -eq 1 || {
    echo "FAIL: disposable PostgreSQL not ready"
    exit 1
}

# --------------------------------------------------
# 6. Validate localhost-only database port
# --------------------------------------------------

binding="$(docker port "$NAME" 5432/tcp)"

[[ "$binding" =~ ^127\.0\.0\.1:([0-9]+)$ ]] || {
    echo "STOP: database port is not bound to localhost only"
    exit 2
}

port="${BASH_REMATCH[1]}"

# --------------------------------------------------
# 7. Create synthetic Supabase role fixtures
# --------------------------------------------------

docker exec -i \
    -e "PGPASSWORD=$DB_PASSWORD" \
    "$NAME" \
    psql -X -q \
    -v ON_ERROR_STOP=1 \
    -h 127.0.0.1 \
    -U postgres \
    -d postgres <<'SQL'
CREATE ROLE anon NOLOGIN;
CREATE ROLE authenticated NOLOGIN;
SQL

echo "PASS: disposable PostgreSQL and Supabase NOLOGIN role fixtures"

# --------------------------------------------------
# 8. Configure isolated database connection
# --------------------------------------------------

URL="jdbc:postgresql://127.0.0.1:${port}/richcomes_context?sslmode=disable"

# On Linux CI, run Flyway to the source-derived version on the disposable
# localhost PostgreSQL BEFORE ApplicationRunner. The production compatibility
# guard stays active. Windows Git Bash retains the existing Flyway startup
# behavior until the pre-migration helper is Windows-validated.
SPRING_FLYWAY_FLAG=true
if [[ "${OSTYPE:-}" != msys* && "${OSTYPE:-}" != cygwin* ]]; then
    bash scripts/prepare-isolated-context-schema.sh "$NAME" "$port" "$DB_PASSWORD" "$ROOT"
    SPRING_FLYWAY_FLAG=false
fi

# --------------------------------------------------
# 9. Schema diagnostics (read-only)
# --------------------------------------------------

diagnose_schema() {
    echo "=== Schema compatibility diagnostics (isolated DB only) ==="

    echo "--- Flyway migration history ---"

    docker exec \
        -e "PGPASSWORD=$DB_PASSWORD" \
        "$NAME" \
        psql -X -U postgres -d richcomes_context \
        -c "
        SELECT version, description, success
        FROM public.flyway_schema_history
        ORDER BY installed_rank DESC
        LIMIT 6;
        " || true

    echo "--- Customer verification columns ---"

    docker exec \
        -e "PGPASSWORD=$DB_PASSWORD" \
        "$NAME" \
        psql -X -U postgres -d richcomes_context \
        -c "
        SELECT COUNT(DISTINCT attname) AS verification_column_count
        FROM pg_attribute
        WHERE attrelid = to_regclass('garage.user_accounts')
          AND attnum > 0
          AND NOT attisdropped
          AND attname IN (
              'customer_verified_at',
              'customer_verified_by',
              'customer_verification_ref',
              'customer_verified_email',
              'customer_password_set_at'
          );
        " || true

    echo "--- Recovery challenge constraint ---"

    docker exec \
        -e "PGPASSWORD=$DB_PASSWORD" \
        "$NAME" \
        psql -X -U postgres -d richcomes_context \
        -c "
        SELECT
            conname,
            pg_get_constraintdef(oid) AS definition,
            (
                pg_get_constraintdef(oid)
                LIKE '%INITIAL_PASSWORD%'
            ) AS allows_initial_password
        FROM pg_constraint
        WHERE conrelid = to_regclass('garage.recovery_challenges')
          AND conname = 'recovery_challenges_purpose_check';
        " || true

    echo "--- Matching recovery constraints ---"

    docker exec \
        -e "PGPASSWORD=$DB_PASSWORD" \
        "$NAME" \
        psql -X -U postgres -d richcomes_context \
        -c "
        SELECT conname, pg_get_constraintdef(oid) AS definition
        FROM pg_constraint
        WHERE conrelid = to_regclass('garage.recovery_challenges')
          AND contype = 'c';
        " || true
}

# --------------------------------------------------
# 10. Run full-context integration tests
# --------------------------------------------------

echo "=== Full-context security tests plus PostgreSQL integration tests ==="

if env -i \
    HOME="$HOME" \
    USER="${USER:-codespace}" \
    PATH="$PATH" \
    JAVA_HOME="$JAVA_HOME" \
    TMPDIR="$TEST_TMP" \
    TEMP="$TEST_TMP_NATIVE" \
    TMP="$TEST_TMP_NATIVE" \
    DB_USERNAME=postgres \
    DB_PASSWORD="$DB_PASSWORD" \
    JWT_ISSUER="https://isolated-junit.invalid" \
    JWT_AUDIENCE=richcomes-test \
    JWT_PUBLIC_KEY_LOCATION="$KEY_PUBLIC_LOCATION" \
    JWT_PRIVATE_KEY_LOCATION="$KEY_PRIVATE_LOCATION" \
    RICHCOMES_LOCAL_PG_TESTS=YES \
    ./mvnw -B \
    -Djava.io.tmpdir="$TEST_TMP_NATIVE" \
    -Dtest=GarageApplicationTests,ServiceCategoryControllerTest,CashierPermissionPostgresIT,CustomerContactSecurityPostgresIT,CustomerCreationPostgresIT,CustomerReonboardingPostgresIT,AppointmentNotCompletedPostgresIT,BillingConcurrencyPostgresIT \
    -Dspring.flyway.enabled="$SPRING_FLYWAY_FLAG" \
    -Dspring.jpa.hibernate.ddl-auto=none \
    -Dspring.datasource.url="$URL" \
    -Dspring.datasource.username=postgres \
    -Dspring.datasource.password="$DB_PASSWORD" \
    -Dspring.datasource.driver-class-name=org.postgresql.Driver \
    -Dspring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect \
    test > "$ROOT/maven.log" 2>&1

then

    grep -E 'Tests run:|BUILD SUCCESS' \
        "$ROOT/maven.log" | tail -n 12

    echo "PASS: full-context Spring Boot tests completed in disposable DB"

else

    echo "=== FULL CONTEXT TEST FAILURE (no shared DB touched) ==="

    grep -m 12 -E \
        'Caused by:|Tests run:|expected:|but was:|ERROR:' \
        "$ROOT/maven.log" || true

    diagnose_schema

    tail -n 65 "$ROOT/maven.log"

    exit 1
fi

# --------------------------------------------------
# 11. Proposed schema rehearsal on this same disposable fixture only
# --------------------------------------------------
# Keep ordinary application acceptance above on unmodified V33. Never
# point these commands at an external database or an existing container.
# Windows remains on its previously supported path pending separate validation.
if [[ "${OSTYPE:-}" != msys* && "${OSTYPE:-}" != cygwin* ]]; then
    echo "=== Read-only disposable schema preflight ==="
    docker exec -i "$NAME" psql -X -v ON_ERROR_STOP=1 \
        -h /var/run/postgresql -U postgres -d richcomes_context \
        < docs/integration/disposable-schema-preflight.sql
    echo "=== Rollback-only unallocated schema reconciliation rehearsal ==="
    docker exec -i "$NAME" psql -X -v ON_ERROR_STOP=1 \
        -h /var/run/postgresql -U postgres -d richcomes_context \
        < docs/integration/disposable-schema-reconciliation-rehearsal.sql
    echo "=== Rollback-only service code and pricing rehearsal ==="
    docker exec -i "$NAME" psql -X -v ON_ERROR_STOP=1 \
        -h /var/run/postgresql -U postgres -d richcomes_context \
        < docs/integration/disposable-catalogue-pricing-rehearsal.sql
    echo "=== Rollback-only ownership period and transfer rehearsal ==="
    docker exec -i "$NAME" psql -X -v ON_ERROR_STOP=1 \
        -h /var/run/postgresql -U postgres -d richcomes_context \
        < docs/integration/disposable-ownership-period-rehearsal.sql

    # Validation-only numbering proof. This schema is deliberately separate
    # from garage; no production sequence, migration or Java mapping is added.
    # Use only the container created above, never a supplied database address.
    numbering_psql() {
        local app="$1"
        shift
        docker exec -i -e "PGAPPNAME=$app" "$NAME" \
            psql -X -qAt -v ON_ERROR_STOP=1 \
            -h /var/run/postgresql -U postgres -d richcomes_context "$@"
    }

    echo "=== Proposed job numbering: independent concurrent sessions ==="
    numbering_psql numbering_setup <<'SQL'
BEGIN;
SET LOCAL statement_timeout='10s';
SET LOCAL lock_timeout='5s';
SELECT 1 / CASE WHEN current_database()='richcomes_context'
    AND inet_server_addr() IS NULL AND current_user='postgres'
    AND (SELECT count(*) FROM public.flyway_schema_history)=33
    AND NOT EXISTS (SELECT 1 FROM public.flyway_schema_history WHERE NOT success)
    AND to_regnamespace('richcomes_numbering_rehearsal') IS NULL
    THEN 1 ELSE 0 END;
CREATE SCHEMA richcomes_numbering_rehearsal;
CREATE SEQUENCE richcomes_numbering_rehearsal.job_no_seq AS BIGINT CACHE 1;
CREATE FUNCTION richcomes_numbering_rehearsal.format_number(n bigint)
RETURNS text LANGUAGE sql IMMUTABLE STRICT
RETURN 'JOB-' || lpad(n::text,greatest(4,length(n::text)),'0');
CREATE TABLE richcomes_numbering_rehearsal.jobs (
    job_no text PRIMARY KEY DEFAULT richcomes_numbering_rehearsal.format_number(
        nextval('richcomes_numbering_rehearsal.job_no_seq'::regclass)),
    fixture text NOT NULL UNIQUE
);
INSERT INTO richcomes_numbering_rehearsal.jobs(job_no,fixture) VALUES
    ('JOB-0001','legacy-1'),('JOB-9999','legacy-9999'),('JOB-10000','legacy-10000');
SELECT setval('richcomes_numbering_rehearsal.job_no_seq',
    (SELECT max(substring(job_no FROM 5)::bigint)
     FROM richcomes_numbering_rehearsal.jobs),true);
COMMIT;
SQL

    # A holds an uncommitted insert while B independently inserts and proves
    # A's row remains invisible. B must not wait for A's commit to allocate.
    numbering_psql numbering_worker_a > "$ROOT/numbering-a.log" 2>&1 <<'SQL' &
BEGIN;
SET LOCAL statement_timeout='25s';
SET LOCAL lock_timeout='5s';
INSERT INTO richcomes_numbering_rehearsal.jobs(fixture) VALUES ('worker-a');
SELECT pg_sleep(12);
COMMIT;
SQL
    number_worker_pid=$!
    number_overlap_ready=0
    for _ in $(seq 1 40); do
        if numbering_psql numbering_observer -c \
            "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE application_name='numbering_worker_a' AND wait_event='PgSleep')" |
            grep -qx t; then
            number_overlap_ready=1
            break
        fi
        sleep 0.2
    done
    if [[ "$number_overlap_ready" -ne 1 ]]; then
        cat "$ROOT/numbering-a.log"
        echo "FAIL: did not observe first uncommitted allocation"
        exit 1
    fi
    numbering_psql numbering_worker_b <<'SQL'
BEGIN;
SET LOCAL statement_timeout='4s';
SET LOCAL lock_timeout='3s';
SELECT 1 / CASE WHEN NOT EXISTS
    (SELECT 1 FROM richcomes_numbering_rehearsal.jobs WHERE fixture='worker-a')
    THEN 1 ELSE 0 END;
INSERT INTO richcomes_numbering_rehearsal.jobs(fixture) VALUES ('worker-b');
SELECT 1 / CASE WHEN NOT EXISTS
    (SELECT 1 FROM richcomes_numbering_rehearsal.jobs WHERE fixture='worker-a')
    THEN 1 ELSE 0 END;
COMMIT;
SQL
    if ! wait "$number_worker_pid"; then
        cat "$ROOT/numbering-a.log"
        exit 1
    fi

    numbering_psql numbering_assert <<'SQL'
BEGIN;
SET LOCAL statement_timeout='10s';
SET LOCAL lock_timeout='5s';
SELECT 1 / CASE WHEN
    (SELECT job_no FROM richcomes_numbering_rehearsal.jobs WHERE fixture='worker-a')='JOB-10001'
    AND (SELECT job_no FROM richcomes_numbering_rehearsal.jobs WHERE fixture='worker-b')='JOB-10002'
    AND (SELECT count(*) FROM richcomes_numbering_rehearsal.jobs)=5
    AND (SELECT job_no FROM richcomes_numbering_rehearsal.jobs WHERE fixture='legacy-9999')='JOB-9999'
    AND (SELECT job_no FROM richcomes_numbering_rehearsal.jobs WHERE fixture='legacy-10000')='JOB-10000'
    THEN 1 ELSE 0 END;
INSERT INTO richcomes_numbering_rehearsal.jobs(fixture) VALUES ('rolled-back');
ROLLBACK;
BEGIN;
SET LOCAL statement_timeout='10s';
SET LOCAL lock_timeout='5s';
INSERT INTO richcomes_numbering_rehearsal.jobs(fixture) VALUES ('after-rollback');
SELECT 1 / CASE WHEN
    (SELECT job_no FROM richcomes_numbering_rehearsal.jobs WHERE fixture='after-rollback')='JOB-10004'
    AND NOT EXISTS (SELECT 1 FROM richcomes_numbering_rehearsal.jobs WHERE fixture='rolled-back')
    AND (SELECT count(*) FROM richcomes_numbering_rehearsal.jobs)=6
    THEN 1 ELSE 0 END;
DROP TABLE richcomes_numbering_rehearsal.jobs;
DROP SEQUENCE richcomes_numbering_rehearsal.job_no_seq;
DROP FUNCTION richcomes_numbering_rehearsal.format_number(bigint);
DROP SCHEMA richcomes_numbering_rehearsal;
COMMIT;
SELECT 1 / CASE WHEN to_regnamespace('richcomes_numbering_rehearsal') IS NULL
    THEN 1 ELSE 0 END;
SQL
    echo "PASS: independent concurrent sequence allocations, legacy suffix boundary, rollback gap and fixture cleanup"
fi

echo "PASS: no shared Supabase connection was configured"
