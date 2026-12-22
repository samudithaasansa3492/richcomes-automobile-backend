#!/usr/bin/env bash
# Creates a disposable local database. Only generated fixture identities are used.
set -euo pipefail
set +x
umask 077
cd "$(dirname "$0")/.."
[[ ! -e .env ]] || { echo "Use a clean checkout without .env"; exit 2; }
unset DOCKER_HOST DOCKER_CONTEXT
[[ "$(docker context inspect --format '{{.Endpoints.docker.Host}}')" == unix://* ]] || { echo "Local Docker required"; exit 2; }
for tool in openssl curl python3 java; do command -v "$tool" >/dev/null; done
port=18081
python3 -c "import socket; socket.socket().bind(('127.0.0.1',$port))"
if [[ "${1:-}" != "--jar" ]]; then
  ./mvnw -B -DskipTests package
fi
jar=target/garage-0.0.1-SNAPSHOT.jar
test -f "$jar"
work=$(mktemp -d)
pid=""
container=""
cleanup(){
  if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; wait "$pid" || true; fi
  if [[ -n "$container" ]]; then docker stop "$container" >/dev/null || true; fi
  rm -rf -- "$work"
}
trap cleanup EXIT
trap 'exit 130' INT TERM
export POSTGRES_PASSWORD="$(openssl rand -hex 24)"
runtime_password="$(openssl rand -hex 24)"
OWNER_PASSWORD="$(openssl rand -hex 24)"
CUSTOMER_PASSWORD="$(openssl rand -hex 24)"
CASHIER_PASSWORD="$(openssl rand -hex 24)"
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$work/private.pem" 2>/dev/null
openssl pkey -in "$work/private.pem" -pubout -out "$work/public.pem"
container=$(docker run --rm -d -e POSTGRES_PASSWORD -e POSTGRES_DB=richcomes_context -p 127.0.0.1::5432 postgres:17-alpine)
for i in {1..90}; do
  docker exec "$container" pg_isready -U postgres -h 127.0.0.1 >/dev/null && break
  sleep .4
done
dbport=$(docker port "$container" 5432/tcp)
[[ "$dbport" =~ ^127\.0\.0\.1:[0-9]+$ ]]
local_sql(){
 docker exec -i "$container" psql -X -q -v ON_ERROR_STOP=1 -U postgres -d richcomes_context
}
local_sql <scripts/team-dev-supabase-roles.sql
start_api(){
 env -i PATH="$PATH" HOME="$HOME" SERVER_ADDRESS=127.0.0.1 PORT="$port" \
   DB_URL="jdbc:postgresql://$dbport/richcomes_context?sslmode=disable" DB_USERNAME="$1" DB_PASSWORD="$2" FLYWAY_ENABLED="$3" \
   JWT_ISSUER=https://portal-local.invalid JWT_AUDIENCE=richcomes-local \
   JWT_PRIVATE_KEY_LOCATION="file:$work/private.pem" JWT_PUBLIC_KEY_LOCATION="file:$work/public.pem" \
   RICHCOMES_INDEPENDENT_BILLING_ENABLED=true CUSTOMER_ONBOARDING_ENABLED=true APP_RECOVERY_ENABLED=false \
   NOTIFICATION_WORKER_ENABLED=false EMAIL_ENABLED=false SMS_ENABLED=false NOTIFICATION_CALLBACK_ENABLED=false \
   java -Xmx512m -jar "$jar" >"$work/server.log" 2>&1 &
 pid=$!
 for i in {1..120}; do
   kill -0 "$pid" 2>/dev/null || break
   if curl -fsS --noproxy '*' "http://127.0.0.1:$port/actuator/health/readiness" 2>/dev/null | grep -q '"UP"'; then return; fi
   sleep 1
 done
 grep -m 4 -E 'Caused by:|ERROR' "$work/server.log" >&2 || true
 exit 1
}
start_api postgres "$POSTGRES_PASSWORD" true
kill "$pid"
wait "$pid" || true
pid=""
local_sql <ops/security/lock-down-public-flyway-history.sql
local_sql <ops/security/configure-v38-runtime-role.sql
local_sql <<SQL
ALTER ROLE richcomes_runtime LOGIN PASSWORD '$runtime_password';
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgcrypto;
DO \$guard\$
BEGIN
 IF EXISTS (SELECT 1 FROM garage.user_accounts) OR EXISTS (SELECT 1 FROM garage.customers)
 OR EXISTS (SELECT 1 FROM garage.service_jobs) THEN RAISE EXCEPTION 'Fresh synthetic fixture required'; END IF;
END
\$guard\$;
INSERT INTO garage.employees(employee_code,nic,first_name,last_name,phone,position,active)
VALUES ('IND-OWNER','LOCAL-OWNER','Demo','Owner','0770000000','OWNER',TRUE),
       ('IND-TECH','LOCAL-TECH','Demo','Technician','0770000002','TECHNICIAN',TRUE),
       ('IND-CASHIER','LOCAL-CASHIER','Demo','Cashier','0770000003','CASHIER',TRUE);
INSERT INTO garage.user_accounts(employee_id,username,password_hash,enabled,identity_kind)
SELECT id,'portal.owner','{bcrypt}' || crypt('$OWNER_PASSWORD',gen_salt('bf',12)),TRUE,'BUSINESS'
FROM garage.employees WHERE employee_code='IND-OWNER';
INSERT INTO garage.user_account_roles(user_account_id,role_id)
SELECT a.id,r.id FROM garage.user_accounts a CROSS JOIN garage.roles r
WHERE a.username='portal.owner' AND r.code='OWNER';
INSERT INTO garage.user_accounts(employee_id,username,password_hash,enabled,identity_kind)
SELECT id,'portal.cashier','{bcrypt}' || crypt('$CASHIER_PASSWORD',gen_salt('bf',12)),TRUE,'BUSINESS'
FROM garage.employees WHERE employee_code='IND-CASHIER';
INSERT INTO garage.user_account_roles(user_account_id,role_id)
SELECT a.id,r.id FROM garage.user_accounts a CROSS JOIN garage.roles r
WHERE a.username='portal.cashier' AND r.code='CASHIER';
INSERT INTO garage.customers(customer_type,name,address,mobile,email,city)
VALUES ('COMPANY','Synthetic Demo Garage Customer','Demo address','0770000421','demo@example.invalid','Matara');
-- Pre-verified synthetic fixture only. The real customer onboarding service
-- still requires identity attestation and customer-chosen password.
INSERT INTO garage.user_accounts(customer_id,username,password_hash,enabled,identity_kind,
    customer_verified_at,customer_verified_by,customer_verification_ref,customer_verified_email,customer_password_set_at)
SELECT c.id,'portal.customer','{bcrypt}' || crypt('$CUSTOMER_PASSWORD',gen_salt('bf',12)),TRUE,'CUSTOMER',
    now(),a.id,'SYNTHETIC_LOCAL_01',c.email,now()
FROM garage.customers c CROSS JOIN garage.user_accounts a
WHERE c.mobile='0770000421' AND a.username='portal.owner';
INSERT INTO garage.user_account_roles(user_account_id,role_id)
SELECT a.id,r.id FROM garage.user_accounts a CROSS JOIN garage.roles r
WHERE a.username='portal.customer' AND r.code='CUSTOMER';
INSERT INTO garage.vehicles(vehicle_number,customer_id,vehicle_type,brand,model,current_mileage)
SELECT 'DMO-0421',id,'CAR','Demo','Vehicle',50000 FROM garage.customers WHERE mobile='0770000421';
INSERT INTO garage.service_categories(name,description,is_active)
VALUES ('Demo Maintenance','Synthetic service catalogue',TRUE);
INSERT INTO garage.service_items(name,category_id,description,standard_labour_hours,default_labour_rate,is_active)
SELECT 'Engine oil service',id,'Synthetic hourly service',2,1500,TRUE FROM garage.service_categories WHERE name='Demo Maintenance';
INSERT INTO garage.stock_categories(name,description)
VALUES ('Demo Consumables','Synthetic starting stock fixture');
INSERT INTO garage.suppliers(supplier_name) VALUES ('Synthetic Demo Supplier');
INSERT INTO garage.stock_items(item_code,item_name,category_id,unit,current_quantity,reorder_level,unit_cost,selling_price)
SELECT 'DEMO-OIL','Engine Oil',id,'L',20,5,1000,1500 FROM garage.stock_categories WHERE name='Demo Consumables'
UNION ALL SELECT 'DEMO-FILTER','Oil Filter',id,'PCS',10,2,750,1250 FROM garage.stock_categories WHERE name='Demo Consumables';
INSERT INTO garage.store_stock_balances(store_location_id,stock_item_id,quantity)
SELECT s.id,i.id,i.current_quantity FROM garage.store_locations s CROSS JOIN garage.stock_items i
WHERE s.store_code='MAIN' AND i.item_code IN ('DEMO-OIL','DEMO-FILTER');
COMMIT;
SQL
start_api richcomes_runtime "$runtime_password" false
printf '%s\n' "$OWNER_PASSWORD" "$CUSTOMER_PASSWORD" "$CASHIER_PASSWORD" | python3 scripts/verify-portal-flow.py
if [[ "${PORTAL_SMOKE_ONLY:-}" == 1 ]]; then exit 0; fi
printf 'Local API http://127.0.0.1:%s\n' "$port"
printf 'portal.owner / %s\nportal.customer / %s\nportal.cashier / %s\n' "$OWNER_PASSWORD" "$CUSTOMER_PASSWORD" "$CASHIER_PASSWORD"
echo "Ctrl+C stops the server and removes the disposable database."
wait "$pid"
