
package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.appointment.service.AppointmentService;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter;
import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter.JobCompletionRequest;
import com.richcomes.garage.history.dto.ServiceHistoryResponse;
import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.service.VehicleService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceJobServiceImplIntegrationTest {

    @Mock
    private ServiceJobRepository repository;

    @Mock
    private VehicleService vehicleService;

    @Mock
    private JobCompletionHistoryAdapter historyAdapter;

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private AppointmentService appointmentService;

    @InjectMocks
    private ServiceJobServiceImpl serviceJobService;

    private ServiceJob completedJob;
    private Vehicle testVehicle;

    // =====================================================
    // TEST SETUP
    // =====================================================

    @BeforeEach
    void setUp() {

        testVehicle = new Vehicle();

        ReflectionTestUtils.setField(
                testVehicle, "id", 10L
        );

        ReflectionTestUtils.setField(
                testVehicle, "currentMileage", 50000.0
        );

        completedJob = new ServiceJob();

        completedJob.setId(100L);
        completedJob.setJobNo("JOB-0001");
        completedJob.setVehicleId(10L);
        completedJob.setCustomerId(1L);

        completedJob.setAssignedEmployeeId(
                UUID.fromString(
                        "550e8400-e29b-41d4-a716-446655440000"
                )
        );

        completedJob.setStatus(
                ServiceJob.JobStatus.COMPLETED
        );

        completedJob.setJobDate(
                LocalDateTime.of(2024, 1, 15, 9, 0)
        );

        completedJob.setActualCompletionDate(
                LocalDateTime.of(2024, 1, 15, 17, 0)
        );

        completedJob.setComplaintDescription(
                "Oil change and filter replacement"
        );

        completedJob.setNotes(
                "Customer requested synthetic oil"
        );
    }

    private void mockSave() {

        when(repository.save(any(ServiceJob.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));
    }

    // =====================================================
    // EXISTING APPOINTMENT AND JOB CARD REGRESSION TESTS
    // =====================================================

    // TEST 01

    @Test
    void createJob_linksApprovedAppointment() {

        ServiceJobDTO request = new ServiceJobDTO();

        request.setAppointmentId(20L);

        Appointment appointment = new Appointment();

        appointment.setStatus(
                AppointmentStatus.APPROVED
        );

        when(appointmentRepository.findByIdForUpdate(20L))
                .thenReturn(Optional.of(appointment));

        mockSave();

        ServiceJobDTO result =
                serviceJobService.createJob(request);

        assertEquals(
                20L,
                result.getAppointmentId()
        );

        assertEquals(
                "PENDING",
                result.getStatus()
        );
    }

    // TEST 02

    @Test
    void createJob_rejectsAnAppointmentWithAnExistingJobCard() {

        ServiceJobDTO request = new ServiceJobDTO();

        request.setAppointmentId(20L);

        when(appointmentRepository.findByIdForUpdate(20L))
                .thenReturn(Optional.of(new Appointment()));

        when(repository.existsByAppointmentId(20L))
                .thenReturn(true);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> serviceJobService.createJob(request)
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJob.class));
    }

    // TEST 03 - Deferred integration requirement

    @Disabled("Pending approved appointment completion integration")
    @Test
    void updateJobStatus_completesLinkedAppointmentWithExistingNotes() {

        completedJob.setAppointmentId(20L);

        completedJob.setStatus(
                ServiceJob.JobStatus.IN_PROGRESS
        );

        completedJob.setMileageAtService(50000);

        Appointment appointment = new Appointment();

        appointment.setStatus(
                AppointmentStatus.APPROVED
        );

        appointment.setStaffNotes(
                "Keep these notes"
        );

        when(repository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(completedJob));

        when(appointmentRepository.findByIdForUpdate(20L))
                .thenReturn(Optional.of(appointment));

        mockSave();

        ServiceJobDTO result =
                serviceJobService.updateJobStatus(
                        100L,
                        ServiceJob.JobStatus.COMPLETED
                );

        assertEquals(
                "COMPLETED",
                result.getStatus()
        );

        verify(appointmentService)
                .completeAppointment(
                        20L,
                        "Keep these notes"
                );

        verify(historyAdapter)
                .createHistoryFromJobCompletion(any());
    }

    // TEST 04

    @Test
    void createJob_rejectsPendingAppointment() {

        ServiceJobDTO request = new ServiceJobDTO();

        request.setAppointmentId(20L);

        Appointment appointment = new Appointment();

        appointment.setStatus(
                AppointmentStatus.PENDING
        );

        when(appointmentRepository.findByIdForUpdate(20L))
                .thenReturn(Optional.of(appointment));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> serviceJobService.createJob(request)
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJob.class));
    }

    // TEST 05

    @Test
    void createJob_preservesWalkInWithoutAnAppointment() {

        ServiceJobDTO request = new ServiceJobDTO();

        request.setCustomerId(1L);
        request.setVehicleId(10L);

        mockSave();

        ServiceJobDTO result =
                serviceJobService.createJob(request);

        assertNull(
                result.getAppointmentId()
        );

        assertEquals(
                1L,
                result.getCustomerId()
        );

        assertEquals(
                10L,
                result.getVehicleId()
        );

        verifyNoInteractions(
                appointmentRepository,
                appointmentService
        );
    }

    // TEST 06

    @Test
    void createJob_rejectsVehicleThatDoesNotMatchAppointment() {

        ServiceJobDTO request = new ServiceJobDTO();

        request.setAppointmentId(20L);
        request.setVehicleId(11L);

        Appointment appointment = new Appointment();

        appointment.setStatus(
                AppointmentStatus.APPROVED
        );

        appointment.setVehicle(testVehicle);

        when(appointmentRepository.findByIdForUpdate(20L))
                .thenReturn(Optional.of(appointment));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> serviceJobService.createJob(request)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJob.class));
    }

    // TEST 07

    @Test
    void createJob_rejectsCustomerThatDoesNotMatchAppointment() {

        ServiceJobDTO request = new ServiceJobDTO();

        request.setAppointmentId(20L);
        request.setCustomerId(2L);

        Customer customer = new Customer();

        ReflectionTestUtils.setField(
                customer,
                "id",
                1L
        );

        Appointment appointment = new Appointment();

        appointment.setStatus(
                AppointmentStatus.APPROVED
        );

        appointment.setCustomer(customer);

        when(appointmentRepository.findByIdForUpdate(20L))
                .thenReturn(Optional.of(appointment));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> serviceJobService.createJob(request)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJob.class));
    }

    // TEST 08 - Deferred legacy replay contract

    @Disabled("Legacy replay contract pending lifecycle approval")
    @Test
    void updateJobStatus_doesNotRepeatCompletionForAlreadyCompletedLinkedJob() {

        completedJob.setAppointmentId(20L);

        Appointment appointment = new Appointment();

        appointment.setStatus(
                AppointmentStatus.DONE
        );

        when(repository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(completedJob));

        when(appointmentRepository.findByIdForUpdate(20L))
                .thenReturn(Optional.of(appointment));

        ServiceJobDTO result =
                serviceJobService.updateJobStatus(
                        100L,
                        ServiceJob.JobStatus.COMPLETED
                );

        assertEquals(
                "COMPLETED",
                result.getStatus()
        );

        verifyNoInteractions(
                appointmentService,
                historyAdapter
        );

        verify(repository, never())
                .save(any(ServiceJob.class));
    }

    // TEST 09 - Deferred legacy history integration

    @Disabled("Pending authenticated history integration and authoritative snapshots")
    @Test
    void updateJobStatus_toCompleted_createsServiceHistory() {

        completedJob.setStatus(
                ServiceJob.JobStatus.IN_PROGRESS
        );

        when(repository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(completedJob));

        when(vehicleService.getVehicleEntityById(10L))
                .thenReturn(testVehicle);

        when(historyAdapter.createHistoryFromJobCompletion(
                any(JobCompletionRequest.class)))
                .thenReturn(new ServiceHistoryResponse());

        mockSave();

        ServiceJobDTO result =
                serviceJobService.updateJobStatus(
                        100L,
                        ServiceJob.JobStatus.COMPLETED
                );

        assertEquals(
                "COMPLETED",
                result.getStatus()
        );

        assertNotNull(
                result.getActualCompletionDate()
        );

        assertEquals(
                50000,
                result.getMileageAtService()
        );

        ArgumentCaptor<JobCompletionRequest> captor =
                ArgumentCaptor.forClass(
                        JobCompletionRequest.class
                );

        verify(historyAdapter)
                .createHistoryFromJobCompletion(
                        captor.capture()
                );

        JobCompletionRequest request =
                captor.getValue();

        assertEquals(
                100L,
                request.getJobId()
        );

        assertEquals(
                10L,
                request.getVehicleId()
        );

        assertEquals(
                UUID.fromString(
                        "550e8400-e29b-41d4-a716-446655440000"
                ),
                request.getTechnicianId()
        );

        assertEquals(
                "Job completed: Oil change and filter replacement",
                request.getSummary()
        );

        assertEquals(
                50000,
                request.getOdometer()
        );

        assertNotNull(
                request.getServiceDate()
        );

        // Historical placeholder expectation.
        // Not valid for final financial acceptance.

        assertEquals(
                BigDecimal.ZERO,
                request.getTotalCost()
        );
    }

    // TEST 10 - Deferred financial closure

    @Disabled("Pending approved billing and financial closure integration")
    @Test
    void updateJobStatus_toClosed_createsServiceHistory() {

        when(repository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(completedJob));

        when(vehicleService.getVehicleEntityById(10L))
                .thenReturn(testVehicle);

        when(historyAdapter.createHistoryFromJobCompletion(
                any(JobCompletionRequest.class)))
                .thenReturn(new ServiceHistoryResponse());

        mockSave();

        ServiceJobDTO result =
                serviceJobService.updateJobStatus(
                        100L,
                        ServiceJob.JobStatus.CLOSED
                );

        assertEquals(
                "CLOSED",
                result.getStatus()
        );

        verify(historyAdapter)
                .createHistoryFromJobCompletion(
                        any(JobCompletionRequest.class)
                );
    }

    // TEST 11 - Allowed lifecycle transition

    @Test
    void updateJobStatus_toInProgress_doesNotCreateHistory() {

        completedJob.setStatus(
                ServiceJob.JobStatus.PENDING
        );

        when(repository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(completedJob));

        mockSave();

        ServiceJobDTO result =
                serviceJobService.updateJobStatus(
                        100L,
                        ServiceJob.JobStatus.IN_PROGRESS
                );

        assertEquals(
                "IN_PROGRESS",
                result.getStatus()
        );

        verify(historyAdapter, never())
                .createHistoryFromJobCompletion(any());
    }

    // TEST 12 - Deferred cancellation compensation

    @Disabled("Pending inventory cancellation compensation")
    @Test
    void updateJobStatus_toCancelled_doesNotCreateHistory() {

        completedJob.setStatus(
                ServiceJob.JobStatus.IN_PROGRESS
        );

        when(repository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(completedJob));

        mockSave();

        ServiceJobDTO result =
                serviceJobService.updateJobStatus(
                        100L,
                        ServiceJob.JobStatus.CANCELLED
                );

        assertEquals(
                "CANCELLED",
                result.getStatus()
        );

        verify(historyAdapter, never())
                .createHistoryFromJobCompletion(any());
    }

    // TEST 13 - Historical failure swallowing behavior
    // Must be replaced with atomic rollback verification
    // before final integration acceptance.

    @Disabled("Legacy failure swallowing is not an acceptance requirement; replace with atomic rollback test")
    @Test
    void updateJobStatus_withHistoryAdapterFailure_logsErrorAndContinues() {

        completedJob.setStatus(
                ServiceJob.JobStatus.IN_PROGRESS
        );

        when(repository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(completedJob));

        when(vehicleService.getVehicleEntityById(10L))
                .thenReturn(testVehicle);

        when(historyAdapter.createHistoryFromJobCompletion(
                any(JobCompletionRequest.class)))
                .thenThrow(
                        new IllegalArgumentException(
                                "Invalid odometer"
                        )
                );

        mockSave();

        ServiceJobDTO result =
                serviceJobService.updateJobStatus(
                        100L,
                        ServiceJob.JobStatus.COMPLETED
                );

        assertEquals(
                "COMPLETED",
                result.getStatus()
        );
    }

    // TEST 14 - Deferred mileage validation

    @Disabled("Mileage validation currently unreachable behind completion gate")
    @Test
    void updateJobStatus_withoutMileage_rejectsCompletion() {

        completedJob.setStatus(
                ServiceJob.JobStatus.IN_PROGRESS
        );

        completedJob.setMileageAtService(null);

        Vehicle vehicleNoMileage = new Vehicle();

        vehicleNoMileage.setCurrentMileage(null);

        when(repository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(completedJob));

        when(vehicleService.getVehicleEntityById(10L))
                .thenReturn(vehicleNoMileage);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> serviceJobService.updateJobStatus(
                                100L,
                                ServiceJob.JobStatus.COMPLETED
                        )
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        assertEquals(
                ServiceJob.JobStatus.IN_PROGRESS,
                completedJob.getStatus()
        );

        verify(repository, never())
                .save(any(ServiceJob.class));

        verifyNoInteractions(
                historyAdapter,
                appointmentService
        );
    }

    // =====================================================
    // MEMBER03 - MILESTONE 01 LIFECYCLE PROTECTION
    //
    // These tests verify temporary safety gates.
    // They are not final lifecycle integration acceptance.
    // =====================================================

    private void assertBlockedTransition(
            ServiceJob.JobStatus from,
            ServiceJob.JobStatus to,
            HttpStatus expected,
            String reason) {

        completedJob.setStatus(from);

        LocalDateTime before =
                completedJob.getActualCompletionDate();

        when(repository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(completedJob));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> serviceJobService.updateJobStatus(
                                100L,
                                to
                        )
                );

        assertEquals(
                expected,
                exception.getStatusCode()
        );

        assertNotNull(
                exception.getReason()
        );

        assertTrue(
                exception.getReason().contains(reason)
        );

        assertEquals(
                from,
                completedJob.getStatus()
        );

        assertEquals(
                before,
                completedJob.getActualCompletionDate()
        );

        verify(repository)
                .findByIdForUpdate(100L);

        verify(repository, never())
                .save(any(ServiceJob.class));

        verifyNoInteractions(
                appointmentRepository,
                appointmentService,
                historyAdapter,
                vehicleService
        );
    }

    // TEST 15 - Reject skipping IN_PROGRESS

    @Test
    void rejects_pendingToCompleted() {

        assertBlockedTransition(
                ServiceJob.JobStatus.PENDING,
                ServiceJob.JobStatus.COMPLETED,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 16 - Reject backward transition

    @Test
    void rejects_inProgressToPending() {

        assertBlockedTransition(
                ServiceJob.JobStatus.IN_PROGRESS,
                ServiceJob.JobStatus.PENDING,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 17 - Reject reopening completed Job Card

    @Test
    void rejects_completedToInProgress() {

        assertBlockedTransition(
                ServiceJob.JobStatus.COMPLETED,
                ServiceJob.JobStatus.IN_PROGRESS,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 18 - Reject unauthorized financial closure

    @Test
    void rejects_completedToClosed() {

        assertBlockedTransition(
                ServiceJob.JobStatus.COMPLETED,
                ServiceJob.JobStatus.CLOSED,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 19 - Reject reopening closed Job Card

    @Test
    void rejects_closedToInProgress() {

        assertBlockedTransition(
                ServiceJob.JobStatus.CLOSED,
                ServiceJob.JobStatus.IN_PROGRESS,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 20 - Reject reopening cancelled Job Card

    @Test
    void rejects_cancelledToPending() {

        assertBlockedTransition(
                ServiceJob.JobStatus.CANCELLED,
                ServiceJob.JobStatus.PENDING,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 21 - Reject duplicate completion

    @Test
    void rejects_duplicateCompletion() {

        assertBlockedTransition(
                ServiceJob.JobStatus.COMPLETED,
                ServiceJob.JobStatus.COMPLETED,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 22 - Reject in-progress cancellation

    @Test
    void rejects_inProgressToCancelled() {

        assertBlockedTransition(
                ServiceJob.JobStatus.IN_PROGRESS,
                ServiceJob.JobStatus.CANCELLED,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 23 - Reject pending cancellation

    @Test
    void rejects_pendingToCancelled() {

        assertBlockedTransition(
                ServiceJob.JobStatus.PENDING,
                ServiceJob.JobStatus.CANCELLED,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 24 - Reject duplicate in-progress transition

    @Test
    void rejects_duplicateInProgress() {

        assertBlockedTransition(
                ServiceJob.JobStatus.IN_PROGRESS,
                ServiceJob.JobStatus.IN_PROGRESS,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 25 - Reject direct closure

    @Test
    void rejects_pendingToClosed() {

        assertBlockedTransition(
                ServiceJob.JobStatus.PENDING,
                ServiceJob.JobStatus.CLOSED,
                HttpStatus.CONFLICT,
                "Invalid Job Card status transition"
        );
    }

    // TEST 26 - Reject missing requested status

    @Test
    void rejectsNullTargetStatus() {

        assertBlockedTransition(
                ServiceJob.JobStatus.PENDING,
                null,
                HttpStatus.BAD_REQUEST,
                "Job Card status is required"
        );
    }

    // TEST 27 - Block walk-in completion
    // until approved History integration is available.

    @Test
    void blocksWalkInCompletionBeforeHistory() {

        assertBlockedTransition(
                ServiceJob.JobStatus.IN_PROGRESS,
                ServiceJob.JobStatus.COMPLETED,
                HttpStatus.CONFLICT,
                "Job Card completion is pending integration approval"
        );
    }

    // TEST 28 - Block linked completion before
    // Appointment or History side effects.

    @Test
    void blocksLinkedCompletionBeforeAppointmentOrHistory() {

        completedJob.setAppointmentId(20L);

        assertBlockedTransition(
                ServiceJob.JobStatus.IN_PROGRESS,
                ServiceJob.JobStatus.COMPLETED,
                HttpStatus.CONFLICT,
                "Job Card completion is pending integration approval"
        );
    }

    // =====================================================
    // JOB CARD DELETION PROTECTION
    // =====================================================

    private void assertBlockedDeletion(
            ServiceJob.JobStatus status,
            Long appointmentId,
            String reason) {

        completedJob.setStatus(status);

        completedJob.setAppointmentId(
                appointmentId
        );

        when(repository.findByIdForUpdate(100L))
                .thenReturn(Optional.of(completedJob));

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> serviceJobService.deleteJob(100L)
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        if (reason != null) {

            assertNotNull(
                    exception.getReason()
            );

            assertTrue(
                    exception.getReason().contains(reason)
            );
        }

        verify(repository)
                .findByIdForUpdate(100L);

        verify(repository, never())
                .delete(any(ServiceJob.class));

        verify(repository, never())
                .deleteById(anyLong());

        verifyNoInteractions(
                appointmentRepository,
                appointmentService,
                historyAdapter,
                vehicleService
        );
    }

    // TEST 29 - Protect completed Job Cards

    @Test
    void rejectsDeletion_completed() {

        assertBlockedDeletion(
                ServiceJob.JobStatus.COMPLETED,
                null,
                "Only pending Job Cards can be deleted"
        );
    }

    // TEST 30 - Protect closed Job Cards

    @Test
    void rejectsDeletion_closed() {

        assertBlockedDeletion(
                ServiceJob.JobStatus.CLOSED,
                null,
                "Only pending Job Cards can be deleted"
        );
    }

    // TEST 31 - Protect cancelled Job Cards

    @Test
    void rejectsDeletion_cancelled() {

        assertBlockedDeletion(
                ServiceJob.JobStatus.CANCELLED,
                null,
                "Only pending Job Cards can be deleted"
        );
    }

    // TEST 32 - Protect appointment-linked Job Cards

    @Test
    void rejectsDeletion_linkedPending() {

        assertBlockedDeletion(
                ServiceJob.JobStatus.PENDING,
                20L,
                null
        );
    }

    // TEST 33 - Block pending walk-in deletion
    // until Inventory compensation is validated.

    @Test
    void rejectsDeletion_walkInPending() {

        assertBlockedDeletion(
                ServiceJob.JobStatus.PENDING,
                null,
                "Job Card deletion is pending Inventory validation"
        );
    }
}
