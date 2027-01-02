#!/usr/bin/env bash
# Run the existing PostgreSQL integration tests using a trusted synthetic fixture.
# Generate the custom archive with create-synthetic-garage-fixture.sh.
set -euo pipefail
set +x
umask 077

die() { printf 'STOP: %s\n' "$*" >&2; exit 2; }
[[ $# -ge 1 && $# -le 2 ]] ||
  die "Usage: bash scripts/validate-spring-context-isolated.sh <synthetic-garage.dump> [local-port]"
[[ $# -ne 2 || "$2" =~ ^[1-9][0-9]{0,4}$ ]] || die "Invalid local PostgreSQL port"
pg_port="${2:-15432}"
(( pg_port <= 65535 )) || die "Invalid local PostgreSQL port"
[[ -f "$1" && -r "$1" ]] || die "Supply a readable PostgreSQL custom archive"
fixture="$(realpath -- "$1")"

cd "$(dirname "${BASH_SOURCE[0]}")/.."
[[ ! -e .env ]] || die "Refusing a checkout containing .env"
[[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/javac" ]] || die "Set JAVA_HOME to a Java 21 JDK"
[[ "$("$JAVA_HOME/bin/javac" -version 2>&1)" == 'javac 21.'* ]] || die "Java 21 required"
for tool in initdb pg_ctl pg_restore psql createdb; do
  command -v "$tool" >/dev/null || die "Required native PostgreSQL tool missing: $tool"
done
env -i PATH="$PATH" pg_restore --format=custom --list -- "$fixture" >/dev/null ||
  die "Supply a trusted custom archive with the compatible garage schema and synthetic role and permission seeds"

source scripts/local-postgres.sh
pg_work="$(mktemp -d /tmp/richcomes-context.XXXXXXXX)"
pg_data="$pg_work/data"
trap cleanup_local_postgres EXIT
printf 'synthetic-%s-%s%s%s-%s%s%s\n' "$(date +%s)" "$RANDOM" "$RANDOM" "$RANDOM" \
  "$RANDOM" "$RANDOM" "$RANDOM" > "$pg_work/password"
start_local_postgres "$pg_port" "$pg_work/password"
rm -- "$pg_work/password"

local_pg createdb -w richcomes_context
# A schema-filtered restore selects objects in garage and omits the schema itself.
local_pg psql -X -q -v ON_ERROR_STOP=1 -d richcomes_context -c 'CREATE SCHEMA garage'
local_pg pg_restore --format=custom --no-password --single-transaction --no-owner --no-acl \
  --schema=garage --dbname=richcomes_context -- "$fixture"
seeds="$(local_pg psql -X -qAt -v ON_ERROR_STOP=1 -d richcomes_context -c "
  SELECT (SELECT count(*) FROM garage.roles WHERE code IN ('OWNER','CASHIER','ADMIN','CUSTOMER')) = 4
         AND (SELECT count(*) FROM garage.permissions WHERE code IN ('report:read','vehicle:read')) = 2
         AND NOT EXISTS (SELECT 1 FROM garage.user_accounts)")"
[[ "$seeds" == t ]] || die "Fixture must contain the role and permission seeds and no user accounts"

local_pg psql -X -q -v ON_ERROR_STOP=1 --single-transaction -d richcomes_context \
  -c "SET garage.synthetic_fixture = 'on'" -f scripts/prepare-synthetic-vehicle-fixture.sql

local_pg psql -X -q -v ON_ERROR_STOP=1 -d richcomes_context -f scripts/setup-isolated-runtime-role.sql
local_pg psql -X -q -v ON_ERROR_STOP=1 -d richcomes_context -f scripts/test-runtime-role.sql
printf 'PASS: Required runtime privileges and database access restrictions.\n'

password="synthetic-$(date +%s)-$RANDOM$RANDOM$RANDOM-$RANDOM$RANDOM$RANDOM"
printf "ALTER ROLE richcomes_runtime LOGIN PASSWORD '%s';\n" "$password" |
  local_pg psql -X -q -v ON_ERROR_STOP=1 -d richcomes_context

url="jdbc:postgresql://127.0.0.1:$pg_port/richcomes_context?sslmode=disable"
env -i HOME="$HOME" PATH="$JAVA_HOME/bin:$PATH" JAVA_HOME="$JAVA_HOME" \
  SPRING_DATASOURCE_URL="$url" \
  SPRING_DATASOURCE_USERNAME=richcomes_runtime SPRING_DATASOURCE_PASSWORD="$password" \
  JWT_ISSUER=https://isolated-junit.invalid JWT_AUDIENCE=richcomes-test \
  JWT_PUBLIC_KEY_LOCATION=classpath:/test-keys/public_key.pem \
  JWT_PRIVATE_KEY_LOCATION=classpath:/test-keys/private_key.pem \
  RICHCOMES_LOCAL_PG_TESTS=YES \
  ./mvnw -B -Dtest=GarageApplicationTests,ServiceCategoryControllerTest,CashierPermissionPostgresIT,VehiclePostgresIT test
printf 'PASS: Spring integration tests on disposable localhost PostgreSQL.\n'
