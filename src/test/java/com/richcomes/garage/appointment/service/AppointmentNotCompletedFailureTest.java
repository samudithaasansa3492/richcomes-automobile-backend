package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.vehicle.service.VehicleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentNotCompletedFailureTest {
    private static final long APPOINTMENT_ID = 105L;
    private static final long ACTOR_ID = 50L;
    private static final String REASON = "Customer did not arrive";

    @Mock private AppointmentRepository appointments;
    @Mock private CustomerService customers;
    @Mock private VehicleService vehicles;
    @Mock private AuditLogService auditLogs;

    private AppointmentService service;
    private Appointment appointment;

    @BeforeEach
    void setUp() {
        var clock = Clock.fixed(Instant.parse("2026-12-01T05:00:00Z"), ZoneOffset.UTC);
        service = new AppointmentService(appointments, customers, vehicles, auditLogs, clock);
        appointment = new Appointment();
        appointment.setStatus(AppointmentStatus.APPROVED);
        appointment.setConfirmedDate(LocalDate.of(2026, 12, 1));
        appointment.setAppointmentTime(LocalTime.of(10, 30));
        when(appointments.findByIdForUpdate(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
    }

    @Test
    void failedAppointmentSaveDoesNotWriteAuditEntry() {
        var failure = new DataIntegrityViolationException("Synthetic appointment save failure");
        when(appointments.save(appointment)).thenThrow(failure);

        assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                () -> service.markNotCompleted(APPOINTMENT_ID, REASON, null, ACTOR_ID)));
        verifyNoInteractions(auditLogs);
    }

    @Test
    void propagatesAuditWriteFailureForTransactionRollback() {
        var failure = new DataIntegrityViolationException("Synthetic audit write failure");
        when(appointments.save(appointment)).thenReturn(appointment);
        when(auditLogs.logEvent(ACTOR_ID, "MARK_NOT_COMPLETED", "APPOINTMENT", APPOINTMENT_ID,
                "status=APPROVED", "status=NOT_COMPLETED", "Appointment marked not completed", null))
                .thenThrow(failure);

        assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                () -> service.markNotCompleted(APPOINTMENT_ID, REASON, null, ACTOR_ID)));
    }
}
