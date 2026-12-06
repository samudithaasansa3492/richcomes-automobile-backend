package com.richcomes.garage.service.service;

import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.appointment.service.AppointmentService;
import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter;
import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter.JobCompletionRequest;
import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.service.impl.ServiceJobServiceImpl;
import com.richcomes.garage.vehicle.service.VehicleService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceJobDetailsTest {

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
    private ServiceJobServiceImpl service;

    private ServiceJob job;
    private ServiceJobDTO dto;

    @BeforeEach
    void setUp() {

        job = new ServiceJob();

        job.setId(1L);
        job.setJobNo("JOB-0001");
        job.setCustomerId(12L);
        job.setVehicleId(25L);
        job.setStatus(ServiceJob.JobStatus.IN_PROGRESS);
        job.setMileageAtService(85000);

        job.setAssignedEmployeeId(
                UUID.fromString(
                        "550e8400-e29b-41d4-a716-446655440000"
                )
        );

        dto = new ServiceJobDTO();
        dto.setCustomerId(12L);
        dto.setVehicleId(25L);
    }

    private void mockSave() {

        when(repository.save(any(ServiceJob.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));
    }

    // TEST 01 - Save valid mileage
    @Test
    void createJob_validMileage() {

        dto.setMileageAtService(85000);

        mockSave();

        ServiceJobDTO result = service.createJob(dto);

        assertEquals(85000, result.getMileageAtService());
        assertEquals("PENDING", result.getStatus());

        verify(repository).save(any(ServiceJob.class));
    }

    // TEST 02 - Reject negative mileage
    @Test
    void createJob_negativeMileage() {

        dto.setMileageAtService(-100);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createJob(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJob.class));
    }

    // TEST 03 - Save completion notes
    @Test
    void createJob_validCompletionNotes() {

        dto.setCompletionNotes(
                "Engine oil replaced and brakes cleaned"
        );

        mockSave();

        ServiceJobDTO result = service.createJob(dto);

        assertEquals(
                "Engine oil replaced and brakes cleaned",
                result.getCompletionNotes()
        );
    }

    // TEST 04 - Reject blank completion notes
    @Test
    void createJob_emptyCompletionNotes() {

        dto.setCompletionNotes("   ");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createJob(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJob.class));
    }

    // TEST 05 - Update job mileage
    @Test
    void updateJob_validMileage() {

        dto.setMileageAtService(86000);

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(job));

        mockSave();

        ServiceJobDTO result = service.updateJob(1L, dto);

        assertEquals(86000, result.getMileageAtService());
        assertEquals(86000, job.getMileageAtService());
    }

    // TEST 06 - Update completion notes
    @Test
    void updateJob_completionNotes() {

        dto.setCompletionNotes(
                "  Oil filter replaced  "
        );

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(job));

        mockSave();

        ServiceJobDTO result = service.updateJob(1L, dto);

        assertEquals(
                "Oil filter replaced",
                result.getCompletionNotes()
        );
    }

    // TEST 07 - Prevent completed job modification
    @Test
    void updateJob_completedJob() {

        job.setStatus(ServiceJob.JobStatus.COMPLETED);
        dto.setMileageAtService(90000);

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(job));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.updateJob(1L, dto)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        assertEquals(85000, job.getMileageAtService());

        verify(repository, never())
                .save(any(ServiceJob.class));
    }

    // TEST 08 - Use job mileage in service history
    @Test
    void completeJob_usesJobMileage() {

        job.setMileageAtService(85000);

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(job));

        mockSave();

        service.updateJobStatus(
                1L,
                ServiceJob.JobStatus.COMPLETED
        );

        ArgumentCaptor<JobCompletionRequest> captor =
                ArgumentCaptor.forClass(
                        JobCompletionRequest.class
                );

        verify(historyAdapter)
                .createHistoryFromJobCompletion(
                        captor.capture()
                );

        JobCompletionRequest request = captor.getValue();

        assertEquals(85000, request.getOdometer());

        verifyNoInteractions(vehicleService);
    }

    // TEST 09 - Use completion notes in service history
    @Test
    void completeJob_usesCompletionNotes() {

        job.setCompletionNotes(
                "Engine oil replaced and brakes cleaned"
        );

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(job));

        mockSave();

        service.updateJobStatus(
                1L,
                ServiceJob.JobStatus.COMPLETED
        );

        ArgumentCaptor<JobCompletionRequest> captor =
                ArgumentCaptor.forClass(
                        JobCompletionRequest.class
                );

        verify(historyAdapter)
                .createHistoryFromJobCompletion(
                        captor.capture()
                );

        assertEquals(
                "Engine oil replaced and brakes cleaned",
                captor.getValue().getSummary()
        );
    }

    // TEST 10 - Reject excessive completion notes
    @Test
    void createJob_longCompletionNotes() {

        dto.setCompletionNotes("A".repeat(5001));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.createJob(dto)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verify(repository, never())
                .save(any(ServiceJob.class));
    }
}