#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
case ${1:-apply} in
  apply) check=false ;;
  check) check=true ;;
  *) echo "Usage: bash scripts/team-inventory/setup.sh [check]" >&2; exit 2 ;;
esac
export PATH="/c/Program Files/PostgreSQL/17/bin:$PATH"
command -v psql >/dev/null || { echo 'Add PostgreSQL bin to PATH.'; exit 1; }
for key in ${!PG@}; do unset "$key"; done
export PGCONNECT_TIMEOUT=6
read -rp 'Existing LOCAL development database [richcomes_dev]: ' db
read -rp 'Local port [5432]: ' port
read -rp 'Local schema owner (check mode accepts the app user) [postgres]: ' owner
db=${db:-richcomes_dev}
port=${port:-5432}
owner=${owner:-postgres}
[[ $db =~ ^[a-zA-Z_][a-zA-Z0-9_-]{0,62}$ && $owner =~ ^[a-zA-Z_][a-zA-Z0-9_-]{0,62}$ && $port =~ ^[1-9][0-9]{0,4}$ && $port -le 65535 ]] || { echo 'Invalid name or port.'; exit 1; }
case ${db,,} in postgres|template*|*prod*|*live*) echo 'Use a development database.'; exit 1;; esac
echo "Local target 127.0.0.1:$port/$db as $owner"
if [[ $check == false ]]; then
  read -rp "Type the database name to set up Inventory in this local dev DB: " confirm
  [[ $confirm == "$db" ]] || { echo 'Cancelled.'; exit 1; }
fi
psql -X -W -h 127.0.0.1 -p "$port" -d "$db" -U "$owner" -v ON_ERROR_STOP=1 -v check_only="$check" -v expected_db="$db" -f setup.sql
echo 'Inventory checks passed.'
