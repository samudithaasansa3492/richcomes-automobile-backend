# Shared by the backup and integration test runners. Use a freshly created workspace.
start_local_postgres() {
  local port=$1 password_file=${2:-} host_auth=reject listen_address=''
  local -a password_option=()
  pg_data="${pg_data:-$pg_work/data}"
  if [[ -n "$password_file" ]]; then
    host_auth=scram-sha-256
    listen_address=127.0.0.1
    password_option=("--pwfile=$password_file")
  fi

  mkdir -m 700 "$pg_work/socket"
  env -i PATH="$PATH" initdb --pgdata="$pg_data" --username=postgres \
    --auth-local=trust --auth-host="$host_auth" --locale=C --encoding=UTF8 \
    "${password_option[@]}" > "$pg_work/initdb.log"
  {
    printf "listen_addresses = '%s'\n" "$listen_address"
    printf "unix_socket_directories = '%s'\n" "$pg_work/socket"
    printf "port = %s\n" "$port"
  } >> "$pg_data/postgresql.conf"
  env -i PATH="$PATH" pg_ctl -D "$pg_data" -l "$pg_work/postgres.log" -w start
  local_pg psql -X -q -v ON_ERROR_STOP=1 -d postgres -c \
    'CREATE ROLE anon NOLOGIN; CREATE ROLE authenticated NOLOGIN;'
}

local_pg() {
  env -i PATH="$PATH" PGHOST="$pg_work/socket" PGPORT="$pg_port" PGUSER=postgres "$@"
}

cleanup_local_postgres() {
  if [[ -f "$pg_data/postmaster.pid" ]] &&
     ! env -i PATH="$PATH" pg_ctl -D "$pg_data" -m fast -w stop; then
    printf 'STOP: PostgreSQL shutdown failed. Private data directory retained at %s\n' "$pg_data" >&2
    return 1
  fi
  rm -rf -- "$pg_data" "$pg_work"
}
