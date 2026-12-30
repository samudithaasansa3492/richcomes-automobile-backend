# Local JWT test accounts

Prepare a disposable native PostgreSQL database named `richcomes_team` with a compatible `garage` schema, seeded OWNER and CASHIER roles, and an empty `garage.user_accounts` table. Use a PostgreSQL Unix socket in a private directory you own (mode `0700`), outside the repository. The `postgres` role must be able to authenticate over that socket. Use synthetic data only.

Run the backend in IntelliJ using `GarageApplication` and configure its runtime environment from [`.env.example`](../.env.example). Point the JDBC URL at the disposable local database, use a throwaway matching RSA key pair outside Git, set `PORT=18080`, and keep the API on loopback. Set `SERVER_ADDRESS=127.0.0.1` for this local run. Supply values in the IDE environment instead of creating a `.env` file in the checkout used by the seeder.

In a POSIX shell from the repository root, with `psql`, OpenSSL, curl, and Python 3 available:

```sh
export RICHCOMES_LOCAL_PG_TESTS=YES
export RICHCOMES_LOCAL_PG_SOCKET=/absolute/path/to/private/postgres-socket
bash scripts/seed-team-dev-accounts.sh create
```

Set `RICHCOMES_LOCAL_PG_PORT` if the socket uses a port other than `5432`, or `RICHCOMES_TEAM_PORT` if the backend uses a port other than `18080`. The seeder creates two accounts with random passwords and verifies both against the local API. OWNER must receive HTTP 200 from `GET /api/employees`, and CASHIER must receive 403. Run the script with `verify` to repeat the HTTP checks. It stores the passwords in `test-user-logins.txt` in the private socket directory (mode `0600`).

For a manual check in a private HTTP Client scratch file or Postman:

```http
POST http://127.0.0.1:18080/api/auth/login
Content-Type: application/json

{"username":"test.owner","password":"<local-password>"}

###
GET http://127.0.0.1:18080/api/employees
Authorization: Bearer <local-token>
```

For repeatable automated checks without a running backend, see [test database safety](test-database-safety.md). Keep credentials, tokens, and private PEM files on the local workstation.
