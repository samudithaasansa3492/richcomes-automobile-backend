# Customer login and delegated registration

A customer uses the same `POST /api/auth/login` endpoint as staff. The CUSTOMER role is tied to one active customer record. Current account state and permissions come from the database on each authenticated request. `GET /api/auth/me` includes nullable `customerId` and `employeeId` fields.

| Method and route | Required effective authority | Purpose |
| --- | --- | --- |
| `POST /api/v1/customers` | `customer:register` | Create a customer business record as staff |
| `POST /api/customer-accounts` | `customer:register` | Enroll an existing active customer with a disabled account |
| `POST /api/customer-accounts/{id}/verify-and-invite` | OWNER and `customer:register` | Attest independently verified identity and send a one-use setup link |
| `PATCH /api/customer-accounts/{id}/activate` | OWNER and `customer:register` | Enable the account after proof and customer-controlled password setup |
| `PUT /api/accounts/{id}/permissions/customer-registration` | `customer:delegate_register` | Grant or revoke registration for an individual CASHIER |
| `GET /api/customer/me` | `customer:self` | Read the authenticated customer's own limited profile |
| `GET /api/v1/customers/**` | `customer:read` | Search and read staff customer records |
| `PUT` or `PATCH /api/v1/customers/**` | `customer:manage` | Update staff customer records or status |

1. OWNER may grant `customer:register` to an eligible CASHIER with `{"enabled":true}`. Revocation denies subsequent requests even if a previously issued JWT remains unexpired.
2. Authorized staff enroll the active customer with `{"customerId":7,"username":"customer.one"}`. Enrollment never accepts a staff-supplied password.
3. OWNER follows the [verified onboarding workflow](verified-customer-onboarding.md). The customer chooses the initial password through a one-time invitation, then OWNER separately activates the account.
4. The customer can sign in and access the permitted self-service routes. Suspension blocks login and subsequent authorized requests.

Staff enrollment, activation and delegation produce security audit events. Keep passwords, tokens and customer identity evidence out of request logs. Use current [test database safety](test-database-safety.md) guidance to verify owner-only activation, per-cashier grants and revocation, and customer record isolation.
