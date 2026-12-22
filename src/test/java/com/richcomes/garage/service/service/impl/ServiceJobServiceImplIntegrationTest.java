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

    @Mock private com.richcomes.garage.appointment.repository.AppointmentRepository appointmentRepository;
    @Mock private com.richcomes.garage.employee.repository.EmployeeRepository employeeRepository;
    @Mock private com.richcomes.garage.service.repository.ServiceJobItemRepository jobItems;
    @Mock private com.richcomes.garage.service.repository.ServiceJobPartRepository jobParts;
    @Mock private com.richcomes.garage.billing.service.PaymentService payments;
    @Mock private com.richcomes.garage.audit.service.AuditLogService auditLog;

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

    @org.junit.jupiter.api.AfterEach
    void clearAuthentication() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    private void authenticate() {
        var principal = new com.richcomes.garage.auth.security.AccountPrincipal(1L, null, "synthetic",
                java.util.Set.of("OWNER"), java.util.Set.of("service:update"));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal, null, java.util.List.of()));
    }

    private void stubTechnician() {
        var tech = new com.richcomes.garage.employee.entity.Employee();
        tech.setActive(true);
        tech.setPosition(com.richcomes.garage.employee.entity.EmployeePosition.TECHNICIAN);
        when(employeeRepository.findById(job.getAssignedEmployeeId())).thenReturn(Optional.of(tech));
    }

    @Test
    void createJob_usesRegisteredOwnerAndIgnoresClientLifecycleFields() {
        var customer = new com.richcomes.garage.customer.entity.Customer();
        ReflectionTestUtils.setField(customer, "id", 1L);
        customer.setStatus(com.richcomes.garage.customer.enums.CustomerStatus.ACTIVE);
        testVehicle.setCustomer(customer);
        testVehicle.setStatus(com.richcomes.garage.vehicle.enums.VehicleStatus.ACTIVE);
        var input = new ServiceJobDTO();
        input.setVehicleId(10L);
        input.setJobNo("CLIENT-NUMBER");
        input.setStatus("CLOSED");
        input.setActualCompletionDate(LocalDateTime.of(2024, 1, 1, 0, 0));
        input.setJobDate(LocalDateTime.of(2024, 1, 1, 0, 0));
        when(vehicleService.getVehicleEntityById(10L)).thenReturn(testVehicle);
        when(repository.allocateJobNumber()).thenReturn(1L);
        when(repository.save(any(ServiceJob.class))).thenAnswer(inv -> inv.getArgument(0));

        var result = serviceJobService.createJob(input);

        assertEquals(1L, result.getCustomerId());
        assertEquals("JOB-0001", result.getJobNo());
        assertEquals("PENDING", result.getStatus());
        assertNull(result.getActualCompletionDate());
        assertNotEquals(input.getJobDate(), result.getJobDate());
    }

    @Test
    void createJob_rejectsClientIdBeforeReadingOrWriting() {
        var input = new ServiceJobDTO();
        input.setId(100L);
        input.setVehicleId(10L);
        var failure = assertThrows(ResponseStatusException.class,
                () -> serviceJobService.createJob(input));
        assertEquals(400, failure.getStatusCode().value());
        verifyNoInteractions(repository, vehicleService, historyAdapter, jobPartService);
    }

    @Test
    void updateJob_rejectsTerminalJobUnderParentLock() {
        job.setStatus(ServiceJob.JobStatus.CLOSED);
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        var failure = assertThrows(ResponseStatusException.class,
                () -> serviceJobService.updateJob(100L, new ServiceJobDTO()));
        assertEquals(409, failure.getStatusCode().value());
        verify(repository, never()).save(any());
    }

    @Test
    void updateJob_updatesActiveJobUnderParentLock() {
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        when(repository.save(job)).thenReturn(job);
        var input = new ServiceJobDTO();
        input.setNotes("Updated synthetic notes");
        assertEquals("Updated synthetic notes", serviceJobService.updateJob(100L, input).getNotes());
        verify(repository).findLockedById(100L);
    }

    @Test
    void approvedAppointmentCreatesExactlyOneLinkedJob() {
        var customer = new com.richcomes.garage.customer.entity.Customer();
        ReflectionTestUtils.setField(customer, "id", 1L);
        customer.setStatus(com.richcomes.garage.customer.enums.CustomerStatus.ACTIVE);
        testVehicle.setCustomer(customer);
        var appointment = new com.richcomes.garage.appointment.entity.Appointment();
        appointment.setCustomer(customer);
        appointment.setVehicle(testVehicle);
        appointment.setStatus(com.richcomes.garage.appointment.enums.AppointmentStatus.APPROVED);
        var input = new ServiceJobDTO();
        input.setAppointmentId(42L);
        when(appointmentRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(appointment));
        when(repository.existsByAppointmentId(42L)).thenReturn(false, true);
        when(vehicleService.getVehicleEntityById(10L)).thenReturn(testVehicle);
        when(repository.allocateJobNumber()).thenReturn(9L);
        when(repository.save(any(ServiceJob.class))).thenAnswer(inv -> inv.getArgument(0));
        var result = serviceJobService.createJob(input);
        assertEquals(42L, result.getAppointmentId());
        assertEquals(1L, result.getCustomerId());
        assertEquals(10L, result.getVehicleId());
        assertEquals("JOB-0009", result.getJobNo());
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> serviceJobService.createJob(input)).getStatusCode().value());
        verify(repository, times(1)).save(any());
    }

    private void stubCompletion() {
        authenticate();
        stubTechnician();
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        var customer = new com.richcomes.garage.customer.entity.Customer();
        ReflectionTestUtils.setField(customer, "id", 1L);
        testVehicle.setCustomer(customer);
        when(vehicleService.getVehicleEntityById(10L)).thenReturn(testVehicle);
        var item = new com.richcomes.garage.service.entity.ServiceJobItem();
        item.setServiceDescriptionSnapshot("Oil service labour");
        item.setLabourHours(2.0);
        item.setLabourRate(new BigDecimal("1500.00"));
        item.setTotalAmount(new BigDecimal("3000.00"));
        when(jobItems.findByServiceJobId(100L)).thenReturn(java.util.List.of(item));
        when(jobParts.findByServiceJobId(100L)).thenReturn(java.util.List.of());
    }

    @Test
    void updateJobStatus_toCompleted_createsServiceHistory() {
        stubCompletion();
        var result = serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.COMPLETED);
        assertEquals("COMPLETED", result.getStatus());
        var captor = ArgumentCaptor.forClass(JobCompletionRequest.class);
        InOrder order = inOrder(repository, jobPartService, historyAdapter);
        order.verify(repository).findLockedById(100L);
        order.verify(jobPartService).validateStockFinalization(100L);
        order.verify(repository).save(job);
        order.verify(historyAdapter).createHistoryFromAuthenticatedJobCompletion(captor.capture(), any());
        assertEquals(100L, captor.getValue().getJobId());
        assertEquals(10L, captor.getValue().getVehicleId());
        assertEquals(50000, captor.getValue().getOdometer());
        assertEquals(new BigDecimal("3000.00"), captor.getValue().getTotalCost());
        assertNotNull(captor.getValue().getServiceDate());
        assertEquals(job.getAssignedEmployeeId(), captor.getValue().getTechnicianId());
    }

    @Test
    void repeatedCompletedDoesNotWriteHistoryAgain() {
        job.setStatus(ServiceJob.JobStatus.COMPLETED);
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        assertEquals("COMPLETED", serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.COMPLETED).getStatus());
        verifyNoInteractions(historyAdapter, jobPartService, auditLog);
    }

    @Test
    void closureRequiresFullyPaidInvoiceAndDoesNotDuplicateHistory() {
        authenticate();
        job.setStatus(ServiceJob.JobStatus.COMPLETED);
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        when(payments.hasFullyPaidInvoiceForJob(100L)).thenReturn(false, true);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.CLOSED)).getStatusCode().value());
        assertEquals("CLOSED", serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.CLOSED).getStatus());
        verifyNoInteractions(historyAdapter, jobPartService);
    }

    @Test
    void updateJobStatus_toInProgress_doesNotCreateHistory() {
        authenticate();
        stubTechnician();
        job.setStatus(ServiceJob.JobStatus.PENDING);
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        assertEquals("IN_PROGRESS", serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.IN_PROGRESS).getStatus());
        verifyNoInteractions(historyAdapter, jobPartService);
    }

    @Test
    void updateJobStatus_toCancelled_doesNotCreateHistory() {
        authenticate();
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        assertEquals("CANCELLED", serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.CANCELLED).getStatus());
        verifyNoInteractions(historyAdapter, jobPartService);
    }

    @Test
    void updateJobStatus_withHistoryAdapterFailure_propagatesForTransactionRollback() {
        stubCompletion();
        when(historyAdapter.createHistoryFromAuthenticatedJobCompletion(any(), any()))
                .thenThrow(new IllegalArgumentException("Invalid odometer"));
        assertThrows(IllegalArgumentException.class,
                () -> serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.COMPLETED));
        // Real PostgreSQL rollback requires separate transaction integration test.
        verifyNoInteractions(auditLog);
    }

    @Test
    void updateJobStatus_toCompleted_withoutVehicleMileage_rejectsRatherThanInventingZero() {
        authenticate();
        stubTechnician();
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        testVehicle.setCurrentMileage(null);
        when(vehicleService.getVehicleEntityById(10L)).thenReturn(testVehicle);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.COMPLETED)).getStatusCode().value());
        verifyNoInteractions(historyAdapter);
    }

    @Test
    void updateJobStatus_whenStockFinalizationFails_doesNotCompleteJob() {
        authenticate();
        stubTechnician();
        when(repository.findLockedById(100L)).thenReturn(Optional.of(job));
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Invalid stock deduction"))
                .when(jobPartService).validateStockFinalization(100L);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> serviceJobService.updateJobStatus(100L, ServiceJob.JobStatus.COMPLETED)).getStatusCode().value());
        assertEquals(ServiceJob.JobStatus.IN_PROGRESS, job.getStatus());
        assertNull(job.getActualCompletionDate());
        verify(repository, never()).save(any());
        verifyNoInteractions(historyAdapter, vehicleService);
    }
}
