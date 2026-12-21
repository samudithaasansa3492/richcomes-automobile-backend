package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.employee.repository.EmployeeRepository;
import com.richcomes.garage.employee.entity.EmployeePosition;
import com.richcomes.garage.billing.service.PaymentService;
import com.richcomes.garage.service.repository.ServiceJobItemRepository;
import com.richcomes.garage.service.repository.ServiceJobPartRepository;
import com.richcomes.garage.audit.actor.AuditActor;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.Locale;
import java.util.UUID;
import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter.JobCompletionRequest;
import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.service.ServiceJobService;
import com.richcomes.garage.vehicle.service.VehicleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.richcomes.garage.service.service.JobCardCreationPolicy;
import org.springframework.transaction.annotation.Transactional;
import com.richcomes.garage.service.service.ServiceJobPartService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;


@Service
public class ServiceJobServiceImpl implements ServiceJobService {

    private static final Logger log = LoggerFactory.getLogger(ServiceJobServiceImpl.class);

    private final ServiceJobRepository repository;
    private final VehicleService vehicleService;
    private final JobCompletionHistoryAdapter historyAdapter;
    private final ServiceJobPartService jobPartService;
    private final AppointmentRepository appointmentRepository;
    private final EmployeeRepository employeeRepository;
    private final ServiceJobItemRepository jobItems;
    private final ServiceJobPartRepository jobParts;
    private final PaymentService payments;
    private final AuditLogService auditLog;

    @Autowired
    public ServiceJobServiceImpl(
            ServiceJobRepository repository,
            VehicleService vehicleService,
            JobCompletionHistoryAdapter historyAdapter,
            ServiceJobPartService jobPartService,
            AppointmentRepository appointmentRepository,
            EmployeeRepository employeeRepository,
            ServiceJobItemRepository jobItems,
            ServiceJobPartRepository jobParts,
            PaymentService payments,
            AuditLogService auditLog) {

        this.repository = repository;
        this.vehicleService = vehicleService;
        this.historyAdapter = historyAdapter;
        this.jobPartService = jobPartService;
        this.appointmentRepository = appointmentRepository;
        this.employeeRepository = employeeRepository;
        this.jobItems = jobItems;
        this.jobParts = jobParts;
        this.payments = payments;
        this.auditLog = auditLog;
    }


    private ServiceJobDTO convertToDTO(ServiceJob entity) {
        ServiceJobDTO dto = new ServiceJobDTO();
        dto.setId(entity.getId());
        dto.setJobNo(entity.getJobNo());
        dto.setVehicleId(entity.getVehicleId());
        dto.setCustomerId(entity.getCustomerId());
        dto.setAppointmentId(entity.getAppointmentId());
        dto.setAssignedEmployeeId(entity.getAssignedEmployeeId());
        if (entity.getStatus() != null) {
            dto.setStatus(entity.getStatus().name());
        }
        dto.setJobDate(entity.getJobDate());
        dto.setExpectedCompletionDate(entity.getExpectedCompletionDate());
        dto.setActualCompletionDate(entity.getActualCompletionDate());
        dto.setComplaintDescription(entity.getComplaintDescription());
        dto.setNotes(entity.getNotes());
        return dto;
    }

    @Override
    @Transactional
    public ServiceJobDTO createJob(ServiceJobDTO jobDTO) {
        if (jobDTO == null || jobDTO.getId() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "New Job Card must not supply an ID");
        }
        var appointmentId = jobDTO.getAppointmentId();
        if (appointmentId != null) {
            if (appointmentId <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid appointment ID required");
            }
            var appointment = appointmentRepository.findByIdForUpdate(appointmentId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Appointment not found"));
            if (appointment.getStatus() != AppointmentStatus.APPROVED
                    || appointment.getCustomer() == null || appointment.getVehicle() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Approved appointment with registered customer and vehicle required");
            }
            if (repository.existsByAppointmentId(appointmentId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Appointment already has a Job Card");
            }
            if (jobDTO.getCustomerId() != null && !jobDTO.getCustomerId().equals(appointment.getCustomer().getId())
                    || jobDTO.getVehicleId() != null && !jobDTO.getVehicleId().equals(appointment.getVehicle().getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Customer and vehicle must match appointment");
            }
            jobDTO.setCustomerId(appointment.getCustomer().getId());
            jobDTO.setVehicleId(appointment.getVehicle().getId());
        }
        JobCardCreationPolicy.validateNewRequest(jobDTO);
        var vehicle = vehicleService.getVehicleEntityById(jobDTO.getVehicleId());
        ServiceJob job = JobCardCreationPolicy.newWalkIn(jobDTO, vehicle);
        job.setAppointmentId(appointmentId);
        if (job.getAssignedEmployeeId() != null) requireTechnician(job.getAssignedEmployeeId());
        Long number = repository.allocateJobNumber();
        if (number == null || number <= 0) throw new IllegalStateException("Job number allocation failed");
        job.setJobNo(String.format(Locale.ROOT, "JOB-%04d", number));

        job.setStatus(ServiceJob.JobStatus.PENDING);
        job.setJobDate(LocalDateTime.now());

        ServiceJob savedEntity = repository.save(job);
        return convertToDTO(savedEntity);
    }

    @Override
    public List<ServiceJobDTO> getAllJobs() {
        return repository.findAll().stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    @Override
    public ServiceJobDTO getJobById(Long id) {
        ServiceJob entity = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("Job not found with id: " + id));
        return convertToDTO(entity);
    }

    @Override
    public ServiceJobDTO getJobByJobNo(String jobNo) {
        ServiceJob entity = repository.findByJobNo(jobNo)
                .orElseThrow(() -> new RuntimeException("Job not found with Job No: " + jobNo));
        return convertToDTO(entity);
    }

    @Override
    @Transactional
    public ServiceJobDTO updateJob(Long id, ServiceJobDTO updatedDTO) {
        ServiceJob existing = repository.findLockedById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job Card not found"));
        if (existing.getStatus() != ServiceJob.JobStatus.PENDING
                && existing.getStatus() != ServiceJob.JobStatus.IN_PROGRESS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only active Job Cards may be edited");
        }
        if (updatedDTO == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Job Card details are required");
        }

        if (updatedDTO.getComplaintDescription() != null) existing.setComplaintDescription(updatedDTO.getComplaintDescription());
        if (updatedDTO.getAssignedEmployeeId() != null) {
            requireTechnician(updatedDTO.getAssignedEmployeeId());
            existing.setAssignedEmployeeId(updatedDTO.getAssignedEmployeeId());
        }
        if (updatedDTO.getAppointmentId() != null && !updatedDTO.getAppointmentId().equals(existing.getAppointmentId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Appointment link is immutable");
        }
        if (updatedDTO.getExpectedCompletionDate() != null) existing.setExpectedCompletionDate(updatedDTO.getExpectedCompletionDate());
        if (updatedDTO.getNotes() != null) existing.setNotes(updatedDTO.getNotes());

        ServiceJob savedEntity = repository.save(existing);
        return convertToDTO(savedEntity);
    }

    @Override
    @Transactional
    public ServiceJobDTO updateJobStatus(Long id, ServiceJob.JobStatus status) {
        ServiceJob existing = repository.findLockedById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job Card not found"));
        var previous = existing.getStatus();
        if (status == null || previous == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Job status required");
        if (status == previous) return convertToDTO(existing);
        boolean allowed = switch (previous) {
            case PENDING -> status == ServiceJob.JobStatus.IN_PROGRESS || status == ServiceJob.JobStatus.CANCELLED;
            case IN_PROGRESS -> status == ServiceJob.JobStatus.COMPLETED || status == ServiceJob.JobStatus.CANCELLED;
            case COMPLETED -> status == ServiceJob.JobStatus.CLOSED;
            case CLOSED, CANCELLED -> false;
        };
        if (!allowed) throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid Job Card transition");
        AccountPrincipal principal = requireActor();
        if (status == ServiceJob.JobStatus.CANCELLED) {
            if (existing.getAppointmentId() != null || !jobItems.findByServiceJobId(id).isEmpty()
                    || !jobParts.findByServiceJobId(id).isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Remove issued work first; linked Job Card cancellation requires reconciliation");
            }
        }
        if (status == ServiceJob.JobStatus.CLOSED && !payments.hasFullyPaidInvoiceForJob(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A fully paid invoice is required to close the Job Card");
        }
        if (status == ServiceJob.JobStatus.IN_PROGRESS || status == ServiceJob.JobStatus.COMPLETED) {
            requireTechnician(existing.getAssignedEmployeeId());
        }
        if (status == ServiceJob.JobStatus.COMPLETED) {
            jobPartService.validateStockFinalization(id);
            existing.setActualCompletionDate(LocalDateTime.now(java.time.ZoneId.of("Asia/Colombo")));
            JobCompletionRequest request = buildHistoryRequest(existing);
            existing.setStatus(status);
            repository.save(existing);
            if (existing.getAppointmentId() != null) {
                var appointment = appointmentRepository.findByIdForUpdate(existing.getAppointmentId())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Linked appointment missing"));
                JobCardCreationPolicy.requireApprovedAssociation(appointment, existing.getCustomerId(), existing.getVehicleId());
                appointment.setStatus(AppointmentStatus.DONE);
                appointmentRepository.save(appointment);
                auditLog.logEvent(principal.accountId(), "COMPLETE", "APPOINTMENT", existing.getAppointmentId(),
                        "status=APPROVED", "status=DONE", "Completed through linked Job Card", null);
            }
            // Mandatory, same transaction; a failure rolls back status and appointment.
            historyAdapter.createHistoryFromAuthenticatedJobCompletion(request, AuditActor.fromAuthenticatedPrincipal(principal));
        } else {
            existing.setStatus(status);
            repository.save(existing);
        }
        auditLog.logEvent(principal.accountId(), "UPDATE", "SERVICE_JOB", id,
                "status=" + previous.name(), "status=" + status.name(), "Job Card status changed", null);
        return convertToDTO(existing);
    }

    private AccountPrincipal requireActor() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AccountPrincipal principal)
                || principal.accountId() == null || principal.accountId() <= 0
                || !principal.permissions().contains("service:update")
                || !(principal.roles().contains("OWNER") || principal.roles().contains("CASHIER"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Authenticated staff service:update permission required");
        }
        return principal;
    }

    private void requireTechnician(UUID id) {
        if (id == null || employeeRepository.findById(id)
                .filter(e -> e.isActive() && e.getPosition() == EmployeePosition.TECHNICIAN).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An active technician is required");
        }
    }

    private JobCompletionRequest buildHistoryRequest(ServiceJob job) {
        var vehicle = vehicleService.getVehicleEntityById(job.getVehicleId());
        Double mileage = vehicle.getCurrentMileage();
        if (mileage == null || !Double.isFinite(mileage) || mileage < 0
                || mileage > Integer.MAX_VALUE || mileage != Math.floor(mileage)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A valid whole-kilometre vehicle mileage is required");
        }
        if (vehicle.getCustomer() == null || !job.getCustomerId().equals(vehicle.getCustomer().getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Job vehicle ownership has changed");
        }
        var labour = jobItems.findByServiceJobId(job.getId());
        var parts = jobParts.findByServiceJobId(job.getId());
        if (labour.isEmpty() && parts.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Job requires accepted service or part lines");
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (var line : labour) {
            if (line.getServiceDescriptionSnapshot() == null || line.getServiceDescriptionSnapshot().isBlank()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Missing accepted labour description");
            }
            total = total.add(validateLine(line.getLabourHours(), line.getLabourRate(), line.getTotalAmount()));
        }
        for (var line : parts) {
            if (line.getPartDescriptionSnapshot() == null || line.getPartDescriptionSnapshot().isBlank()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Missing accepted part description");
            }
            total = total.add(validateLine(line.getQuantity(), line.getUnitPrice(), line.getTotalAmount()));
        }
        JobCompletionRequest request = new JobCompletionRequest();
        request.setJobId(job.getId());
        request.setVehicleId(job.getVehicleId());
        request.setServiceDate(job.getActualCompletionDate().toLocalDate());
        request.setOdometer(mileage.intValue());
        request.setSummary("Job completed: " + (job.getComplaintDescription() != null ? job.getComplaintDescription() : "Service completed"));
        request.setTechnicianId(job.getAssignedEmployeeId());
        // Service completion precedes invoice issuance. No fabricated invoice ID.
        request.setInvoiceId(null);
        request.setTotalCost(total);
        return request;
    }

    private BigDecimal validateLine(Double quantity, BigDecimal rate, BigDecimal total) {
        if (quantity == null || !Double.isFinite(quantity) || quantity <= 0 || rate == null
                || rate.signum() < 0 || total == null || total.signum() < 0
                || BigDecimal.valueOf(quantity).multiply(rate).setScale(2, java.math.RoundingMode.HALF_UP).compareTo(total) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Inconsistent Job Card price snapshot");
        }
        return total.setScale(2);
    }

    @Override
    @Transactional
    public void deleteJob(Long id) {
        var job = repository.findLockedById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job Card not found"));
        if (job.getStatus() != ServiceJob.JobStatus.PENDING || job.getAppointmentId() != null
                || !jobItems.findByServiceJobId(id).isEmpty() || !jobParts.findByServiceJobId(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only empty, pending walk-in Job Cards may be deleted");
        }
        repository.delete(job);
    }
}
