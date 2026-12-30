# Billing Cash Ledger Design

## Scope

This documents the billing ledger behavior and required PostgreSQL schema. It
does not change any shared database. The current SQL is applied only to the
throwaway local database created by the isolated integration-test runner.

## Ledger rules

1. Every successful payment creates one ledger entry.
2. Each ledger entry references one payment and one invoice.
3. Ledger entries are append-only.
4. Refunds and reversals create compensating entries; they do not delete the original.
5. Payment retries must not create duplicate ledger entries.
6. Monetary values use `BigDecimal`.
7. Payment persistence and ledger posting must eventually be one transaction.

## Proposed fields

- `id`
- `payment_id`
- `invoice_id`
- `entry_type`
- `amount`
- `payment_method`
- `reference_no`
- `reversal_of_entry_id`
- `created_at`
- `created_by`
- `notes`

## Proposed permissions

| Permission | Purpose |
|---|---|
| `ledger:read` | View ledger entries |
| `ledger:create` | Post approved payment entries |
| `ledger:reverse` | Create refund/reversal entries |
| `ledger:adjust` | Create approved manual adjustments |

Member 01 must review the final role mapping. Technical ADMIN must not receive
financial permissions automatically.

## Required database schema

- `cash_ledger_entries` table in the team's finalized PostgreSQL schema
- Unique payment-to-ledger relationship
- Payment retry/idempotency constraint
- Reversal and audit fields
- Invoice, payment, and timestamp indexes

Flyway has been removed from the backend workflow. Keep this list as the
billing module's schema requirement and include the confirmed definitions in
the consolidated SQL shared after module review. The current SQL file is used
only by the isolated disposable PostgreSQL validation runner.

## Integration dependencies

- Member 01: permissions and JWT tests
- Member 03: Job Card completion and invoice eligibility
- Member 04: stock deduction and job-finalization transaction
- Member 06: payment history and financial reporting

## Open decisions

- Refund and reversal workflow
- Manual adjustment authorization
- Cash drawer ownership
- Posting-date reporting rules
- VAT, discount, and rounding policy
- Credit settlement ledger treatment
