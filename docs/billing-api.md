# Billing API (invoice-first)

All routes are under `/api/v1/billing`. Monetary values are JSON numbers in LKR.
The API trusts catalogue IDs for parts and labour, and resolves their current
description and price on the server. `invoiceType` is `VAT`, `NORMAL`, `QT`, or
`QNT`; only `VAT` applies 18% VAT. QT/QNT remain separate invoice categories and
do not apply a value threshold.

## Invoice workflow

| Method and route | Purpose | Permission |
|---|---|---|
| `GET /catalogue/customers` | Active customers for selection | `billing:read` |
| `GET /catalogue/customers/{customerId}/vehicles` | Active vehicles for a customer | `billing:read` |
| `GET /catalogue/items?type=PART` or `LABOUR` | Inventory/service catalogue | `billing:read` |
| `POST /calculate` | Preview totals | `billing:calculate` |
| `POST /invoices` | Save an independent draft | `billing:create` |
| `PUT /invoices/{id}` | Replace an independent draft's details/items | `billing:create` |
| `GET /invoices?invoiceType=VAT&search=...` | Search and filter register | `billing:read` |
| `GET /invoices/{id}` | Read invoice and item snapshots | `billing:read` |
| `POST /invoices/{id}/issue` | Issue a complete draft | `billing:issue` |
| `POST /invoices/{id}/cancel` | Cancel an unissued draft | `billing:cancel` |

Draft request example:

```json
{
  "invoiceType": "VAT",
  "customerId": 12,
  "vehicleId": 88,
  "vehicleModel": "Toyota Corolla 1.6",
  "engineNumber": "1ZR-6498271",
  "chassisNumber": "NRE160-0043829",
  "invoiceDate": "2026-12-17",
  "discountAmount": 0,
  "items": [
    { "itemType": "LABOUR", "itemReferenceId": 4, "quantity": 2, "discountAmount": 0 },
    { "itemType": "PART", "itemReferenceId": 11, "quantity": 1, "discountAmount": 0 }
  ]
}
```

Customer, vehicle, or items can be omitted while saving a draft. Issuance
requires a customer, a vehicle, one or more items, and a positive total for an
independent billing invoice. The vehicle must belong to the selected customer.
Vehicle model, engine number, and chassis number are optional invoice snapshot
overrides; omitted values use the selected vehicle's current details, while
blank values are stored as absent. Item prices for PART and LABOUR are reloaded
from the catalogue when the draft is saved.

## Settlement and payment

| Method and route | Purpose | Permission |
|---|---|---|
| `GET /settlements?customerId=12&search=...` | Issued invoices with current paid and outstanding amounts | `payment:read` |
| `GET /settlements/records?customerId=12&from=2026-12-01&to=2026-12-31` | Settlement/payment history | `payment:read` |
| `POST /invoices/{id}/payments` | Record one settlement payment | `payment:create` |
| `GET /invoices/{id}/payments` | Invoice payment history | `payment:read` |
| `GET /invoices/{id}/payments/summary` | Paid and outstanding totals | `payment:read` |
| `GET /payments` | Search all payment records | `payment:read` |

Settlement history and Payments share payment records, while only the
settlements route returns invoices awaiting payment. Payment writes reject
cancelled/draft invoices, overpayments, invalid amounts, and duplicate nonblank
references for one invoice.

## Cash ledger and dashboard

| Method and route | Purpose | Permission |
|---|---|---|
| `GET /cash-ledger?from=2026-12-01&to=2026-12-31` | Read append-only receipt entries | `ledger:read` |
| `GET /cash-ledger/summary` | Read today's and all-time received totals for the ledger cards | `ledger:read` |
| `GET /dashboard/summary` | Draft count, outstanding balance, settled count, received today | `billing:read` |

Successful payment persistence and receipt-ledger posting share one Spring
transaction. The ledger has no edit/delete route. Reversal and adjustment
workflows are intentionally outside this first implementation because the
central cash-ledger design lists them as decisions awaiting review.

## Database and access notes

- `ddl-auto` stays `none`; this change adds no Flyway files. The billing SQL is
  applied only by the isolated PostgreSQL validation runner to its disposable
  local database. The shared schema remains pending the team's finalized SQL.
- The SQL includes a rerunnable backfill for existing payment rows. Before any
  shared-database rollout, confirm the finalized base schema and review the
  backfill against that database's existing payment data.
- Security routes require the permissions shown above. The permission matrix
  says final OWNER/CASHIER role mapping must be reviewed by Member 01; this
  change does not grant any new permissions to roles.
- Inventory deduction on invoice issue and automatic service-job creation are
  outside this billing change and remain owned by their respective modules.
