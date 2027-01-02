
package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.vehicle.service.VehicleService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentStaffCancellationSecurityTest {

    private static final Long APPOINTMENT_ID = 105L;
    private static final Long ACCOUNT_ID = 50L;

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

    @Test
    void ownerCanCancelPendingAppointment() {

        Appointment appointment = appointment(
                AppointmentStatus.PENDING
        );

        mockAppointmentSave(appointment);

        var response = appointmentService.cancelStaffAppointment(
                APPOINTMENT_ID,
                "  Customer requested cancellation  ",
                "  Confirmed on the phone  ",
                staffPrincipal("OWNER", true)
        );

        assertEquals(AppointmentStatus.CANCELLED, response.getStatus());
        assertEquals(
                "Customer requested cancellation",
                response.getCancellationReason()
        );
        assertEquals(ACCOUNT_ID, response.getCancelledByAccountId());
        assertEquals("STAFF", response.getCancelledByType());
        assertNotNull(response.getCancelledAt());
        assertEquals("Confirmed on the phone", response.getStaffNotes());
        verify(auditLogService).logEvent(ACCOUNT_ID, "STATUS_CHANGE", "APPOINTMENT", APPOINTMENT_ID,
                "PENDING", "CANCELLED", "Appointment status changed", null);

        verify(appointmentRepository).save(appointment);
    }

    @Test
    void authorizedCashierCanCancelApprovedAppointment() {

        Appointment appointment = appointment(
                AppointmentStatus.APPROVED
        );
        appointment.setStaffNotes("Prior staff notes");

        mockAppointmentSave(appointment);

        var response = appointmentService.cancelStaffAppointment(
                APPOINTMENT_ID,
                "Customer cannot attend",
                null,
                staffPrincipal("CASHIER", true)
        );

        assertEquals(AppointmentStatus.CANCELLED, response.getStatus());
        assertEquals("STAFF", response.getCancelledByType());
        assertEquals("Prior staff notes", response.getStaffNotes());

        verify(appointmentRepository).save(appointment);
    }

    @Test
    void cashierWithoutPermissionCannotCancel() {

        assertError(
                HttpStatus.FORBIDDEN,
                () -> appointmentService.cancelStaffAppointment(
                        APPOINTMENT_ID,
                        "Cancel appointment",
                        null,
                        staffPrincipal("CASHIER", false)
                )
        );

        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void ownerWithoutPermissionCannotCancel() {

        assertError(
                HttpStatus.FORBIDDEN,
                () -> appointmentService.cancelStaffAppointment(
                        APPOINTMENT_ID,
                        "Cancel appointment",
                        null,
                        staffPrincipal("OWNER", false)
                )
        );

        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void customerCannotUseStaffCancellation() {

        AccountPrincipal principal = new AccountPrincipal(
                ACCOUNT_ID,
                null,
                "customer",
                Set.of("CUSTOMER"),
                Set.of("appointment:manage"),
                10L
        );

        assertError(
                HttpStatus.FORBIDDEN,
                () -> appointmentService.cancelStaffAppointment(
                        APPOINTMENT_ID,
                        "Cancel appointment",
                        null,
                        principal
                )
        );

        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void unauthenticatedUserCannotCancel() {

        assertError(
                HttpStatus.FORBIDDEN,
                () -> appointmentService.cancelStaffAppointment(
                        APPOINTMENT_ID,
                        "Cancel appointment",
                        null,
                        null
                )
        );

        verifyNoInteractions(appointmentRepository);
    }

    @ParameterizedTest
    @EnumSource(
            value = AppointmentStatus.class,
            names = {
                    "REJECTED",
                    "DONE",
                    "NOT_COMPLETED",
                    "CANCELLED"
            }
    )
    void staffCannotCancelInvalidStatus(
            AppointmentStatus status) {

        Appointment appointment = appointment(status);

        when(appointmentRepository.findByIdForUpdate(APPOINTMENT_ID))
                .thenReturn(Optional.of(appointment));

        assertError(
                HttpStatus.CONFLICT,
                () -> appointmentService.cancelStaffAppointment(
                        APPOINTMENT_ID,
                        "Cancel appointment",
                        null,
                        staffPrincipal("OWNER", true)
                )
        );

        assertEquals(status, appointment.getStatus());

        verify(appointmentRepository, never()).save(any());
    }

    @Test
    void blankCancellationReasonIsRejected() {

        assertError(
                HttpStatus.BAD_REQUEST,
                () -> appointmentService.cancelStaffAppointment(
                        APPOINTMENT_ID,
                        "   ",
                        null,
                        staffPrincipal("OWNER", true)
                )
        );

        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void missingCancellationReasonIsRejected() {

        assertError(
                HttpStatus.BAD_REQUEST,
                () -> appointmentService.cancelStaffAppointment(
                        APPOINTMENT_ID,
                        null,
                        null,
                        staffPrincipal("OWNER", true)
                )
        );

        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void cancellationReasonOver1000CharactersIsRejected() {

        assertError(
                HttpStatus.BAD_REQUEST,
                () -> appointmentService.cancelStaffAppointment(
                        APPOINTMENT_ID,
                        "A".repeat(1001),
                        null,
                        staffPrincipal("OWNER", true)
                )
        );

        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void invalidAppointmentIdIsRejected() {

        assertError(
                HttpStatus.BAD_REQUEST,
                () -> appointmentService.cancelStaffAppointment(
                        -1L,
                        "Cancel appointment",
                        null,
                        staffPrincipal("OWNER", true)
                )
        );

        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void nonexistentAppointmentReturnsNotFound() {

        when(appointmentRepository.findByIdForUpdate(APPOINTMENT_ID))
                .thenReturn(Optional.empty());

        assertError(
                HttpStatus.NOT_FOUND,
                () -> appointmentService.cancelStaffAppointment(
                        APPOINTMENT_ID,
                        "Cancel appointment",
                        null,
                        staffPrincipal("OWNER", true)
                )
        );

        verify(appointmentRepository, never()).save(any());
    }

    private void mockAppointmentSave(Appointment appointment) {

        when(appointmentRepository.findByIdForUpdate(APPOINTMENT_ID))
                .thenReturn(Optional.of(appointment));

        when(appointmentRepository.save(appointment))
                .thenReturn(appointment);
    }

    private Appointment appointment(AppointmentStatus status) {

        Appointment appointment = new Appointment();

        ReflectionTestUtils.setField(
                appointment,
                "id",
                APPOINTMENT_ID
        );

        appointment.setCustomerName("Nimal Perera");
        appointment.setCustomerMobile("0771234567");
        appointment.setVehicleNumber("ABC-2477");
        appointment.setRequestedDate(LocalDate.of(2026, 12, 1));
        appointment.setStatus(status);

        return appointment;
    }

    private AccountPrincipal staffPrincipal(
            String role,
            boolean canManage) {

        return new AccountPrincipal(
                ACCOUNT_ID,
                null,
                "staff",
                Set.of(role),
                canManage
                        ? Set.of("appointment:manage")
                        : Set.of(),
                null
        );
    }

    private void assertError(
            HttpStatus status,
            org.junit.jupiter.api.function.Executable action) {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                action
        );

        assertEquals(status, exception.getStatusCode());
    }
}
