# Login and JWT authentication

## Startup configuration

The API requires an approved PostgreSQL database with a compatible `garage` schema and explicit JWT configuration. Supply a matching key pair using the file settings or both protected PEM values.

| Environment variable | Value |
| --- | --- |
| JWT_ISSUER | Stable issuer identifier, typically an application URL |
| JWT_AUDIENCE | Stable API identifier |
| JWT_PUBLIC_KEY_LOCATION | Spring resource URL for an external X.509 public PEM, e.g. file:/secure/richcomes-public.pem |
| JWT_PRIVATE_KEY_LOCATION | Spring resource URL for an external PKCS#8 private PEM |
| JWT_PUBLIC_KEY_PEM_BASE64 | Protected base64-encoded X.509 public PEM when using environment-backed keys |
| JWT_PRIVATE_KEY_PEM_BASE64 | Protected base64-encoded PKCS#8 private PEM when using environment-backed keys |

Use a matching RSA pair of at least 2048 bits. Keep the private key outside the
repository, restrict file permissions, and supply it through deployment secrets.
Never commit PEM files or paste private keys into logs/chat. Missing configuration
or unusable keys prevents normal startup. Compile and the selected tests below do
not require these variables or keys. No production key files are generated here.

## API contract

POST /api/auth/login accepts username and password. Successful login returns:

```json
{"accessToken":"<signed-token>","tokenType":"Bearer","expiresIn":900}
```

Username is normalized using the existing account rule; password is never trimmed.
Invalid credentials, disabled accounts and inactive employees return the same 401
message. Unknown users perform a dummy password comparison. Invalid JSON/DTO input
returns a generic 400 without echoing rejected values. Login responses use no-store.
This is not a complete anti-enumeration or brute-force defense; deployment rate
limiting must be added before public exposure.

GET /api/auth/me requires Authorization: Bearer <token> and returns account ID,
employee ID, username, current roles and permissions. No password hash or token is
included in that identity response. Token responses and login DTOs redact secrets
from toString output; do not enable HTTP request/response body logging for auth.

## Token validation and current authorization

- RS256 only. The JWT contains `sub` (account ID), `iss`, `aud`, `iat`, `nbf`, `exp`, `jti` and `cv` (credential version).
- Lifetime is exactly 15 minutes; validation uses zero clock skew. Keep server clocks
  synchronized. Missing required claims, invalid/overflowing subjects, wrong
  issuer/audience/signature, future or expired tokens are rejected.
- Spring Security's resource-server filter performs bearer extraction/validation.
  Tokens in query parameters are not accepted. Basic/form login and server sessions
  are disabled. CSRF is disabled only because this API accepts authentication via
  explicit Bearer headers, not cookies. Revisit CSRF if cookie auth is introduced.
- On each authenticated request, the account, employee, roles and permissions are
  loaded from the DB. Disabled/deleted accounts and inactive employees are rejected.
  Token claims cannot grant roles/permissions. DB outages must not grant access.
- No permission cache is added. This trades database work for current access checks;
  measure connection-pool usage before rollout. A concurrent change after the request
  has passed authentication cannot retroactively cancel that in-flight request.

## Route policy

| Method | Route | Required access |
| --- | --- | --- |
| POST | /api/auth/login | Public |
| GET | /api/auth/me | Valid authenticated account |
| GET | /api/employees and /api/employees/{id} | employee:read |
| POST | /api/employees | employee:create |
| PUT | /api/employees/{id} | employee:update |
| PATCH | /api/employees/{id}/deactivate | employee:deactivate |
| GET | /actuator/health/liveness and /actuator/health/readiness | Public, minimal health status |

Other approved routes are enforced by [SecurityConfig](../src/main/java/com/richcomes/garage/auth/config/SecurityConfig.java). Unmatched methods and routes are denied. OWNER access depends on explicit permissions. Review object-level authorization in the relevant service before exposing a workflow.

## Logout and revocation limitations

Client logout discards its token. The API has no logout endpoint or refresh token and a copied token can remain valid until expiry. Account and employee eligibility is rechecked on each request. Password reset increments the credential version and invalidates earlier tokens. Use an approved signing-key rotation plan for changing deployed keys.

## Isolated validation

```bash
./mvnw clean compile
./mvnw -Dtest=IdentityModelTest,IdentityPersistenceTest,UserAccountServiceTest,JwtTokenTest,AuthenticationServiceTest,SecurityFlowTest test
```

These checks exercise JWT handling, authorization, and identity persistence using mock repositories or private H2 fixtures. For the Spring application context and PostgreSQL integration, see [test database safety](test-database-safety.md).
