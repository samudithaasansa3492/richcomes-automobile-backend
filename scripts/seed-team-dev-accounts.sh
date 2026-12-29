#!/usr/bin/env bash
# Creates synthetic OWNER and CASHIER accounts in a disposable local PostgreSQL database.
# Prepare richcomes_team with the garage schema and seeded application roles.
# Enable local socket authentication for postgres and start the backend on loopback.
set -euo pipefail
set +x
umask 077
die() { echo "STOP: $*" >&2; exit 2; }
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"
cd "$ROOT"
action="${1:-create}"
[[ $# -le 1 && ( "$action" == create || "$action" == verify ) ]] ||
  die "Usage: bash scripts/seed-team-dev-accounts.sh [create|verify]"
[[ ! -e .env ]] || die "Refusing a checkout containing .env"
[[ "${RICHCOMES_LOCAL_PG_TESTS:-}" == YES ]] ||
  die "Set RICHCOMES_LOCAL_PG_TESTS=YES only for a disposable local backend"
for cmd in curl python3; do
  command -v "$cmd" >/dev/null || die "$cmd required"
done
socket_dir="${RICHCOMES_LOCAL_PG_SOCKET:-}"
[[ "$socket_dir" == /* && "$socket_dir" != *,* && -d "$socket_dir" &&
   ! -L "$socket_dir" && -O "$socket_dir" && "$(stat -c '%a' -- "$socket_dir")" == 700 ]] ||
  die "Set RICHCOMES_LOCAL_PG_SOCKET to the disposable cluster's private socket directory (mode 0700)"
socket_dir="$(realpath -- "$socket_dir")"
case "$socket_dir" in "$ROOT"|"$ROOT"/*) die "Keep the socket and credentials outside the repository" ;; esac
pg_port="${RICHCOMES_LOCAL_PG_PORT:-5432}"
port="${RICHCOMES_TEAM_PORT:-18080}"
[[ "$pg_port" =~ ^[1-9][0-9]{0,4}$ && "$port" =~ ^[1-9][0-9]{0,4}$ ]] &&
  (( pg_port <= 65535 && port <= 65535 )) || die "Invalid local port"
CREDS="$socket_dir/test-user-logins.txt"
case "$action" in
  create)
    for cmd in psql openssl; do
      command -v "$cmd" >/dev/null || die "$cmd required"
    done
    [[ -S "$socket_dir/.s.PGSQL.$pg_port" ]] || die "Disposable local PostgreSQL socket is missing"
    [[ ! -e "$CREDS" && ! -L "$CREDS" ]] ||
      die "Already seeded. Run: bash scripts/seed-team-dev-accounts.sh verify"
    owner_password="$(openssl rand -hex 24)"
    cashier_password="$(openssl rand -hex 24)"
    [[ "$owner_password" =~ ^[0-9a-f]{48}$ &&
       "$cashier_password" =~ ^[0-9a-f]{48}$ ]] || die "Random generation failed"
    # Use only the specified native socket and pass passwords through SQL stdin.
    env -i PATH="$PATH" PGPASSFILE=/dev/null psql -X -w -q -v ON_ERROR_STOP=1 \
      -h "$socket_dir" -p "$pg_port" -U postgres -d richcomes_team >/dev/null <<SQL
BEGIN;
SET LOCAL lock_timeout = '5s';
LOCK TABLE garage.user_accounts, garage.employees IN SHARE ROW EXCLUSIVE MODE;
DO \$guard\$
BEGIN
  IF EXISTS (SELECT 1 FROM garage.user_accounts)
     OR EXISTS (SELECT 1 FROM garage.employees WHERE employee_code
                   IN ('TEST-OWNER-LOCAL','TEST-CASHIER-LOCAL')) THEN
     RAISE EXCEPTION 'Refusing to overwrite existing local accounts';
  END IF;
  IF (SELECT count(*) FROM garage.roles WHERE code IN ('OWNER','CASHIER')) <> 2 THEN
     RAISE EXCEPTION 'Required existing role seeds absent';
  END IF;
END
\$guard\$;
CREATE EXTENSION IF NOT EXISTS pgcrypto;
INSERT INTO garage.employees(employee_code,nic,first_name,last_name,phone,position,active)
VALUES ('TEST-OWNER-LOCAL','LOCAL-OWNER','Test','Owner','0770000000','OWNER',TRUE),
       ('TEST-CASHIER-LOCAL','LOCAL-CASHIER','Test','Cashier','0770000001','CASHIER',TRUE);
INSERT INTO garage.user_accounts(employee_id,username,password_hash,enabled,identity_kind)
SELECT e.id,
       CASE e.employee_code WHEN 'TEST-OWNER-LOCAL' THEN 'test.owner' ELSE 'test.cashier' END,
       CASE e.employee_code WHEN 'TEST-OWNER-LOCAL'
            THEN '{bcrypt}' || crypt('$owner_password', gen_salt('bf',12))
            ELSE '{bcrypt}' || crypt('$cashier_password',gen_salt('bf',12)) END,
       TRUE,'BUSINESS'
FROM garage.employees e
WHERE e.employee_code IN ('TEST-OWNER-LOCAL','TEST-CASHIER-LOCAL');
INSERT INTO garage.user_account_roles(user_account_id,role_id)
SELECT a.id,r.id FROM garage.user_accounts a
JOIN garage.roles r ON r.code=CASE a.username
  WHEN 'test.owner' THEN 'OWNER' ELSE 'CASHIER' END
WHERE a.username IN ('test.owner','test.cashier');
DO \$verify_seed\$
BEGIN
 IF (SELECT count(*) FROM garage.user_accounts
     WHERE enabled AND username IN ('test.owner','test.cashier')) <> 2
    OR (SELECT count(*) FROM garage.user_account_roles ar
        JOIN garage.user_accounts a ON a.id=ar.user_account_id
        WHERE a.username IN ('test.owner','test.cashier')) <> 2
 THEN RAISE EXCEPTION 'Local user/role verification failed'; END IF;
END
\$verify_seed\$;
COMMIT;
SQL
    (
      set -o noclobber
      printf 'OWNER_USERNAME=test.owner\nOWNER_PASSWORD=%s\n' "$owner_password"
      printf 'CASHIER_USERNAME=test.cashier\nCASHIER_PASSWORD=%s\n' "$cashier_password"
    ) > "$CREDS"
    unset owner_password cashier_password
    ;;
esac

[[ -f "$CREDS" && ! -L "$CREDS" && -O "$CREDS" && "$(stat -c '%a' -- "$CREDS")" == 600 ]] ||
  die "Missing private credentials. Run with create first."
owner_password=""
cashier_password=""
while IFS='=' read -r key value; do
  case "$key" in
    OWNER_PASSWORD) owner_password="$value" ;;
    CASHIER_PASSWORD) cashier_password="$value" ;;
  esac
done < "$CREDS"
[[ "$owner_password" =~ ^[0-9a-f]{48}$ &&
   "$cashier_password" =~ ^[0-9a-f]{48}$ ]] || die "Invalid private credential file"

tmp="$(mktemp -d "${TMPDIR:-/tmp}/richcomes-local-login.XXXXXXXX")"
trap 'rm -rf -- "$tmp"' EXIT
login() {
  local username="$1" password="$2" dest="$3" http
  http="$(printf '{"username":"%s","password":"%s"}' "$username" "$password" |
    curl -q --noproxy '*' --silent --show-error --max-time 15 -o "$dest" -w '%{http_code}' \
    -H 'Content-Type: application/json' --data-binary @- \
    "http://127.0.0.1:$port/api/auth/login")" ||
    die "Local backend login endpoint unreachable"
  [[ "$http" == 200 ]] || die "$username login returned HTTP $http"
  python3 - "$dest" <<'PY'
import json,sys
data=json.load(open(sys.argv[1],encoding="utf-8"))
assert data.get("tokenType") == "Bearer" and len(data.get("accessToken","")) > 50
PY
}
login test.owner "$owner_password" "$tmp/owner.json"
login test.cashier "$cashier_password" "$tmp/cashier.json"
check_employees() {
  local file="$1" expected="$2" token response
  token="$(python3 - "$file" <<'PY'
import json,sys
print(json.load(open(sys.argv[1],encoding="utf-8"))["accessToken"])
PY
)"
  # Pass the authorization header through stdin instead of curl argv.
  response="$(printf 'header = "Authorization: Bearer %s"\n' "$token" |
    curl -q --noproxy '*' --config - --silent --show-error --max-time 12 -o /dev/null -w '%{http_code}' \
      "http://127.0.0.1:$port/api/employees")"
  [[ "$response" == "$expected" ]] || die "JWT authorization: expected $expected, got $response"
}
check_employees "$tmp/owner.json" 200
check_employees "$tmp/cashier.json" 403
unset owner_password cashier_password
echo "PASS: two locally generated BCrypt users, JWT login, OWNER allowed and CASHIER denied"
echo "Private passwords file: $CREDS"
echo "On this machine ONLY: cat '$CREDS'"
echo "NEVER copy these passwords or tokens to Git or a group chat."
