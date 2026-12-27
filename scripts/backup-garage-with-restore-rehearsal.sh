#!/usr/bin/env bash
# Export application data read-only and verify a restore in a fresh native PostgreSQL cluster.
set -euo pipefail
set +x
umask 077

die() { printf 'STOP: %s\n' "$*" >&2; exit 2; }
[[ $# == 0 ]] || die "Configure the source with PGHOST, PGPORT, PGDATABASE and PGUSER"
[[ "${PGPORT:-}" =~ ^[1-9][0-9]{0,4}$ ]] && (( PGPORT <= 65535 )) ||
  die "Set the source PGPORT explicitly"
[[ "${PGDATABASE:-}" =~ ^[A-Za-z0-9_.-]+$ && "${PGUSER:-}" =~ ^[A-Za-z0-9_.-]+$ ]] ||
  die "Set the source PGDATABASE and PGUSER explicitly"
[[ "${RICHCOMES_CONFIRM_SOURCE:-}" == "${PGHOST:-}:$PGPORT/$PGDATABASE" ]] ||
  die "Confirm the exact source as RICHCOMES_CONFIRM_SOURCE=host:port/database"
[[ "${RICHCOMES_WRITES_PAUSED:-}" == YES ]] ||
  die "Pause source writes and DDL, then set RICHCOMES_WRITES_PAUSED=YES"

source_connection=(env -i "PATH=$PATH" "PGHOST=${PGHOST:-}" "PGPORT=$PGPORT"
  "PGDATABASE=$PGDATABASE" "PGUSER=$PGUSER" PGCONNECT_TIMEOUT=10 PGGSSENCMODE=disable
  "PGOPTIONS=-c default_transaction_read_only=on")
if [[ "${PGHOST:-}" == /* && "$PGHOST" != *,* && -d "$PGHOST" ]]; then
  source_connection+=(PGSSLMODE=disable)
else
  [[ "${PGHOST:-}" =~ ^[A-Za-z0-9][A-Za-z0-9.-]*$ && "${PGSSLMODE:-}" == verify-full ]] ||
    die "Use a local Unix socket or a single TCP host with PGSSLMODE=verify-full"
  [[ "${PGSSLROOTCERT:-}" == /* && -r "$PGSSLROOTCERT" ]] ||
    die "Set PGSSLROOTCERT to an absolute readable CA certificate path"
  source_connection+=(PGSSLMODE=verify-full "PGSSLROOTCERT=$PGSSLROOTCERT")
fi
if [[ -n "${PGPASSFILE:-}" ]]; then
  [[ "$PGPASSFILE" == /* && -f "$PGPASSFILE" && ! -L "$PGPASSFILE" && -O "$PGPASSFILE" &&
     "$(stat -c '%a' -- "$PGPASSFILE")" == 600 ]] || die "Use a private mode-0600 PGPASSFILE"
fi
source_connection+=("PGPASSFILE=${PGPASSFILE:-/dev/null}")

[[ "${RICHCOMES_BACKUP_DIR:-}" == /* && -d "$RICHCOMES_BACKUP_DIR" &&
   ! -L "$RICHCOMES_BACKUP_DIR" && -O "$RICHCOMES_BACKUP_DIR" &&
   "$(stat -c '%a' -- "$RICHCOMES_BACKUP_DIR")" == 700 ]] ||
  die "Set RICHCOMES_BACKUP_DIR to an existing private absolute directory (mode 0700)"
dest="$(realpath -- "$RICHCOMES_BACKUP_DIR")"
repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
case "$dest" in "$repo"|"$repo"/*) die "Backup directory must be outside the repository" ;; esac
for tool in psql pg_dump pg_restore initdb pg_ctl sha256sum; do
  command -v "$tool" >/dev/null || die "Required tool missing: $tool"
done

# Compare names and exact row counts for all ordinary and partitioned garage tables.
write_counts() {
  "$@" psql -X -w -qAt -v ON_ERROR_STOP=1 <<'SQL'
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL search_path = pg_catalog;
SELECT format('SELECT json_build_array(%L, count(*)) FROM ONLY %I.%I',
              c.relname, n.nspname, c.relname)
FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'garage' AND c.relkind IN ('r', 'p')
ORDER BY c.relname COLLATE "C"
\gexec
COMMIT;
SQL
}

source "$repo/scripts/local-postgres.sh"
pg_port=5432
scratch=''
pg_work="$(mktemp -d /tmp/richcomes-restore.XXXXXXXX)"
pg_data="$pg_work/data"
cleanup() {
  if [[ -d "$pg_work" ]]; then cleanup_local_postgres || return 1; fi
  if [[ -n "$scratch" ]]; then rm -rf -- "$scratch"; fi
}
trap cleanup EXIT
scratch="$(mktemp -d "$dest/.unverified.XXXXXXXX")"
pg_data="$scratch/rehearsal"

write_counts "${source_connection[@]}" > "$scratch/table-counts.jsonl"
[[ -s "$scratch/table-counts.jsonl" ]] || die "Source garage schema has no visible base tables"
"${source_connection[@]}" pg_dump --no-password --format=custom --no-owner --no-acl \
  --lock-wait-timeout=5s --schema=garage --file="$scratch/garage.dump"
pg_restore --list -- "$scratch/garage.dump" >/dev/null

write_counts "${source_connection[@]}" > "$pg_work/source-after.jsonl"
cmp -s "$scratch/table-counts.jsonl" "$pg_work/source-after.jsonl" ||
  die "Source table names or counts changed during export"
start_local_postgres "$pg_port"
local_pg pg_restore --no-password --exit-on-error --no-owner --no-acl \
  --dbname=postgres -- "$scratch/garage.dump"
write_counts local_pg > "$pg_work/restored.jsonl"
cmp -s "$scratch/table-counts.jsonl" "$pg_work/restored.jsonl" ||
  die "Restored table names or counts differ from the source"
cleanup_local_postgres

printf '%s\n' 'SCOPE=garage schema and data' \
  'EXCLUDES=owners, ACLs, global roles and database objects outside garage' \
  'RESTORE_TEST=passed on a private socket-only PostgreSQL cluster' \
  "DATE_UTC=$(date -u +%Y-%m-%dT%H:%M:%SZ)" > "$scratch/manifest.txt"
(
  cd "$scratch"
  sha256sum garage.dump table-counts.jsonl manifest.txt > SHA256SUMS
  sha256sum --check SHA256SUMS
)
final="$dest/richcomes-app-backup-$(date -u +%Y%m%dT%H%M%SZ)-${scratch##*.}"
mv -T --no-clobber -- "$scratch" "$final"
[[ ! -e "$scratch" ]] || die "Refusing to overwrite an existing backup directory"
scratch=''
printf 'PASS: garage backup and local restore verified at %s\n' "$final"
