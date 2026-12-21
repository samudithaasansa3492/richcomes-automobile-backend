package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.dto.CustomerAppointmentResponse;
import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.customer.service.CustomerService;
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
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentCustomerListTest {
    private static final AccountPrincipal CUSTOMER = new AccountPrincipal(
            42L, null, "synthetic.customer", Set.of("CUSTOMER"), Set.of("customer:self"), 7L);

    @Mock AppointmentRepository appointments;
    @Mock CustomerService customers;
    @Mock VehicleService vehicles;
    @InjectMocks AppointmentService service;

    @Test
    void listsByCustomerLinkAndMapsCustomerResponseFields() {
        var requestedDate = LocalDate.of(2026, 12, 1);
        var confirmedDate = requestedDate.plusDays(1);
        var appointmentTime = LocalTime.of(10, 30);
        var appointment = new Appointment();
        ReflectionTestUtils.setField(appointment, "id", 31L);
        appointment.setVehicleNumber("QA-1001");
        appointment.setRequestedDate(requestedDate);
        appointment.setConfirmedDate(confirmedDate);
        appointment.setAppointmentTime(appointmentTime);
        appointment.setStatus(AppointmentStatus.APPROVED);
        when(appointments.findByCustomer_Id(7L)).thenReturn(List.of(appointment));

        assertEquals(List.of(new CustomerAppointmentResponse(
                31L, "QA-1001", requestedDate, confirmedDate, appointmentTime, AppointmentStatus.APPROVED)),
                service.listCustomerAppointments(CUSTOMER));
        verify(appointments).findByCustomer_Id(7L);
        verifyNoMoreInteractions(appointments);
        verifyNoInteractions(customers, vehicles);
    }

    @Test
    void returnsEmptyListWhenTheCustomerHasNoLinkedAppointments() {
        when(appointments.findByCustomer_Id(7L)).thenReturn(List.of());

        assertEquals(List.of(), service.listCustomerAppointments(CUSTOMER));
        verify(appointments).findByCustomer_Id(7L);
        verifyNoMoreInteractions(appointments);
    }

    @Test
    void requiresAValidCustomerLinkExactRoleAndSelfAuthorityBeforeQuerying() {
        assertForbidden(null);
        assertForbidden(new AccountPrincipal(42L, null, "synthetic.customer",
                Set.of("CUSTOMER"), Set.of("customer:self"), null));
        assertForbidden(new AccountPrincipal(42L, null, "synthetic.customer",
                Set.of("CUSTOMER"), Set.of("customer:self"), 0L));
        assertForbidden(new AccountPrincipal(42L, null, "synthetic.customer",
                Set.of("CUSTOMER", "CASHIER"), Set.of("customer:self"), 7L));
        assertForbidden(new AccountPrincipal(42L, null, "synthetic.customer",
                Set.of("CUSTOMER"), Set.of(), 7L));
        verifyNoInteractions(appointments, customers, vehicles);
    }

    private void assertForbidden(AccountPrincipal principal) {
        var error = assertThrows(ResponseStatusException.class,
                () -> service.listCustomerAppointments(principal));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }
}
