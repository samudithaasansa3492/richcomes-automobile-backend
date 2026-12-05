package com.richcomes.garage.service.service;

import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.appointment.service.AppointmentService;
import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter;
import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.service.impl.ServiceJobServiceImpl;
import com.richcomes.garage.vehicle.service.VehicleService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceJobSearchTest {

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
    private Pageable pageable;

    @BeforeEach
    void setUp() {

        job = new ServiceJob();

        job.setId(1L);
        job.setJobNo("JOB-0001");
        job.setCustomerId(12L);
        job.setVehicleId(25L);
        job.setStatus(ServiceJob.JobStatus.PENDING);

        job.setAssignedEmployeeId(
                UUID.fromString(
                        "550e8400-e29b-41d4-a716-446655440000"
                )
        );

        pageable = PageRequest.of(0, 20);
    }

    private void mockSearch() {

        when(repository.findAll(
                any(Specification.class),
                eq(pageable)
        )).thenReturn(
                new PageImpl<>(List.of(job), pageable, 1)
        );
    }

    // TEST 01 - Search by job number
    @Test
    void searchJobs_byJobNumber() {

        mockSearch();

        Page<ServiceJobDTO> result = service.searchJobs(
                "JOB-0001",
                null,
                null,
                null,
                null,
                null,
                null,
                pageable
        );

        assertEquals(1L, result.getTotalElements());

        assertEquals(
                "JOB-0001",
                result.getContent().get(0).getJobNo()
        );

        verify(repository).findAll(
                any(Specification.class),
                eq(pageable)
        );
    }

    // TEST 02 - Search by vehicle number
    @Test
    void searchJobs_byVehicleNumber() {

        mockSearch();

        Page<ServiceJobDTO> result = service.searchJobs(
                null,
                "CAB-1234",
                null,
                null,
                null,
                null,
                null,
                pageable
        );

        assertEquals(1L, result.getTotalElements());
        assertEquals(25L,
                result.getContent().get(0).getVehicleId());
    }

    // TEST 03 - Search by customer
    @Test
    void searchJobs_byCustomer() {

        mockSearch();

        Page<ServiceJobDTO> result = service.searchJobs(
                null,
                null,
                12L,
                null,
                null,
                null,
                null,
                pageable
        );

        assertEquals(
                12L,
                result.getContent().get(0).getCustomerId()
        );
    }

    // TEST 04 - Search by technician
    @Test
    void searchJobs_byTechnician() {

        mockSearch();

        UUID technicianId = job.getAssignedEmployeeId();

        Page<ServiceJobDTO> result = service.searchJobs(
                null,
                null,
                null,
                technicianId,
                null,
                null,
                null,
                pageable
        );

        assertEquals(
                technicianId,
                result.getContent()
                        .get(0)
                        .getAssignedEmployeeId()
        );
    }

    // TEST 05 - Pending jobs
    @Test
    void searchJobs_pendingStatus() {

        mockSearch();

        Page<ServiceJobDTO> result = service.searchJobs(
                null,
                null,
                null,
                null,
                ServiceJob.JobStatus.PENDING,
                null,
                null,
                pageable
        );

        assertEquals(
                "PENDING",
                result.getContent().get(0).getStatus()
        );
    }

    // TEST 06 - Reject invalid date range
    @Test
    void searchJobs_invalidDateRange() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.searchJobs(
                        null,
                        null,
                        null,
                        null,
                        null,
                        LocalDate.of(2026, 12, 10),
                        LocalDate.of(2026, 12, 1),
                        pageable
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(repository);
    }

    // TEST 07 - Pagination
    @Test
    void searchJobs_pagination() {

        mockSearch();

        Page<ServiceJobDTO> result = service.searchJobs(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                pageable
        );

        assertEquals(0, result.getNumber());
        assertEquals(20, result.getSize());
        assertEquals(1L, result.getTotalElements());

        verify(repository).findAll(
                any(Specification.class),
                eq(pageable)
        );
    }

    // TEST 08 - Multiple search filters
    @Test
    void searchJobs_combinedFilters() {

        mockSearch();

        Page<ServiceJobDTO> result = service.searchJobs(
                "JOB-0001",
                "CAB-1234",
                12L,
                job.getAssignedEmployeeId(),
                ServiceJob.JobStatus.PENDING,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 6),
                pageable
        );

        assertEquals(1L, result.getTotalElements());

        assertEquals(
                "JOB-0001",
                result.getContent().get(0).getJobNo()
        );
    }

    // TEST 09 - Reject invalid customer ID
    @Test
    void searchJobs_invalidCustomerId() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.searchJobs(
                        null,
                        null,
                        -1L,
                        null,
                        null,
                        null,
                        null,
                        pageable
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(repository);
    }

    // TEST 10 - Reject excessive page size
    @Test
    void searchJobs_invalidPageSize() {

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.searchJobs(
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        PageRequest.of(0, 101)
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(repository);
    }
}