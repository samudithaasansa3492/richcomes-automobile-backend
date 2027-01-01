# Vehicle API and work integration

All routes use the existing bearer JWT. Staff permissions are evaluated against the current account. A customer portal request uses the customer ID on the authenticated principal.

## Staff routes

| Method and path | Permission | Result |
| --- | --- | --- |
| `POST /api/v1/vehicles` | `vehicle:create` | `201` with the registered vehicle. The body requires `vehicleNumber` and a positive `customerId`. |
| `POST /api/v1/vehicles/with-customer` | `vehicle:create` and `customer:register` | `201` with the new vehicle and its generated `customerId`. The body uses `vehicleNumber` and a nested `customer` object validated by the Customer create DTO. |
| `GET /api/v1/vehicles` | `vehicle:read` | List of vehicles. |
| `GET /api/v1/vehicles/{id}` | `vehicle:read` | One vehicle by ID. |
| `GET /api/v1/vehicles/number/{vehicleNumber}` | `vehicle:read` | Existing exact vehicle-number lookup. |
| `GET /api/v1/vehicles/customer/{customerId}` | `vehicle:read` | All vehicles belonging to the given customer. |
| `GET /api/v1/vehicles/search` | `vehicle:read` | Array of results. See the search contract below. |
| `PUT /api/v1/vehicles/{id}` | `vehicle:update` | Partial edit of vehicle metadata and mileage. |
| `PATCH /api/v1/vehicles/{id}/activate` | `vehicle:update` | Activate a vehicle whose customer is active. |
| `PATCH /api/v1/vehicles/{id}/deactivate` | `vehicle:update` | Deactivate a vehicle with no ongoing appointments or job cards. |

The standard vehicle response contains `id`, `vehicleNumber`, `customerId`, `vehicleType`, `brand`, `model`, `colour`, `engineNumber`, `chassisNumber`, `tagNumber`, `deliveryDate`, `currentMileage`, `status`, `createdAt`, and `updatedAt`.

Both create bodies accept the same optional vehicle fields as the update body. Numbers are stored in uppercase, with whitespace removed around the hyphen. The full format is a two- or three-letter prefix or a two- or three-digit prefix, followed by a hyphen and four digits. Combined registration creates a new customer even when the mobile already appears on another record. The two inserts share a transaction. Customer PR [#110](https://github.com/samudithaasansa3492/richcomes-automobile-backend/pull/110) and its matching Customer schema are prerequisites for the finalized combined payload:

```json
{
  "vehicleNumber": "ABC-1234",
  "customer": {"name": "Example Customer", "mobile": "0771234567", "address": "10 Main Street"}
}
```

Until that dependency lands, combined registration uses the branch's current Customer DTO, which still requires `customerType` and `city`. The implementation leaves validation to that DTO and service.

`PUT` accepts only `vehicleType`, `brand`, `model`, `colour`, `engineNumber`, `chassisNumber`, `tagNumber`, `deliveryDate`, and `currentMileage` as editable values. Omission preserves a value, explicit `null` clears it, and blank optional text also clears it. Delivery date is `YYYY-MM-DD`. Mileage is a finite, non-negative number. Echoed `vehicleNumber` and `customerId` values are ignored for compatibility with clients that submit the entire vehicle. Update the customer's details through Customer Management. `updatedAt` reflects the flushed update.

Validation returns `400`, missing records return `404`, and duplicate numbers, inactive customers at creation or activation, and ongoing work at deactivation return `409`. Missing or invalid authentication returns `401`. Insufficient permission returns `403`.

## Search contract for Members 03 and 05

Call `GET /api/v1/vehicles/search?query=ab-12&context=SUGGESTIONS&page=0&size=25` for Billing and Job Card suggestions. Use `context=MANAGEMENT` for Vehicle Management, which is also the default. Suggestions include only active vehicles with active customers. Management includes both vehicle statuses. Search is a case-insensitive substring of the vehicle number, supports partial plates, and sorts by vehicle number ascending. `page` is zero-based and defaults to `0`. `size` defaults to `25` and accepts `1` through `100`. A blank or malformed search returns `400`; an empty result returns `[]`.

Each result contains `id`, `vehicleNumber`, `status`, `customerId`, and `customerName`. The vehicle and customer IDs are the stable selection keys. The display name is the only additional customer information on this `vehicle:read` route. Phone, email, address, NIC, and account details stay outside this contract.

## Customer portal

`GET /api/customer/vehicles` and `GET /api/customer/vehicles/{id}` require `customer:self` and return the customer's own active and inactive vehicles. A vehicle outside the authenticated customer's ownership returns `404`. Staff write routes retain their staff permissions.

## Appointment and new-work locking

Deactivation checks `PENDING` and `APPROVED` appointments, including plate-only bookings, and `PENDING` and `IN_PROGRESS` Job Cards. Terminal records are kept. Customer suspension leaves existing vehicle statuses as recorded.

Authenticated, staff, and guest appointment creation validate the active customer/vehicle pair. Plate-only bookings must reference a registered active vehicle with an active owner. They keep the submitted guest details as an unlinked snapshot. Approval also revalidates the pair. A plate-only booking receives a generic conflict for an unavailable plate.

Job Card and direct Billing writes must call `VehicleService.requireActiveVehicleForWork(vehicleId, customerId)` inside their existing write transaction, before creating work or reopening it into an ongoing state. The method locks the vehicle first and its customer second, verifies ownership and both statuses, and holds the locks until the caller commits or rolls back. Search results can change after selection. Payment and historical reads can continue against existing records. The Vehicle module can query persisted Job Cards through the existing `ServiceJob` mapping. Member 03 and Member 05 own adoption on their respective write paths. Member 01 should review the combined permission gate and the limited customer display fields available to delegated `vehicle:read` accounts.
