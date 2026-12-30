# Billing payment reference and retry contract — proposal

Status: **For Member01 and module-owner review. No endpoint, schema, or migration approval is implied.**

Branch: `feature/invoice-payment-completion`  
Reviewed code baseline: `8840873d242539e84ef3eb2382cf191a6f7c8940`

## Current behavior and gap

- `POST /api/v1/billing/invoices/{invoiceId}/payments` returns HTTP 200 with a payment response.
- `PaymentService.recordPayment` locks the invoice and checks optional `referenceNo` for an exact match on that invoice. It rejects overpayment, but case and whitespace variants are distinct. Blank references bypass the duplicate check.
- V30 has `reference_no VARCHAR(100)` but no normalized reference, idempotency key, or uniqueness constraint. One invoice lock cannot prevent the same external transaction reference being recorded against two invoices.
- Each payment belongs to one invoice. Refunds and reversals are outside the approved flow.

## Proposed request contract

1. Require a client-generated `Idempotency-Key` for **every** payment request, including cash. Keep it separate from a bank or card transaction reference.
2. Require a globally unique key and bind it to the authenticated account plus a fingerprint of invoice ID, amount in two-decimal form, payment method, normalized external reference, and notes. Reuse by another account or with different data returns `409 Conflict`.
3. Normalize a nonblank external reference by trimming surrounding whitespace and uppercasing with `Locale.ROOT`. Preserve internal characters until provider-specific rules are agreed. Reject references longer than 100 characters after normalization; treat blank as absent.
4. Confirm whether `CARD` and `BANK_TRANSFER` require an external reference. `CASH` may have none but still requires the idempotency key.
5. Proposed external-reference uniqueness is `(payment_method, normalized_reference)` across invoices. Member01 and the payment owner must confirm whether provider identity or allocation across invoices changes this scope.

## Proposed retry behavior

| Situation | Result |
|---|---|
| New key and valid payment | Insert once and return its payment ID. |
| Same key, same account and canonical request | Return the original payment without a second balance, audit, or ledger effect. |
| Same key with different request or account | `409 Conflict`; no financial write. |
| Different key reusing an external reference | `409 Conflict`; no financial write. |
| Concurrent identical retries | One insert commits; the other receives the committed result. |
| Mandatory audit or transaction failure | Roll back payment, invoice status, idempotency claim, and audit together. |

Look up the idempotency key before rejecting an already-PAID invoice so a retry of the final payment can return its original result. A **new** payment still requires an ISSUED invoice and available balance. Database uniqueness must be authoritative; a pre-insert check cannot close cross-invoice races. Handle a uniqueness conflict in a fresh transaction or with a conflict-safe insert because PostgreSQL aborts the current transaction after a constraint violation.

## Proposed schema for central review — no version allocated

- Persist a normalized external reference and idempotency key, or use a dedicated idempotency record, with authenticated account ID and request fingerprint.
- Proposed unique key: `(idempotency_key)` globally; persist the account ID to authorize replays.
- Proposed partial unique key for present references: `(payment_method, normalized_reference)`. Provider identity or a multi-invoice allocation policy may require a different key.
- Preserve V30 and its positive-payment constraint. Check historical references for normalization collisions before applying any future constraint.
- Coordinate actor, payment, invoice, amount, method, reference, and event time with Member06's transactional audit and Cash Ledger contract. Avoid sensitive reference values in logs.

## Acceptance tests in disposable PostgreSQL

- Trim/case variants, blank and overlength references.
- Same-key retry after full payment returns the same payment ID and one financial/audit effect.
- Same-key changed amount, invoice, method, reference, notes, or actor is rejected.
- Different keys reusing a reference on the same and different invoices.
- Concurrent identical retries and concurrent cross-invoice reference reuse.
- Overpayment, mandatory audit failure, rollback, and later retry.
- Signed-JWT OWNER allow and unauthorized CASHIER, technical ADMIN, CUSTOMER, and anonymous deny tests with Member01.

## Decisions requested

1. Idempotency-key scope, format, retention, and replay response status (the current controller uses HTTP 200).
2. Whether CARD and BANK_TRANSFER references are mandatory, and whether provider identity belongs in the uniqueness key.
3. Whether one external transaction may fund multiple invoices; the current model supports one invoice per payment.
4. Final normalization character rules and historical reference cleanup.
5. Exact authenticated-actor and mandatory audit/Cash Ledger persistence contract with Members01 and 06.

Until these decisions and any required migration are approved, do not claim payment-reference idempotency or activate the payment endpoint for production use.
