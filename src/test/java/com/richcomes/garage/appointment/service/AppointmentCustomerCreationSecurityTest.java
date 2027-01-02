package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.dto.AppointmentCreateRequest;
import com.richcomes.garage.appointment.dto.CustomerAppointmentCreateRequest;
import com.richcomes.garage.appointment.dto.GuestAppointmentCreateRequest;
import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import com.richcomes.garage.vehicle.service.VehicleService;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentCustomerCreationSecurityTest {

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private VehicleService vehicleService;

    @Mock
    private AuditLogService auditLogService;

    private AppointmentService appointmentService;

    @BeforeEach
    void setUp() {
        appointmentService = new AppointmentService(appointmentRepository, vehicleService, auditLogService, Clock.systemUTC());
    }

    private static final AccountPrincipal STAFF = new AccountPrincipal(
            50L, null, "staff", Set.of("CASHIER"), Set.of("appointment:create"));

    private final Long customerId = 10L;
    private final Long vehicleId = 20L;

    @Test
    void authenticatedCustomerCreatesAppointmentUsingPrincipalIdentity() {
        Customer customer = customer(CustomerStatus.ACTIVE);
        Vehicle vehicle = vehicle(customer, VehicleStatus.ACTIVE);

        when(vehicleService.requireActiveVehicleForWork(vehicleId, customerId)).thenReturn(vehicle);
        mockAppointmentInsert();

        var response = appointmentService.createCustomerAppointment(
                customerRequest(),
                principal(customerId)
        );

        assertEquals(AppointmentStatus.PENDING, response.getStatus());
        verify(vehicleService).requireActiveVehicleForWork(vehicleId, customerId);
        verify(appointmentRepository).saveAndFlush(any(Appointment.class));
    }

    @Test
    void suspendedCustomerCannotCreateOnlineAppointment() {
        when(vehicleService.requireActiveVehicleForWork(vehicleId, customerId))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Customer is not active"));

        var exception = assertThrows(ResponseStatusException.class,
                () -> appointmentService.createCustomerAppointment(customerRequest(), principal(customerId)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(appointmentRepository, never()).saveAndFlush(any(Appointment.class));
    }

    @Test
    void inactiveVehicleCannotCreateOnlineAppointment() {
        when(vehicleService.requireActiveVehicleForWork(vehicleId, customerId))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Vehicle is not active"));

        var exception = assertThrows(ResponseStatusException.class,
                () -> appointmentService.createCustomerAppointment(customerRequest(), principal(customerId)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(appointmentRepository, never()).saveAndFlush(any(Appointment.class));
    }

    @Test
    void anotherCustomersVehicleCannotCreateOnlineAppointment() {
        when(vehicleService.requireActiveVehicleForWork(vehicleId, customerId))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found"));

        var exception = assertThrows(ResponseStatusException.class,
                () -> appointmentService.createCustomerAppointment(customerRequest(), principal(customerId)));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        verify(appointmentRepository, never()).saveAndFlush(any(Appointment.class));
    }

    @Test
    void unauthenticatedOrIncorrectPrincipalCannotCreateOnlineAppointment() {
        for (AccountPrincipal principal : new AccountPrincipal[]{
                null,
                new AccountPrincipal(1L, null, "customer", Set.of("CUSTOMER"), Set.of(), null),
                new AccountPrincipal(1L, null, "cashier", Set.of("CASHIER"), Set.of("customer:self"), customerId)
        }) {
            var exception = assertThrows(ResponseStatusException.class,
                    () -> appointmentService.createCustomerAppointment(customerRequest(), principal));
            assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        }
        verify(appointmentRepository, never()).saveAndFlush(any(Appointment.class));
    }

    @Test
    void publicGuestCreationRemainsDisabledAtServiceLayer() {
        var exception = assertThrows(ResponseStatusException.class,
                () -> appointmentService.createGuestAppointment(new GuestAppointmentCreateRequest()));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(appointmentRepository, never()).saveAndFlush(any(Appointment.class));
    }

    @Test
    void staffPlateOnlyAppointmentCreationRemainsSupported() {
        AppointmentCreateRequest request = staffRequest();
        mockAppointmentInsert();

        var response = appointmentService.createAppointment(request, STAFF);

        assertEquals(AppointmentStatus.PENDING, response.getStatus());
        verify(vehicleService, never()).requireActiveVehicleForWork(any(), any());
        verify(appointmentRepository).saveAndFlush(any(Appointment.class));
    }

    @Test
    void registeredStaffAppointmentUsesSharedActivePairValidation() {
        Customer customer = customer(CustomerStatus.ACTIVE);
        Vehicle vehicle = vehicle(customer, VehicleStatus.ACTIVE);
        AppointmentCreateRequest request = staffRequest();
        request.setCustomerId(customerId);
        request.setVehicleId(vehicleId);

        when(vehicleService.requireActiveVehicleForWork(vehicleId, customerId)).thenReturn(vehicle);
        mockAppointmentInsert();

        var response = appointmentService.createAppointment(request, STAFF);

        assertEquals(AppointmentStatus.PENDING, response.getStatus());
        verify(vehicleService).requireActiveVehicleForWork(vehicleId, customerId);
    }

    @Test
    void translatesOnlyTheNamedActivePlateIndexViolationAndSkipsAudit() {
        var duplicate = integrityViolation("uq_appointments_active_vehicle_number");
        var unrelated = integrityViolation("unrelated_constraint");
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenThrow(duplicate, unrelated);

        var conflict = assertThrows(ResponseStatusException.class,
                () -> appointmentService.createAppointment(staffRequest(), STAFF));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
        assertSame(unrelated, assertThrows(DataIntegrityViolationException.class,
                () -> appointmentService.createAppointment(staffRequest(), STAFF)));
        verifyNoInteractions(auditLogService);
    }

    private DataIntegrityViolationException integrityViolation(String constraintName) {
        return new DataIntegrityViolationException("Insert failed", new ConstraintViolationException(
                "Constraint violation", new SQLException("Unique violation", "23505"), constraintName));
    }

    private AppointmentCreateRequest staffRequest() {
        AppointmentCreateRequest request = new AppointmentCreateRequest();
        request.setCustomerName("Nimal Perera");
        request.setCustomerMobile("0771234567");
        request.setVehicleNumber("ABC-2477");
        request.setRequestedDate(LocalDate.now(ZoneId.of("Asia/Colombo")).plusDays(2));
        return request;
    }

    private void mockAppointmentInsert() {
        when(appointmentRepository.saveAndFlush(any(Appointment.class))).thenAnswer(invocation -> {
            Appointment appointment = invocation.getArgument(0);
            ReflectionTestUtils.setField(appointment, "id", 105L);
            return appointment;
        });
    }

    private CustomerAppointmentCreateRequest customerRequest() {
        CustomerAppointmentCreateRequest request = new CustomerAppointmentCreateRequest();
        request.setVehicleId(vehicleId);
        request.setRequestedDate(LocalDate.now(ZoneId.of("Asia/Colombo")).plusDays(2));
        return request;
    }

    private AccountPrincipal principal(Long principalCustomerId) {
        return new AccountPrincipal(
                1L,
                null,
                "customer.one",
                Set.of("CUSTOMER"),
                Set.of("customer:self"),
                principalCustomerId
        );
    }

    private Customer customer(CustomerStatus status) {
        Customer customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", customerId);
        customer.setStatus(status);
        customer.setName("Nimal Perera");
        customer.setMobile("0771234567");
        return customer;
    }

    private Vehicle vehicle(Customer customer, VehicleStatus status) {
        Vehicle vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", vehicleId);
        vehicle.setCustomer(customer);
        vehicle.setStatus(status);
        vehicle.setVehicleNumber("ABC-2477");
        return vehicle;
    }
}
