#!/usr/bin/env bash
# Build a test-only custom archive in a new socket-only PostgreSQL cluster.
set -euo pipefail
set +x
umask 077

die() { printf 'STOP: %s\n' "$*" >&2; exit 2; }
[[ $# == 1 ]] || die "Usage: bash scripts/create-synthetic-garage-fixture.sh <new-synthetic-garage.dump>"
fixture="$(realpath -m -- "$1")"
[[ -d "$(dirname "$fixture")" && ! -e "$fixture" ]] || die "Supply a new archive path in an existing directory"

cd "$(dirname "${BASH_SOURCE[0]}")/.."
[[ ! -e .env ]] || die "Refusing a checkout containing .env"
for tool in initdb pg_ctl psql createdb pg_dump; do
  command -v "$tool" >/dev/null || die "Required native PostgreSQL tool missing: $tool"
done

# Last reviewed schema and static seed SQL before the infrastructure cleanup.
schema_revision=e3aff35f810e0cb188d3e346fcff6336fd4b83cc
schema_path=src/main/resources/db/migration
git cat-file -e "$schema_revision:$schema_path" 2>/dev/null ||
  die "Schema revision $schema_revision is missing. Use a checkout with full repository history."

source scripts/local-postgres.sh
pg_work="$(mktemp -d /tmp/richcomes-fixture.XXXXXXXX)"
pg_data="$pg_work/data"
pg_port=15432
trap cleanup_local_postgres EXIT
start_local_postgres "$pg_port"
local_pg createdb -w richcomes_fixture

# Apply the historical SQL in numeric order. Tests create their own synthetic accounts and customers.
git ls-tree --name-only "$schema_revision:$schema_path" | sort -V > "$pg_work/schema-files"
while IFS= read -r sql_file; do
  git show "$schema_revision:$schema_path/$sql_file" > "$pg_work/schema.sql"
  local_pg psql -X -q -v ON_ERROR_STOP=1 --single-transaction -d richcomes_fixture -f "$pg_work/schema.sql"
done < "$pg_work/schema-files"

local_pg psql -X -q -v ON_ERROR_STOP=1 --single-transaction -d richcomes_fixture \
  -c "SET garage.synthetic_fixture = 'on'" -f scripts/prepare-synthetic-customer-fixture.sql

local_pg pg_dump --no-password --format=custom --schema=garage --no-owner --no-acl \
  --file="$pg_work/garage.dump" richcomes_fixture
(set -o noclobber; cat "$pg_work/garage.dump" > "$fixture")
printf 'Created synthetic fixture %s\n' "$fixture"
