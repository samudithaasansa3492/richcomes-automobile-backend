package com.richcomes.garage.service.service;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class JobCardCreationPolicyTest {
    private Customer customer;
    private Vehicle vehicle;
    private ServiceJobDTO request;
    private Appointment appointment;

    @BeforeEach
    void setUp() {
        customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", 1L);
        customer.setStatus(CustomerStatus.ACTIVE);
        vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", 2L);
        vehicle.setCustomer(customer);
        vehicle.setStatus(VehicleStatus.ACTIVE);
        request = new ServiceJobDTO();
        request.setVehicleId(2L);
        appointment = new Appointment();
        appointment.setCustomer(customer);
        appointment.setVehicle(vehicle);
        appointment.setStatus(AppointmentStatus.APPROVED);
    }

    @Test
    void resolvesOwnerWhenCustomerOmitted() {
        var job = JobCardCreationPolicy.newWalkIn(request, vehicle);
        assertEquals(1L, job.getCustomerId());
        assertEquals(2L, job.getVehicleId());
        assertNull(job.getId());
        assertNull(job.getActualCompletionDate());
        assertNull(job.getJobNo());
    }

    @Test
    void rejectsMismatchedOwner() {
        request.setCustomerId(3L);
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> JobCardCreationPolicy.newWalkIn(request, vehicle)).getStatusCode().value());
    }

    @Test
    void rejectsSuspendedOwner() {
        customer.setStatus(CustomerStatus.SUSPENDED);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> JobCardCreationPolicy.newWalkIn(request, vehicle)).getStatusCode().value());
    }

    @Test
    void rejectsMissingVehicle() {
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> JobCardCreationPolicy.newWalkIn(request, null)).getStatusCode().value());
    }

    @Test
    void acceptsMatchingApprovedAssociation() {
        assertDoesNotThrow(() -> JobCardCreationPolicy.requireApprovedAssociation(appointment, 1L, 2L));
    }

    @Test
    void rejectsUnapprovedAppointment() {
        appointment.setStatus(AppointmentStatus.PENDING);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> JobCardCreationPolicy.requireApprovedAssociation(appointment, 1L, 2L)).getStatusCode().value());
    }

    @Test
    void rejectsMismatchedAppointmentVehicle() {
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> JobCardCreationPolicy.requireApprovedAssociation(appointment, 1L, 3L)).getStatusCode().value());
    }

    @Test
    void rejectsUnregisteredAppointment() {
        appointment.setVehicle(null);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> JobCardCreationPolicy.requireApprovedAssociation(appointment, 1L, 2L)).getStatusCode().value());
    }
}
