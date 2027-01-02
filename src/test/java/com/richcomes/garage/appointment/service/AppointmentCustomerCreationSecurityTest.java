package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.dto.AppointmentCreateRequest;
import com.richcomes.garage.appointment.dto.CustomerAppointmentCreateRequest;
import com.richcomes.garage.appointment.dto.GuestAppointmentCreateRequest;
import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import com.richcomes.garage.vehicle.service.VehicleService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentCustomerCreationSecurityTest {

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private VehicleService vehicleService;

    @InjectMocks
    private AppointmentService appointmentService;

    private final Long customerId = 10L;
    private final Long vehicleId = 20L;

    @Test
    void authenticatedCustomerCreatesAppointmentUsingPrincipalIdentity() {
        Customer customer = customer(CustomerStatus.ACTIVE);
        Vehicle vehicle = vehicle(customer, VehicleStatus.ACTIVE);

        when(vehicleService.requireActiveVehicleForWork(vehicleId, customerId)).thenReturn(vehicle);
        when(appointmentRepository.save(any(Appointment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = appointmentService.createCustomerAppointment(
                customerRequest(),
                principal(customerId)
        );

        assertEquals(AppointmentStatus.PENDING, response.getStatus());
        verify(vehicleService).requireActiveVehicleForWork(vehicleId, customerId);
        verify(appointmentRepository).save(any(Appointment.class));
    }

    @Test
    void suspendedCustomerCannotCreateOnlineAppointment() {
        when(vehicleService.requireActiveVehicleForWork(vehicleId, customerId))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Customer is not active"));

        var exception = assertThrows(ResponseStatusException.class,
                () -> appointmentService.createCustomerAppointment(customerRequest(), principal(customerId)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(appointmentRepository, never()).save(any(Appointment.class));
    }

    @Test
    void inactiveVehicleCannotCreateOnlineAppointment() {
        when(vehicleService.requireActiveVehicleForWork(vehicleId, customerId))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Vehicle is not active"));

        var exception = assertThrows(ResponseStatusException.class,
                () -> appointmentService.createCustomerAppointment(customerRequest(), principal(customerId)));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(appointmentRepository, never()).save(any(Appointment.class));
    }

    @Test
    void anotherCustomersVehicleCannotCreateOnlineAppointment() {
        when(vehicleService.requireActiveVehicleForWork(vehicleId, customerId))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found"));

        var exception = assertThrows(ResponseStatusException.class,
                () -> appointmentService.createCustomerAppointment(customerRequest(), principal(customerId)));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        verify(appointmentRepository, never()).save(any(Appointment.class));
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
        verify(appointmentRepository, never()).save(any(Appointment.class));
    }

    @Test
    void publicGuestCreationRemainsDisabledAtServiceLayer() {
        var exception = assertThrows(ResponseStatusException.class,
                () -> appointmentService.createGuestAppointment(new GuestAppointmentCreateRequest()));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(appointmentRepository, never()).save(any(Appointment.class));
    }

    @Test
    void staffPlateOnlyAppointmentCreationRemainsSupported() {
        AppointmentCreateRequest request = new AppointmentCreateRequest();
        request.setCustomerName("Staff Visitor");
        request.setCustomerMobile("0771234567");
        request.setVehicleNumber("ABC-2477");
        request.setRequestedDate(LocalDate.now().plusDays(2));

        when(appointmentRepository.save(any(Appointment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = appointmentService.createAppointment(request);

        assertEquals(AppointmentStatus.PENDING, response.getStatus());
        verify(vehicleService, never()).requireActiveVehicleForWork(any(), any());
        verify(appointmentRepository).save(any(Appointment.class));
    }

    @Test
    void registeredStaffAppointmentUsesSharedActivePairValidation() {
        Customer customer = customer(CustomerStatus.ACTIVE);
        Vehicle vehicle = vehicle(customer, VehicleStatus.ACTIVE);
        AppointmentCreateRequest request = new AppointmentCreateRequest();
        request.setCustomerId(customerId);
        request.setVehicleId(vehicleId);
        request.setCustomerName("Nimal Perera");
        request.setCustomerMobile("0771234567");
        request.setVehicleNumber("ABC-2477");
        request.setRequestedDate(LocalDate.now().plusDays(2));

        customer.setName("Nimal Perera");
        customer.setMobile("0771234567");
        vehicle.setVehicleNumber("ABC-2477");
        when(vehicleService.requireActiveVehicleForWork(vehicleId, customerId)).thenReturn(vehicle);
        when(appointmentRepository.save(any(Appointment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = appointmentService.createAppointment(request);

        assertEquals(AppointmentStatus.PENDING, response.getStatus());
        verify(vehicleService).requireActiveVehicleForWork(vehicleId, customerId);
    }

    private CustomerAppointmentCreateRequest customerRequest() {
        CustomerAppointmentCreateRequest request = new CustomerAppointmentCreateRequest();
        request.setVehicleId(vehicleId);
        request.setRequestedDate(LocalDate.now().plusDays(2));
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
