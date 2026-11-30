# Appointment and Job Card integration requirements

The Job Card API accepts an optional `appointmentId` on `POST /api/service-jobs`.
Omit it for walk-ins. A linked appointment must be approved. Job Card creation
locks the appointment row before checking its status and for existing links.
The appointment link is set at creation. Linked Job Cards are retained so a
delete cannot release the appointment for cancellation or a second Job Card.

## Schema requirements for central review

- Add nullable `garage.service_jobs.appointment_id` of type `BIGINT`.
- Reference `garage.appointments(id)` with a foreign key that prevents deleting
  a linked appointment.
- Enforce uniqueness of non-null appointment IDs. Existing and future walk-in
  records must be allowed to retain a null appointment ID.

The Java entity maps the new column. Keep this change on the feature branch
until the central migration is approved and the matching schema is available
in the isolated environment. Job Card queries depend on the new column,
including queries that return walk-in jobs.

## Appointment module dependency

Staff cancellation must take the existing appointment row lock and then check
for a linked Job Card in the same transaction. The Job Card repository provides
`existsByAppointmentId` for that check. Reject cancellation when a link exists.
Customer cancellation currently accepts only pending appointments.

Job Card completion calls the existing Appointment service in the Job Card
transaction and supplies the appointment's existing staff notes. Validate the
create/cancel race, duplicate creation, walk-ins and atomic completion after
both modules and the approved schema are available together.

## Entity-to-schema inventory

This inventory compares the feature branch with versioned PostgreSQL schema
definitions through V31. V32 and V33 on main do not change these two tables.
Confirm drift and backfill needs separately in the approved isolated environment.

| Table | Field or relationship | Versioned schema and review requirement |
| --- | --- | --- |
| service_jobs | id | SERIAL primary key in V8, Java Long. Keep the existing ID strategy or coordinate widening with job-item, job-part and billing foreign keys. |
| service_jobs | customer_id, vehicle_id | Nullable INTEGER in V8 with no declared foreign keys. Java uses Long and the referenced customer/vehicle IDs are BIGINT. Review widening, existing rows, foreign keys and delete behavior. |
| service_jobs | status | VARCHAR(50) with default PENDING in V8. Java maps a string enum. Confirm the allowed lifecycle, null handling and existing values before adding database constraints. |
| service_jobs | job_no | Missing in V8. Java expects a non-null unique value. Review backfill, uniqueness and a database sequence for new job numbers. |
| service_jobs | appointment_id | Missing in V8. Needs the nullable BIGINT foreign key and uniqueness described above. |
| service_jobs | assigned_employee_id | Missing in V8. Java currently uses Long. Needs a UUID contract matching garage.employees.id and agreement on handling legacy assignments. |
| service_jobs | job_date, expected_completion_date, actual_completion_date | Missing in V8. Java uses LocalDateTime. Agree on timestamp types and a backfill policy for job_date, including whether created_at is an appropriate source. |
| service_jobs | complaint_description, notes | Missing in V8. Java expects nullable TEXT. |
| service_jobs | total_amount, created_at | Present in V8 and unmapped by ServiceJob. Confirm billing ownership and retention before changing either column. |
| service_categories | id | SERIAL primary key in V8, Java Long. Coordinate any widening with service_items.category_id. |
| service_categories | name, description | V8 has VARCHAR(255) NOT NULL and nullable TEXT. Java uses String for both. Align API validation with the name constraint. |
| service_categories | is_active | Missing in V8. Java uses nullable Boolean. Confirm default, backfill and nullability. |
| service_categories | service_items.category_id | V8 uses ON DELETE CASCADE. Confirm whether linked categories should be protected from deletion or deactivated. |

## Decisions for integration review

- **Member 02** — Preserve the existing lock on staff cancellation and reject
  cancellation if a link exists after taking the lock. Agree on an internal
  completion API accepting the initiating account principal, preserving staff
  notes and emitting one audit event on the actual transition to DONE. Keep
  caller authorization explicit for the Job Card endpoint and its side effect.
- **Member 01 and Member 06** — Align the Job Card request, entity and history
  adapter on employee UUIDs. The feature branch's history adapter accepts Long.
  Main at 71d6a48 accepts UUID. Coordinate an approved adapter baseline and a
  legacy assignment policy before changing the contract.
- **Job numbering** — The current read-last-and-increment implementation can
  allocate the same number to concurrent requests for different appointments or
  walk-ins. Review a PostgreSQL sequence initialized above valid existing
  numbers, formatting as JOB-xxxx and enforcing uniqueness in the database.
  Sequence gaps after rollback are acceptable only if the team agrees.
- **Member 06** — Current code invokes the history adapter on COMPLETED and
  CLOSED and catches IllegalArgumentException. Agree on one history record per
  completion and whether history participates in the same transaction or is
  delivered after commit with durable retry. Verify rollback with the real
  adapter. Mock tests cannot establish transaction behavior.
- **Member 05** — Confirm whether COMPLETED means service work finished and
  CLOSED means billing finished. Agree on allowed transitions and which one
  triggers history, audit and billing before changing lifecycle behavior.

## Validation

The focused Mockito class exercises approved linking, pending rejection,
duplicate rejection, walk-ins, customer and vehicle mismatches, forwarding
existing notes, and an immediate repeated completion of an already-completed
linked Job Card. The repeat case checks that appointment and history services
are not called again. Actor propagation and audit deduplication still require
the coordinated completion contract.

Real PostgreSQL verification remains pending: concurrent Job Card numbering
and duplicate prevention, the creation/cancellation race, persistence for
walk-ins and linked jobs, and transaction rollback across Job Card, appointment,
history and audit. Run against the approved schema in isolated Docker only.

Focused run on the Cloud feature-branch checkout with Java 21:
`./mvnw -o -B -Dtest=ServiceJobServiceImplIntegrationTest test`.
Result: **14 passed, 0 failures, 0 errors, 0 skipped**. Despite the class name,
these are Mockito tests and use no database.
