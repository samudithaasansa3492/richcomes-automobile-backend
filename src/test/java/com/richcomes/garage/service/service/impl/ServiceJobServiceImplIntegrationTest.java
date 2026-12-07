package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter;
import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter.JobCompletionRequest;
import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.service.ServiceJobPartService;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.service.VehicleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.UUID;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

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
    private ServiceJobPartService jobPartService;

    @InjectMocks
    private ServiceJobServiceImpl serviceJobService;

    private ServiceJob job;
    private Vehicle testVehicle;

    @BeforeEach
    void setUp() {
        // Create test vehicle
        testVehicle = new Vehicle();
        ReflectionTestUtils.setField(testVehicle, "id", 10L);
        ReflectionTestUtils.setField(testVehicle, "currentMileage", 50000.0);

        // Create an active job
        job = new ServiceJob();
        ReflectionTestUtils.setField(job, "id", 100L);
        ReflectionTestUtils.setField(job, "jobNo", "JOB-0001");
        ReflectionTestUtils.setField(job, "vehicleId", 10L);
        ReflectionTestUtils.setField(job, "customerId", 1L);
        ReflectionTestUtils.setField(job, "assignedEmployeeId",UUID.fromString("550e8400-e29b-41d4-a716-446655440000"));
        ReflectionTestUtils.setField(job, "status", ServiceJob.JobStatus.IN_PROGRESS);
        ReflectionTestUtils.setField(job, "jobDate", LocalDateTime.of(2024, 1, 15, 9, 0));
        ReflectionTestUtils.setField(job, "complaintDescription", "Oil change and filter replacement");
        ReflectionTestUtils.setField(job, "notes", "Customer requested synthetic oil");
    }

    @Test
    void updateJobStatus_toCompleted_createsServiceHistory() {
        // Given
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        when(repository.save(any(ServiceJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(vehicleService.getVehicleEntityById(10L)).thenReturn(testVehicle);
        when(historyAdapter.createHistoryFromJobCompletion(any(JobCompletionRequest.class)))
                .thenReturn(new com.richcomes.garage.history.dto.ServiceHistoryResponse());

        // When
        ServiceJobDTO result = serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.COMPLETED);

        // Then
        assertEquals(ServiceJob.JobStatus.COMPLETED.name(), result.getStatus());
        assertNotNull(result.getActualCompletionDate());

        // Verify history adapter was called with correct data
        ArgumentCaptor<JobCompletionRequest> captor = ArgumentCaptor.forClass(JobCompletionRequest.class);
        InOrder order = inOrder(repository, jobPartService, historyAdapter);
        order.verify(repository).findLockedById(100L);
        order.verify(jobPartService).validateStockFinalization(100L);
        order.verify(repository).save(job);
        order.verify(historyAdapter).createHistoryFromJobCompletion(captor.capture());

        JobCompletionRequest request = captor.getValue();
        assertEquals(100L, request.getJobId());
        assertEquals(10L, request.getVehicleId());
        assertEquals(UUID.fromString("550e8400-e29b-41d4-a716-446655440000"),request.getTechnicianId());
        assertEquals("Job completed: Oil change and filter replacement", request.getSummary());
        assertEquals(50000, request.getOdometer());
        assertNotNull(request.getServiceDate());
        assertEquals(BigDecimal.ZERO, request.getTotalCost());
    }

    @Test
    void updateJobStatus_toClosed_createsServiceHistory() {
        // Existing behavior only; Member01 policy requires a separate fix.
        job.setStatus(ServiceJob.JobStatus.COMPLETED);
        job.setActualCompletionDate(LocalDateTime.of(2024, 1, 15, 17, 0));
        // Given
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        when(repository.save(any(ServiceJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(vehicleService.getVehicleEntityById(10L)).thenReturn(testVehicle);
        when(historyAdapter.createHistoryFromJobCompletion(any(JobCompletionRequest.class)))
                .thenReturn(new com.richcomes.garage.history.dto.ServiceHistoryResponse());

        // When
        ServiceJobDTO result = serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.CLOSED);

        // Then
        assertEquals(ServiceJob.JobStatus.CLOSED.name(), result.getStatus());
        verify(historyAdapter).createHistoryFromJobCompletion(any(JobCompletionRequest.class));
        verifyNoInteractions(jobPartService);
    }

    @Test
    void updateJobStatus_toInProgress_doesNotCreateHistory() {
        // Given
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        when(repository.save(any(ServiceJob.class))).thenAnswer(inv -> inv.getArgument(0));

        // When
        ServiceJobDTO result = serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.IN_PROGRESS);

        // Then
        assertEquals(ServiceJob.JobStatus.IN_PROGRESS.name(), result.getStatus());
        verify(historyAdapter, never()).createHistoryFromJobCompletion(any());
        verifyNoInteractions(jobPartService);
    }

    @Test
    void updateJobStatus_toCancelled_doesNotCreateHistory() {
        // Given
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        when(repository.save(any(ServiceJob.class))).thenAnswer(inv -> inv.getArgument(0));

        // When
        ServiceJobDTO result = serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.CANCELLED);

        // Then
        assertEquals(ServiceJob.JobStatus.CANCELLED.name(), result.getStatus());
        verify(historyAdapter, never()).createHistoryFromJobCompletion(any());
        verifyNoInteractions(jobPartService);
    }

    @Test
    void updateJobStatus_withHistoryAdapterFailure_logsErrorAndContinues() {
        // Characterizes existing behavior, NOT the proposed rollback policy.
        // Given
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        when(repository.save(any(ServiceJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(vehicleService.getVehicleEntityById(10L)).thenReturn(testVehicle);
        when(historyAdapter.createHistoryFromJobCompletion(any(JobCompletionRequest.class)))
                .thenThrow(new IllegalArgumentException("Invalid odometer"));

        // When
        ServiceJobDTO result = serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.COMPLETED);

        // Then - job status change succeeds even if history creation fails
        assertEquals(ServiceJob.JobStatus.COMPLETED.name(), result.getStatus());
    }

    @Test
    void updateJobStatus_toCompleted_withoutVehicleMileage_usesZeroOdometer() {
        // Given
        Vehicle vehicleNoMileage = new Vehicle();
        ReflectionTestUtils.setField(vehicleNoMileage, "id", 10L);
        ReflectionTestUtils.setField(vehicleNoMileage, "currentMileage", null);

        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        when(repository.save(any(ServiceJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(vehicleService.getVehicleEntityById(10L)).thenReturn(vehicleNoMileage);
        when(historyAdapter.createHistoryFromJobCompletion(any(JobCompletionRequest.class)))
                .thenReturn(new com.richcomes.garage.history.dto.ServiceHistoryResponse());

        // When
        ServiceJobDTO result = serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.COMPLETED);

        // Then
        assertEquals(ServiceJob.JobStatus.COMPLETED.name(), result.getStatus());
        ArgumentCaptor<JobCompletionRequest> captor = ArgumentCaptor.forClass(JobCompletionRequest.class);
        verify(historyAdapter).createHistoryFromJobCompletion(captor.capture());
        assertEquals(0, captor.getValue().getOdometer());
    }
    @Test
    void updateJobStatus_whenStockFinalizationFails_doesNotCompleteJob() {
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Invalid stock deduction"))
                .when(jobPartService).validateStockFinalization(100L);

        ResponseStatusException failure = assertThrows(ResponseStatusException.class,
                () -> serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.COMPLETED));

        assertEquals(409, failure.getStatusCode().value());
        assertEquals(ServiceJob.JobStatus.IN_PROGRESS, job.getStatus());
        assertNull(job.getActualCompletionDate());
        verify(jobPartService).validateStockFinalization(100L);
        verify(repository, never()).save(any(ServiceJob.class));
        verifyNoInteractions(historyAdapter, vehicleService);
    }
}
