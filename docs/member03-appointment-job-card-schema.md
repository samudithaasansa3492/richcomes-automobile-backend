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
