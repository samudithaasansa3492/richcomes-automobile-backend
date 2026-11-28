package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.vehicle.service.VehicleService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppointmentNotCompletedScheduleTest {
    private static final long APPOINTMENT_ID = 105L;
    private static final long ACTOR_ID = 50L;
    private static final LocalDate CONFIRMED_DATE = LocalDate.of(2026, 12, 1);
    private static final LocalTime APPOINTMENT_TIME = LocalTime.of(10, 30);
    private static final Instant SCHEDULED_INSTANT = Instant.parse("2026-12-01T05:00:00Z");
    private static final String ORIGINAL_REASON = "Existing reason";
    private static final String ORIGINAL_NOTES = "Existing staff notes";
    private static final String REASON = "Customer did not arrive";
    private static final String NOTES = "Synthetic staff notes";

    @Mock private AppointmentRepository appointments;
    @Mock private CustomerService customers;
    @Mock private VehicleService vehicles;
    @Mock private AuditLogService auditLogs;

    @Test
    void rejectsMissingAuditActorBeforeLockingAppointment() {
        var error = assertThrows(ResponseStatusException.class,
                () -> serviceAt(SCHEDULED_INSTANT).markNotCompleted(APPOINTMENT_ID, REASON, NOTES, null));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        verifyNoInteractions(appointments, auditLogs);
    }

    @Test
    void rejectsOneSecondBeforeScheduleWithoutChangingAppointment() {
        assertRejected(approvedAppointment(), SCHEDULED_INSTANT.minusSeconds(1), REASON, HttpStatus.CONFLICT);
    }

    @Test
    void marksNotCompletedExactlyAtSchedule() {
        assertMarkedNotCompleted(approvedAppointment(), SCHEDULED_INSTANT);
    }

    @Test
    void marksNotCompletedAfterSchedule() {
        assertMarkedNotCompleted(approvedAppointment(), SCHEDULED_INSTANT.plusSeconds(1));
    }

    @Test
    void rejectsMissingConfirmedDateWithoutChangingAppointment() {
        var appointment = approvedAppointment();
        appointment.setConfirmedDate(null);
        assertRejected(appointment, SCHEDULED_INSTANT, REASON, HttpStatus.CONFLICT);
    }

    @Test
    void rejectsMissingScheduledTimeWithoutChangingAppointment() {
        var appointment = approvedAppointment();
        appointment.setAppointmentTime(null);
        assertRejected(appointment, SCHEDULED_INSTANT, REASON, HttpStatus.CONFLICT);
    }

    @Test
    void usesColomboDateWhenUtcIsStillOnThePreviousDay() {
        var appointment = approvedAppointment();
        appointment.setAppointmentTime(LocalTime.of(0, 15));
        assertMarkedNotCompleted(appointment, Instant.parse("2026-11-30T18:50:00Z"));
    }

    @ParameterizedTest
    @EnumSource(value = AppointmentStatus.class, names = "APPROVED", mode = EnumSource.Mode.EXCLUDE)
    void rejectsNonApprovedStatusWithoutChangingAppointment(AppointmentStatus status) {
        var appointment = approvedAppointment();
        appointment.setStatus(status);
        assertRejected(appointment, SCHEDULED_INSTANT, REASON, HttpStatus.CONFLICT);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " \t ")
    void rejectsMissingOrBlankReasonWithoutChangingAppointment(String reason) {
        assertRejected(approvedAppointment(), SCHEDULED_INSTANT, reason, HttpStatus.BAD_REQUEST);
    }

    @Test
    void storesReasonTrimmedOfSurroundingSpacesAndTabs() {
        assertMarkedNotCompleted(approvedAppointment(), SCHEDULED_INSTANT, " \t" + REASON + "\t ", REASON);
    }

    @Test
    void acceptsReasonOfExactlyOneThousandJavaStringUnits() {
        String reason = "\uD83D\uDE97".repeat(500);
        assertMarkedNotCompleted(approvedAppointment(), SCHEDULED_INSTANT, reason, reason);
    }

    @Test
    void acceptsOverLimitRawInputWhenTrimmedReasonIsWithinLimit() {
        String reason = "A".repeat(1000);
        assertMarkedNotCompleted(approvedAppointment(), SCHEDULED_INSTANT, " \t" + reason + "\t ", reason);
    }

    @Test
    void rejectsNormalizedReasonOfOneThousandAndOneUnitsWithoutChangingAppointment() {
        String reason = "\uD83D\uDE97".repeat(500) + "A";
        assertRejected(approvedAppointment(), SCHEDULED_INSTANT, " \t" + reason + "\t ", HttpStatus.BAD_REQUEST);
    }

    private Appointment approvedAppointment() {
        var appointment = new Appointment();
        appointment.setStatus(AppointmentStatus.APPROVED);
        appointment.setConfirmedDate(CONFIRMED_DATE);
        appointment.setAppointmentTime(APPOINTMENT_TIME);
        appointment.setNotCompletedReason(ORIGINAL_REASON);
        appointment.setStaffNotes(ORIGINAL_NOTES);
        return appointment;
    }

    private AppointmentService serviceAt(Instant instant) {
        return new AppointmentService(appointments, customers, vehicles, auditLogs, Clock.fixed(instant, ZoneOffset.UTC));
    }

    private void assertMarkedNotCompleted(Appointment appointment, Instant now) {
        assertMarkedNotCompleted(appointment, now, REASON, REASON);
    }

    private void assertMarkedNotCompleted(Appointment appointment, Instant now, String input, String expectedReason) {
        when(appointments.findByIdForUpdate(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
        when(appointments.save(appointment)).thenReturn(appointment);

        var response = serviceAt(now).markNotCompleted(APPOINTMENT_ID, input, NOTES, ACTOR_ID);

        assertAll(
                () -> assertEquals(AppointmentStatus.NOT_COMPLETED, response.getStatus()),
                () -> assertEquals(expectedReason, response.getNotCompletedReason()),
                () -> assertEquals(expectedReason, appointment.getNotCompletedReason()),
                () -> assertEquals(NOTES, response.getStaffNotes()));
        verify(appointments).save(appointment);
    }

    private void assertRejected(Appointment appointment, Instant now, String reason, HttpStatus expectedStatus) {
        var originalStatus = appointment.getStatus();
        when(appointments.findByIdForUpdate(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));

        var error = assertThrows(ResponseStatusException.class,
                () -> serviceAt(now).markNotCompleted(APPOINTMENT_ID, reason, NOTES, ACTOR_ID));

        assertAll(
                () -> assertEquals(expectedStatus, error.getStatusCode()),
                () -> assertEquals(originalStatus, appointment.getStatus()),
                () -> assertEquals(ORIGINAL_REASON, appointment.getNotCompletedReason()),
                () -> assertEquals(ORIGINAL_NOTES, appointment.getStaffNotes()));
        verify(appointments).findByIdForUpdate(APPOINTMENT_ID);
        verifyNoMoreInteractions(appointments);
        verifyNoInteractions(auditLogs);
    }
}
