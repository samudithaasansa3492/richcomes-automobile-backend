#!/usr/bin/env python3
"""Validation-only CI HTTP acceptance; no Postman runtime claimed.
Use only the fresh disposable Compose fixture started by the existing CI step.
Never merge this validation-only script/workflow into main as part of PR92.
"""
import http.client
import json
import os
import pathlib
import re
import secrets
import stat
import subprocess
import sys
import uuid

ROOT = pathlib.Path(__file__).resolve().parent.parent
STATE = pathlib.Path.home() / ".local/state/richcomes-team-dev"
COUNT = 0

def require(ok, label):
    if not ok:
        raise RuntimeError(label)

def inspect(name):
    return json.loads(subprocess.check_output(
        ["docker", "inspect", name], stderr=subprocess.DEVNULL, timeout=10
    ))[0]

def fixture_guard():
    require(os.environ.get("GITHUB_ACTIONS") == "true" and
            os.environ.get("RICHCOMES_ACCEPTANCE_CI") == "YES",
            "CI-only opt-in required")
    require(not (ROOT / ".env").exists(), "local dotenv forbidden")
    require(os.environ.get("RICHCOMES_TEAM_PORT", "18080") == "18080", "fixed port required")
    project = "richcomes-team-" + str(os.getuid())
    db = inspect(project + "-database-1")
    backend = inspect(project + "-backend-1")
    for obj, service in ((db, "database"), (backend, "backend")):
        labels = obj["Config"]["Labels"]
        require(obj["State"]["Running"] and
                labels.get("com.docker.compose.project") == project and
                labels.get("com.docker.compose.service") == service, "wrong Compose fixture")
    require(not db["NetworkSettings"]["Ports"].get("5432/tcp"), "database port exposed")
    require("/var/lib/postgresql/data" in (db["HostConfig"].get("Tmpfs") or {}),
            "database is not tmpfs")
    require(backend["NetworkSettings"]["Ports"].get("8080/tcp") ==
            [{"HostIp": "127.0.0.1", "HostPort": "18080"}], "backend not loopback")
    config = dict(s.split("=", 1) for s in backend["Config"]["Env"] if "=" in s)
    require(config.get("DB_URL") == "jdbc:postgresql://database:5432/richcomes_team?sslmode=disable"
            and config.get("SPRING_PROFILES_ACTIVE") == "team-dev"
            and config.get("CUSTOMER_ONBOARDING_ENABLED") == "false"
            and config.get("APP_RECOVERY_ENABLED") == "false"
            and all(config.get(k, "false") == "false" for k in
                    ("NOTIFICATION_WORKER_ENABLED", "SMS_ENABLED", "EMAIL_ENABLED",
                     "NOTIFICATION_CALLBACK_ENABLED")), "unsafe backend configuration")
    require(not STATE.is_symlink() and stat.S_IMODE(STATE.stat().st_mode) == 0o700,
            "invalid private fixture directory")
    creds = STATE / "test-user-logins.txt"
    require(not creds.is_symlink() and stat.S_IMODE(creds.stat().st_mode) == 0o600,
            "invalid private credentials file")
    values = dict(line.split("=", 1) for line in creds.read_text().splitlines())
    for key in ("OWNER_PASSWORD", "CASHIER_PASSWORD"):
        require(re.fullmatch(r"[0-9a-f]{48}", values.get(key, "")) is not None,
                "invalid local generated credential")
    require(values.get("OWNER_USERNAME") == "test.owner" and
            values.get("CASHIER_USERNAME") == "test.cashier", "wrong local seed identities")
    return values

def request(label, method, path, expected, token=None, body=None, check=None):
    global COUNT
    require(path.startswith("/") and not path.startswith("//"), "invalid request path")
    conn = http.client.HTTPConnection("127.0.0.1", 18080, timeout=15)
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    payload = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        payload = json.dumps(body)
    try:
        conn.request(method, path, body=payload, headers=headers)
        resp = conn.getresponse()
        status = resp.status
        data = resp.read(2_000_001)
        require(len(data) <= 2_000_000, "response too large")
        require(status == expected, f"HTTP {status}, expected {expected}")
        result = json.loads(data) if check is not None else None
        if check is not None:
            require(check(result), "response assertion failed")
        COUNT += 1
        print(f"PASS {COUNT:02d} {label} HTTP {status}", flush=True)
        return result
    except Exception as exc:
        # No response body, credentials, URL parameters or traceback in public CI logs.
        message = str(exc) if isinstance(exc, RuntimeError) else type(exc).__name__
        raise RuntimeError(f"{label}: {message}") from None
    finally:
        conn.close()

def login(label, username, password, expected=200):
    result = request(label, "POST", "/api/auth/login", expected,
                     body={"username": username, "password": password},
                     check=(lambda j: j["tokenType"] == "Bearer" and j["expiresIn"] == 900
                            and isinstance(j["accessToken"], str)
                            and j["accessToken"].count(".") == 2) if expected == 200 else None)
    return result["accessToken"] if result else None

def me(label, token, role, check=lambda j: True):
    return request(label, "GET", "/api/auth/me", 200, token,
                   check=lambda j: role in j["roles"] and type(j["accountId"]) is int
                   and j["accountId"] > 0 and uuid.UUID(j["employeeId"]) and check(j))

def run():
    c = fixture_guard()
    request("readiness", "GET", "/actuator/health/readiness", 200, check=lambda j: j["status"] == "UP")
    owner = login("owner login", "test.owner", c["OWNER_PASSWORD"])
    oi = me("owner identity", owner, "OWNER", lambda j: "permission:delegate" in j["permissions"])["accountId"]
    cashier = login("cashier login", "test.cashier", c["CASHIER_PASSWORD"])
    ci = me("cashier identity", cashier, "CASHIER", lambda j: not {"vehicle:read", "employee:read"} & set(j["permissions"]))["accountId"]
    login("invalid password", "test.owner", "not-the-local-fixture-password", 401)
    request("missing bearer", "GET", "/api/auth/me", 401)
    parts = owner.split(".")
    parts[2] = ("B" if parts[2][0] == "A" else "A") + parts[2][1:]
    request("tampered bearer", "GET", "/api/auth/me", 401, ".".join(parts))
    request("owner employees", "GET", "/api/employees", 200, owner, check=lambda j: isinstance(j, list))
    request("cashier employees denied", "GET", "/api/employees", 403, cashier)
    safe = lambda j: not {"password", "passwordHash", "accessToken"} & set(j)
    request("account page", "GET", "/api/accounts?page=0&size=20", 200, owner,
            check=lambda j: isinstance(j["content"], list) and all(safe(a) for a in j["content"]))
    request("cashier accounts denied", "GET", "/api/accounts", 403, cashier)
    request("owner self-disable denied", "PATCH", f"/api/accounts/{oi}/disable", 403, owner)
    request("owner self-role change denied", "PUT", f"/api/accounts/{oi}/roles", 403, owner, {"roleCodes":["CASHIER"]})
    perm = f"/api/accounts/{ci}/permissions"
    request("initial grants empty", "GET", perm, 200, owner, check=lambda j: j["grantedPermissions"] == [])
    request("vehicle before grant denied", "GET", "/api/v1/vehicles", 403, cashier)
    request("grant vehicle read", "PUT", perm, 200, owner, {"permissionCode":"vehicle:read","enabled":True},
            lambda j: "vehicle:read" in j["grantedPermissions"])
    me("same token sees grant", cashier, "CASHIER", lambda j: "vehicle:read" in j["permissions"])
    request("cashier self-grant denied", "PUT", perm, 403, cashier, {"permissionCode":"vehicle:update","enabled":True})
    request("employee permission delegation denied", "PUT", perm, 400, owner, {"permissionCode":"employee:read","enabled":True})
    request("revoke vehicle read", "PUT", perm, 200, owner, {"permissionCode":"vehicle:read","enabled":False},
            lambda j: "vehicle:read" not in j["grantedPermissions"])
    me("same token sees revocation", cashier, "CASHIER", lambda j: "vehicle:read" not in j["permissions"])
    request("vehicle after revoke denied", "GET", "/api/v1/vehicles", 403, cashier)
    request("cashier audit denied", "GET", "/api/v1/audit-logs", 403, cashier)
    reg = perm + "/customer-registration"
    request("grant registration", "PUT", reg, 200, owner, {"enabled":True}, lambda j: j["registrationPermitted"] is True)
    me("same token sees registration grant", cashier, "CASHIER", lambda j: "customer:register" in j["permissions"])
    request("cashier activation denied", "PATCH", "/api/customer-accounts/1/activate", 403, cashier)
    request("revoke registration", "PUT", reg, 200, owner, {"enabled":False}, lambda j: j["registrationPermitted"] is False)
    me("same token sees registration revoke", cashier, "CASHIER", lambda j: "customer:register" not in j["permissions"])
    request("staff customer profile denied", "GET", "/api/customer/me", 403, owner)
    request("unapproved invoice list denied", "GET", "/api/v1/billing/invoices", 403, owner)
    request("unknown history route denied", "GET", "/api/v1/history/future-sensitive", 403, owner)
    suffix = uuid.uuid4().hex[:12]
    employee = {"employeeCode":"DEMO-"+suffix,"nic":"DEMO-"+suffix,"firstName":"Demo",
                "lastName":"Cashier","phone":"0700000000","position":"CASHIER","paymentRate":0}
    eid = request("create synthetic employee", "POST", "/api/employees", 201, owner, employee,
                  lambda j: uuid.UUID(j["id"]) and j["active"] is True)["id"]
    ep = "/api/employees/" + eid
    request("read employee", "GET", ep, 200, owner, check=lambda j: j["id"] == eid)
    request("duplicate employee denied", "POST", "/api/employees", 409, owner, employee)
    request("update employee", "PUT", ep, 200, owner, dict(employee,lastName="Updated"), lambda j: j["lastName"] == "Updated")
    account = {"employeeId":eid,"username":"demo."+suffix,"password":secrets.token_hex(24),"roleCodes":["CASHIER"]}
    request("ADMIN assignment denied", "POST", "/api/accounts", 400, owner, dict(account,roleCodes=["ADMIN"]))
    aid = request("create disabled account", "POST", "/api/accounts", 201, owner, account,
                  lambda j: type(j["id"]) is int and j["id"] > 0 and j["enabled"] is False
                  and j["roleCodes"] == ["CASHIER"] and safe(j))["id"]
    ap = f"/api/accounts/{aid}"
    request("account metadata", "GET", ap, 200, owner, check=safe)
    login("disabled login denied", account["username"], account["password"], 401)
    request("replace role set", "PUT", ap+"/roles", 200, owner, {"roleCodes":["CASHIER"]}, lambda j: j["roleCodes"] == ["CASHIER"])
    request("enable account", "PATCH", ap+"/enable", 200, owner, check=lambda j: j["enabled"] is True)
    old = login("synthetic account login", account["username"], account["password"])
    me("synthetic cashier identity", old, "CASHIER", lambda j: j["accountId"] == aid)
    request("disable account", "PATCH", ap+"/disable", 200, owner, check=lambda j: j["enabled"] is False)
    request("old JWT denied", "GET", "/api/auth/me", 401, old)
    request("reactivate account", "PATCH", ap+"/enable", 200, owner, check=lambda j: j["enabled"] is True)
    request("old JWT still denied after reactivation", "GET", "/api/auth/me", 401, old)
    new = login("fresh login after reactivation", account["username"], account["password"])
    me("fresh JWT identity", new, "CASHIER", lambda j: j["accountId"] == aid)
    request("disable again", "PATCH", ap+"/disable", 200, owner, check=lambda j: j["enabled"] is False)
    request("deactivate synthetic employee", "PATCH", ep+"/deactivate", 200, owner, check=lambda j: j["active"] is False)
    request("inactive employee enable denied", "PATCH", ap+"/enable", 409, owner)
    me("owner preserved", owner, "OWNER", lambda j: j["accountId"] == oi)
    require(COUNT == 54, "incorrect acceptance count")
    print("PASS: 54/54 real HTTP acceptance requests on disposable Compose backend; no Postman runtime claim", flush=True)

if __name__ == "__main__":
    try:
        run()
    except Exception as exc:
        # Unexpected exceptions are type-only, never raw bodies/credentials.
        detail = str(exc) if isinstance(exc, RuntimeError) else type(exc).__name__
        print(f"FAIL: {COUNT}/54 completed; {detail}", file=sys.stderr)
        sys.exit(1)
