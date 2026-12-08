# Job Card billing snapshots — unversioned schema proposal

Status: For central review. No Flyway version, shared database change, or release approval is implied.

Billing reference: `0db8af861d627a2c947d9c3f99d8a31f97901bd7` (Draft PR #86). Latest central reconciliation reference: `497214b9bb3ace72b254704a129657456d0fab77` (Draft PR #107). Member03 published reference: `775f203460672e615444edb9c28b69fdd1f0ab0e`; a corrected lifecycle candidate is pending. Member04 published part snapshot reference: `2ba91d8e7e7c413a280416fb6be1bb3f9931c80e`.
## Accepted adapter contract for independent testing

- Read the persisted Job Card labour and part snapshots for the original completed job. Never use current catalogue names or prices as invoice values.
- Require a nonblank immutable description of at most 255 characters, a positive quantity, a nonnegative accepted unit price, and a persisted nonnegative line total. Chargeable-part zero-price classification requires separate approval.
- Validate each persisted total against `quantity.multiply(acceptedUnitPrice).setScale(2, RoundingMode.HALF_UP)`. Reject missing snapshots, excess precision, overflow, invalid associations, and mismatches; do not repair them during invoice creation.
- Copy accepted line values into invoice items. Invoice subtotal is the sum of validated, rounded persisted line totals. Do not create zero-value payments. Zero-total issuance remains blocked.
- Preserve one active invoice per Job Card and the Job Card → Invoice lock order during the eventual combined lifecycle integration.

## Current source and schema gaps

| Area | Current V13/V14 state | Proposed requirement |
|---|---|---|
| Labour description | `service_job_items` has no description snapshot; the adapter fetches the current `service_items` name. | Add `service_description_snapshot VARCHAR(255)` and populate it from the accepted service description when the Job Card line is finalized. |
| Part description | `service_job_parts` has no description snapshot; the adapter fetches the current stock item name. | Add `part_description_snapshot VARCHAR(255)` and populate it from the accepted part description when the part is issued. |
| Quantities | V13 stores `labour_hours` and part `quantity` as `DOUBLE PRECISION`; Java DTOs use `Double`. | Decide an exact decimal precision and scale for each quantity and use `BigDecimal` end to end. The earlier `NUMERIC(14,3)` part quantity suggestion is not approved. |
| Accepted unit prices and totals | V13 stores rates/prices and totals as `NUMERIC(19,2)`. | Confirm maximum accepted quantity and price so multiplication cannot overflow the persisted total. Preserve the accepted values after completion. |
| Part price authority | Member04 has published server-authoritative pricing from the locked StockItem at `2ba91d8`; that implementation is not yet reconciled into this Billing branch. | Billing must consume its persisted accepted price, description, quantity and total without reading current catalogue values. |
| Invoice line total | V14 stores `sales_invoice_items.total_amount` as unconstrained `NUMERIC`. | Persist the validated rounded snapshot total without recomputing under a different rule; consider explicit scale and bounds in the coordinated migration. |

Member04's published entity maps `partDescriptionSnapshot` with `length = 150`, while the central proposal specifies `VARCHAR(255)`. Confirm one length and the disposable schema definition before integrating the mapping. Part quantity remains `Double` until the proposed `BigDecimal` and `NUMERIC(14,3)` conversion is approved.

Do not add mapped entity fields until the corresponding centrally reviewed schema is available: schema validation would otherwise fail on existing databases. Historical migration files remain unchanged.

The latest central reconciliation reference contains Billing and Job Card integration changes, but still has no mapped service or part description snapshot fields. Reconcile those changes before final adapter acceptance; do not overwrite either branch's work.

## Acceptance evidence to collect

1. Real adapter reads persisted FIXED, HOURLY, FREE labour and ordinary chargeable part lines; a later catalogue rename or price change leaves invoice values unchanged.
2. Fractional quantities at HALF_UP boundaries produce the exact persisted two-decimal line totals and subtotal.
3. Missing description, rate, quantity or total; mismatched line total; invalid job or item association; excess precision; and overflow all reject invoice creation without partial invoice rows.
4. The production adapter creates and retrieves invoice items in disposable PostgreSQL with the accepted snapshot values. Repeat and concurrent draft requests still yield one active invoice.
5. Final combined acceptance waits for Member03's corrected integration SHA, Member04's authoritative persisted part snapshots, and centrally approved schema rehearsal.

## Decisions requested

- Approve the description column names, `VARCHAR(255)` type, population point, and handling of existing rows without snapshots. Billing must reject missing historical snapshots rather than invent them.
- Approve exact decimal precision and scale for labour and part quantities, plus maximum rate/price and total bounds.
- Confirm FREE labour line representation and whether a zero-value line can coexist with a positive-total invoice. Zero-total invoice issuance and closure remain blocked.
- Confirm the Member03/04 integration candidate SHAs and the transactional contract for reading completed Job Card lines.
