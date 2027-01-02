# Vehicle API and work integration

Vehicle routes and enabled appointment routes require a bearer JWT. Staff permissions are evaluated against the current account. A customer portal request uses the customer ID on the authenticated principal.

## Staff routes

| Method and path | Permission | Result |
| --- | --- | --- |
| `POST /api/v1/vehicles` | `vehicle:create` | `201` with the registered vehicle. The body requires `vehicleNumber` and a positive `customerId`. |
| `POST /api/v1/vehicles/with-customer` | `vehicle:create` and `customer:register` | `201` with the new vehicle and its generated `customerId`. The body uses `vehicleNumber` and a nested `customer` object validated by the Customer create DTO. |
| `GET /api/v1/vehicles` | `vehicle:read` | List of vehicles. |
| `GET /api/v1/vehicles/{id}` | `vehicle:read` | One vehicle by ID. |
| `GET /api/v1/vehicles/number/{vehicleNumber}` | `vehicle:read` | Exact vehicle-number lookup after normalization. |
| `GET /api/v1/vehicles/customer/{customerId}` | `vehicle:read` | All vehicles belonging to the given customer. |
| `GET /api/v1/vehicles/search` | `vehicle:read` | Array of results. See the search contract below. |
| `PUT /api/v1/vehicles/{id}` | `vehicle:update` | Partial edit of vehicle metadata and mileage. |
| `PATCH /api/v1/vehicles/{id}/activate` | `vehicle:update` | Activate a vehicle whose customer is active. |
| `PATCH /api/v1/vehicles/{id}/deactivate` | `vehicle:update` | Deactivate a vehicle with no ongoing appointments or job cards. |

The standard vehicle response contains `id`, `vehicleNumber`, `customerId`, `vehicleType`, `brand`, `model`, `colour`, `engineNumber`, `chassisNumber`, `tagNumber`, `deliveryDate`, `currentMileage`, `status`, `createdAt`, and `updatedAt`.

Both create bodies accept the same optional vehicle fields as the update body. Numbers are stored in uppercase, with whitespace removed around the hyphen. The full format is a two- or three-letter prefix or a two- or three-digit prefix, followed by a hyphen and four digits. Existing-customer registration requires an `ACTIVE` customer. Combined registration creates a new customer even when the mobile already appears on another record. The customer and vehicle inserts share one transaction.

On this branch the nested `customer` uses the current Customer create DTO and service. It requires `customerType`, `name`, `mobile`, `address`, and `city`. A `PERSONAL` customer also requires a valid, unique `nic`. This example works with the current contract and its matching schema.

```json
{
  "vehicleNumber": "ABC-1234",
  "customer": {
    "customerType": "COMPANY",
    "name": "Example Customer",
    "mobile": "0771234567",
    "address": "10 Main Street",
    "city": "Colombo"
  }
}
```

The proposed minimal `name`, `mobile`, and `address` customer payload still depends on the Customer DTO and service changes in PR #110 and the matching Customer database schema. [Customer PR #110](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/110)

`PUT` accepts only `vehicleType`, `brand`, `model`, `colour`, `engineNumber`, `chassisNumber`, `tagNumber`, `deliveryDate`, and `currentMileage` as editable values. Omission preserves a value, explicit `null` clears it, and blank optional text also clears it. Delivery date is `YYYY-MM-DD`. Mileage is a finite, non-negative number. The registration number and owner are immutable after registration. `PUT` ignores `vehicleNumber` and `customerId` in the request body, including changed values. Ownership transfer is disabled pending approval of the final business requirements. Update the customer's details through Customer Management. `updatedAt` reflects the flushed update.

Validation returns `400`, missing records return `404`, and duplicate numbers, inactive customers at creation or activation, and ongoing work at deactivation return `409`. Missing or invalid authentication returns `401`. Insufficient permission returns `403`.

## Search contract for Members 03 and 05

Call `GET /api/v1/vehicles/search?query=ab-12&context=SUGGESTIONS&page=0&size=25` for Billing and Job Card suggestions. Use `context=MANAGEMENT` for Vehicle Management, which is also the default. Suggestions include only active vehicles with active customers. Management includes both vehicle statuses. Search is a case-insensitive substring of the vehicle number, supports partial plates, and sorts by vehicle number ascending. `page` is zero-based and defaults to `0`. `size` defaults to `25` and accepts `1` through `100`. A blank or malformed search returns `400`; an empty result returns `[]`.

Each result contains `id`, `vehicleNumber`, `status`, `customerId`, and `customerName`. The vehicle and customer IDs are the stable selection keys. The display name is the only additional customer information on this `vehicle:read` route. Phone, email, address, NIC, and account details stay outside this contract.

## Customer portal

`GET /api/customer/vehicles` and `GET /api/customer/vehicles/{id}` require `customer:self` and return the customer's own active and inactive vehicles. A vehicle outside the authenticated customer's ownership returns `404`. Staff write routes retain their staff permissions.

## Appointment workflows

Guest online booking is disabled. Security denies `POST /api/public/appointments`, and the guest creation service rejects requests without creating an appointment.

`POST /api/customer/appointments` requires an authenticated customer account with `customer:self`. The request uses `vehicleId`, `requestedDate` (today or later), and optional `serviceDescription`. The server takes the customer ID from the principal and validates that the selected vehicle belongs to that customer. The customer and vehicle must both be `ACTIVE`. A suspended customer fails authentication. An unknown vehicle or one owned by another customer returns `404`, and an inactive owned vehicle returns `409`. A valid request creates a `PENDING` appointment and returns `201` with the appointment ID and status.

Staff create appointments with `POST /api/v1/appointments` and `appointment:create`. For a linked appointment, staff supply both `customerId` and `vehicleId`. The service checks ownership, requires both records to be `ACTIVE`, and verifies that the submitted name, mobile, and plate match the registered records. For a plate-only appointment, staff omit both IDs and supply the name, mobile, plate, and requested date. The service stores these details as a snapshot and leaves both IDs empty. This staff workflow accepts unregistered plates and performs no vehicle or owner lookup.

`PATCH /api/v1/appointments/{id}/approve` requires `appointment:manage`, a `PENDING` appointment, and a confirmed date and time that have not passed in `Asia/Colombo`. For a linked appointment, approval requires both references and revalidates ownership and both `ACTIVE` statuses. A record with only one reference returns `409`. A staff plate-only appointment stays unlinked on approval, and the service performs no plate or owner lookup. Successful approval changes the status to `APPROVED`.

Customer and staff submissions share one active booking per normalized plate across all dates. Both `PENDING` and `APPROVED` block a new booking and return `409`. Terminal appointments remain in the booking history. Creation, approval, and the daily schedule use the Colombo business date.

`GET /api/customer/appointments` returns the customer's appointments newest first. `GET /api/customer/appointments/{id}` returns one owned appointment and responds with `404` for a missing or other customer's appointment. Both require `customer:self` and return only the appointment ID, plate, requested date, confirmed date, appointment time, service description, and status.

`GET /api/v1/appointments/search` requires `appointment:read`. It combines any supplied `customerName`, `mobile`, and `vehicleNumber` substring filters with exact `status`, `requestedDate`, and `confirmedDate` filters. Dates use `YYYY-MM-DD`. Pagination defaults to `page=0` and `size=25`, accepts up to `size=100`, and sorts by creation time and ID descending. The response contains `content` and `page` metadata. Existing list and filter routes retain their response shapes.

Staff cancellation accepts optional `staffNotes`. Omitting them or sending blank notes preserves existing notes. Appointment creation and each successful status change record one shared audit event using the authenticated account ID in the same transaction as the appointment write.

For concurrent booking protection, provision a PostgreSQL **partial unique index** named `uq_appointments_active_vehicle_number` on the canonical `garage.appointments.vehicle_number` column, with the predicate `status IN ('PENDING', 'APPROVED')`. Every writer must store the normalized plate. Before provisioning, identify noncanonical plates and active duplicates and resolve conflicts while retaining history. The pre-insert lookup rejects existing active rows, and the named index resolves concurrent inserts across channels and application instances. The application translates violations of that index to `409`. Verify the application role can insert appointment audit rows in `garage.audit_logs` using account IDs as actors.

## Deactivation and integration requirements

Deactivation checks `PENDING` and `APPROVED` appointments by vehicle ID or by matching the plate on an unlinked appointment. It also checks persisted `PENDING` and `IN_PROGRESS` Job Cards by vehicle ID through the `ServiceJob` mapping. Terminal records are kept. Customer suspension leaves existing vehicle statuses as recorded.

Linked appointment creation and approval use `VehicleService.requireActiveVehicleForWork(vehicleId, customerId)`. The method locks the vehicle first and its customer second, verifies ownership and both `ACTIVE` statuses, and holds the locks until the caller commits or rolls back.

Job Card (Member 03) and direct Billing (Member 05) write paths that create new work or return it to an ongoing state still need to call the same guard inside the write transaction, before saving. Suggestions can change after selection, so these paths must validate the selected IDs at write time. The requirement applies to new or reopened work. Payments and historical reads can continue against existing records. Member 01 should review the combined permission gate and the customer display name exposed to delegated `vehicle:read` accounts.
