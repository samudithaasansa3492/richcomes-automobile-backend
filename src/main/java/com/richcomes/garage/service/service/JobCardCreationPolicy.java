package com.richcomes.garage.service.service;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Independent integration: server-owned Job Card identity and registered vehicle
 * validation. The appointment resolver is a reusable policy for the future
 * locked appointment association; it does not persist or authorize that link.
 */
public final class JobCardCreationPolicy {
    private JobCardCreationPolicy() {}

    public static void validateNewRequest(ServiceJobDTO request) {
        if (request == null || request.getId() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "New Job Card must not supply an existing ID");
        }
        if (request.getAppointmentId() != null && request.getAppointmentId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid appointment ID is required");
        }
        if (request.getVehicleId() == null || request.getVehicleId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Valid registered vehicle ID is required");
        }
        if (request.getCustomerId() != null && request.getCustomerId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Valid customer ID is required");
        }
    }

    public static ServiceJob newWalkIn(ServiceJobDTO request, Vehicle vehicle) {
        validateNewRequest(request);
        if (vehicle == null || !request.getVehicleId().equals(vehicle.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found");
        }
        if (vehicle.getStatus() != VehicleStatus.ACTIVE || vehicle.getCustomer() == null
                || vehicle.getCustomer().getId() == null
                || vehicle.getCustomer().getStatus() != CustomerStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Job Card requires an active vehicle and active registered customer");
        }
        Long ownerId = vehicle.getCustomer().getId();
        if (request.getCustomerId() != null && !ownerId.equals(request.getCustomerId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Customer must match the registered vehicle owner");
        }
        ServiceJob job = new ServiceJob();
        job.setVehicleId(vehicle.getId());
        job.setCustomerId(ownerId);
        job.setAssignedEmployeeId(request.getAssignedEmployeeId());
        job.setExpectedCompletionDate(request.getExpectedCompletionDate());
        job.setComplaintDescription(request.getComplaintDescription());
        job.setNotes(request.getNotes());
        // Identity, job number, lifecycle status and actual timestamps are server-owned.
        return job;
    }

    /**
     * Pure association validation; caller must hold the appointment row lock,
     * enforce uniqueness in the database and revalidate current ownership.
     */
    public static void requireApprovedAssociation(Appointment appointment,
                                                  Long customerId, Long vehicleId) {
        if (appointment == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Appointment not found");
        }
        if (appointment.getStatus() != AppointmentStatus.APPROVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only approved appointments may be linked");
        }
        if (customerId == null || vehicleId == null || appointment.getCustomer() == null
                || appointment.getVehicle() == null
                || !customerId.equals(appointment.getCustomer().getId())
                || !vehicleId.equals(appointment.getVehicle().getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Appointment must match the registered customer and vehicle");
        }
    }
}
