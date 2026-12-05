# Billing Permission Matrix

| Operation | Permission | OWNER | CASHIER | Technical ADMIN |
|---|---|---:|---:|---:|
| Calculate invoice | `billing:calculate` | Yes | Yes | No automatic access |
| View invoice | `billing:read` | Yes | Approved scope | No automatic access |
| Search invoices | `billing:read` | Yes | Approved scope | No automatic access |
| Create draft invoice | `billing:create` | Yes | Approved scope | No automatic access |
| Issue invoice | `billing:issue` | Yes | Approved scope | No automatic access |
| Cancel draft invoice | `billing:cancel` | Yes | Approved scope | No automatic access |
| Cancel issued invoice | `billing:cancel` | Yes, with audit | Pending approval | No automatic access |
| Record payment | `payment:create` | Yes | Approved scope | No automatic access |
| View payments | `payment:read` | Yes | Approved scope | No automatic access |
| View payment summary | `payment:read` | Yes | Approved scope | No automatic access |
| Reverse/refund payment | `payment:reverse` | Yes | No by default | No automatic access |
| View Cash Ledger | `ledger:read` | Yes | Approved scope | No automatic access |
| Create ledger adjustment | `ledger:adjust` | Yes | No by default | No automatic access |
| Reverse ledger entry | `ledger:reverse` | Yes | No by default | No automatic access |

All permissions must be explicitly assigned. No wildcard billing or financial
grants should be added. Final role mapping and JWT allow/deny tests require
Member 01 approval.