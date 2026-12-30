package com.richcomes.garage.service.service.impl;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.appointment.service.AppointmentService;
import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter;
import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter.JobCompletionRequest;
import com.richcomes.garage.service.dto.ServiceJobDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.service.ServiceJobService;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.service.VehicleService;

import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ServiceJobServiceImpl implements ServiceJobService {

    private static final Logger log =
            LoggerFactory.getLogger(ServiceJobServiceImpl.class);

    private final ServiceJobRepository repository;
    private final VehicleService vehicleService;
    private final JobCompletionHistoryAdapter historyAdapter;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentService appointmentService;

    @Autowired
    public ServiceJobServiceImpl(
            ServiceJobRepository repository,
            VehicleService vehicleService,
            JobCompletionHistoryAdapter historyAdapter,
            AppointmentRepository appointmentRepository,
            AppointmentService appointmentService) {

        this.repository = repository;
        this.vehicleService = vehicleService;
        this.historyAdapter = historyAdapter;
        this.appointmentRepository = appointmentRepository;
        this.appointmentService = appointmentService;
    }

    // =====================================================
    // MILEAGE VALIDATION
    // =====================================================

    private Integer validateMileage(Integer mileage) {

        if (mileage != null && mileage < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Mileage cannot be negative"
            );
        }

        return mileage;
    }

    // =====================================================
    // COMPLETION NOTES VALIDATION
    // =====================================================

    private String validateCompletionNotes(String notes) {

        if (notes == null) {
            return null;
        }

        String normalized = notes.trim();

        if (normalized.isEmpty() ||
                normalized.length() > 5000) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Completion notes must contain 1 to 5000 characters"
            );
        }

        return normalized;
    }

    // =====================================================
    // RESOLVE SERVICE MILEAGE
    // =====================================================

    private Integer resolveServiceMileage(ServiceJob job) {

        Integer mileage = job.getMileageAtService();

        if (mileage == null && job.getVehicleId() != null) {

            Vehicle vehicle =
                    vehicleService.getVehicleEntityById(
                            job.getVehicleId()
                    );

            if (vehicle != null &&
                    vehicle.getCurrentMileage() != null) {

                double currentMileage =
                        vehicle.getCurrentMileage();

                if (Double.isFinite(currentMileage) &&
                        currentMileage >= 0 &&
                        currentMileage <= Integer.MAX_VALUE) {

                    mileage = (int) currentMileage;
                }
            }
        }

        if (mileage == null || mileage < 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Valid service mileage is required"
            );
        }

        return mileage;
    }

    // =====================================================
    // ENTITY TO DTO
    // =====================================================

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

        dto.setExpectedCompletionDate(
                entity.getExpectedCompletionDate()
        );

        dto.setActualCompletionDate(
                entity.getActualCompletionDate()
        );

        dto.setComplaintDescription(
                entity.getComplaintDescription()
        );

        dto.setNotes(entity.getNotes());
        dto.setMileageAtService(entity.getMileageAtService());
        dto.setCompletionNotes(entity.getCompletionNotes());

        return dto;
    }

    // =====================================================
    // DTO TO ENTITY
    // =====================================================

    private ServiceJob convertToEntity(ServiceJobDTO dto) {

        ServiceJob entity = new ServiceJob();

        entity.setJobNo(dto.getJobNo());
        entity.setVehicleId(dto.getVehicleId());
        entity.setCustomerId(dto.getCustomerId());

        entity.setAssignedEmployeeId(
                dto.getAssignedEmployeeId()
        );

        if (dto.getStatus() != null) {

            entity.setStatus(
                    ServiceJob.JobStatus.valueOf(
                            dto.getStatus()
                    )
            );
        }

        entity.setJobDate(dto.getJobDate());

        entity.setExpectedCompletionDate(
                dto.getExpectedCompletionDate()
        );

        entity.setActualCompletionDate(
                dto.getActualCompletionDate()
        );

        entity.setComplaintDescription(
                dto.getComplaintDescription()
        );

        entity.setNotes(dto.getNotes());

        entity.setMileageAtService(
                validateMileage(dto.getMileageAtService())
        );

        entity.setCompletionNotes(
                validateCompletionNotes(dto.getCompletionNotes())
        );

        return entity;
    }

    // =====================================================
    // CREATE JOB
    // =====================================================

    @Override
    @Transactional
    public ServiceJobDTO createJob(ServiceJobDTO jobDTO) {

        ServiceJob job = convertToEntity(jobDTO);

        if (jobDTO.getAppointmentId() != null) {

            linkApprovedAppointment(
                    job,
                    jobDTO.getAppointmentId()
            );
        }

        ServiceJob lastJob =
                repository.findTopByOrderByIdDesc();

        if (lastJob != null &&
                lastJob.getJobNo() != null &&
                lastJob.getJobNo().startsWith("JOB-")) {

            String lastJobNo = lastJob.getJobNo();

            int nextNumber = Integer.parseInt(
                    lastJobNo.replace("JOB-", "")
            ) + 1;

            job.setJobNo(
                    String.format("JOB-%04d", nextNumber)
            );

        } else {

            job.setJobNo("JOB-0001");
        }

        job.setStatus(ServiceJob.JobStatus.PENDING);
        job.setJobDate(LocalDateTime.now());
        job.setActualCompletionDate(null);

        return convertToDTO(repository.save(job));
    }

    // =====================================================
    // APPOINTMENT INTEGRATION
    // =====================================================

    private void linkApprovedAppointment(
            ServiceJob job,
            Long appointmentId) {

        if (appointmentId <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid appointment ID is required"
            );
        }

        Appointment appointment =
                lockAppointment(appointmentId);

        if (repository.existsByAppointmentId(appointmentId)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Appointment already has a Job Card"
            );
        }

        if (appointment.getStatus() !=
                AppointmentStatus.APPROVED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Only approved appointments can be linked"
            );
        }

        if (appointment.getCustomer() != null) {

            job.setCustomerId(
                    matchAppointmentId(
                            job.getCustomerId(),
                            appointment.getCustomer().getId(),
                            "customerId"
                    )
            );
        }

        if (appointment.getVehicle() != null) {

            job.setVehicleId(
                    matchAppointmentId(
                            job.getVehicleId(),
                            appointment.getVehicle().getId(),
                            "vehicleId"
                    )
            );
        }

        job.setAppointmentId(appointmentId);
    }

    private Long matchAppointmentId(
            Long requestedId,
            Long appointmentValue,
            String field) {

        if (requestedId != null &&
                !requestedId.equals(appointmentValue)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    field + " must match the appointment"
            );
        }

        return appointmentValue;
    }

    private Appointment lockAppointment(Long id) {

        return appointmentRepository.findByIdForUpdate(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Appointment not found"
                        )
                );
    }

    // =====================================================
    // GET ALL JOBS
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public List<ServiceJobDTO> getAllJobs() {

        return repository.findAll()
                .stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    // =====================================================
    // GET JOB BY ID
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public ServiceJobDTO getJobById(Long id) {

        ServiceJob entity = repository.findById(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Job Card not found"
                        )
                );

        return convertToDTO(entity);
    }

    // =====================================================
    // GET JOB BY NUMBER
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public ServiceJobDTO getJobByJobNo(String jobNo) {

        ServiceJob entity = repository.findByJobNo(jobNo)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Job number not found"
                        )
                );

        return convertToDTO(entity);
    }

    // =====================================================
    // UPDATE JOB DETAILS
    // =====================================================

    @Override
    @Transactional
    public ServiceJobDTO updateJob(
            Long id,
            ServiceJobDTO updatedDTO) {

        ServiceJob existing = repository.findByIdForUpdate(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Job Card not found"
                        )
                );

        if (existing.getStatus() != ServiceJob.JobStatus.PENDING &&
                existing.getStatus() !=
                        ServiceJob.JobStatus.IN_PROGRESS) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This job cannot be modified"
            );
        }

        Integer mileage = validateMileage(
                updatedDTO.getMileageAtService()
        );

        String completionNotes = validateCompletionNotes(
                updatedDTO.getCompletionNotes()
        );

        if (updatedDTO.getComplaintDescription() != null) {

            existing.setComplaintDescription(
                    updatedDTO.getComplaintDescription()
            );
        }

        if (updatedDTO.getAssignedEmployeeId() != null) {

            existing.setAssignedEmployeeId(
                    updatedDTO.getAssignedEmployeeId()
            );
        }

        if (updatedDTO.getExpectedCompletionDate() != null) {

            existing.setExpectedCompletionDate(
                    updatedDTO.getExpectedCompletionDate()
            );
        }

        if (updatedDTO.getNotes() != null) {

            existing.setNotes(updatedDTO.getNotes());
        }

        if (mileage != null) {

            existing.setMileageAtService(mileage);
        }

        if (completionNotes != null) {

            existing.setCompletionNotes(completionNotes);
        }

        return convertToDTO(repository.save(existing));
    }

    // =====================================================
    // LIFECYCLE TRANSITION VALIDATION
    // =====================================================

    private void validateStatusTransition(
            ServiceJob.JobStatus currentStatus,
            ServiceJob.JobStatus requestedStatus) {

        if (currentStatus == null || requestedStatus == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Job Card status is required"
            );
        }

        boolean allowed =
                (currentStatus == ServiceJob.JobStatus.PENDING
                        && requestedStatus == ServiceJob.JobStatus.IN_PROGRESS)
                        ||
                        (currentStatus == ServiceJob.JobStatus.IN_PROGRESS
                                && requestedStatus == ServiceJob.JobStatus.COMPLETED);

        if (!allowed) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid Job Card status transition: "
                            + currentStatus + " -> " + requestedStatus
            );
        }
    }

    // =====================================================
    // UPDATE JOB STATUS
    // =====================================================

    @Override
    @Transactional
    public ServiceJobDTO updateJobStatus(
            Long id,
            ServiceJob.JobStatus status) {

        ServiceJob existing = repository.findByIdForUpdate(id)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Job Card not found"
                        )
                );

        validateStatusTransition(existing.getStatus(), status);

        // Completion integration is not approved for activation yet.
        if (status == ServiceJob.JobStatus.COMPLETED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Job Card completion is pending integration approval"
            );
        }

        Appointment appointment = null;

        if (status == ServiceJob.JobStatus.COMPLETED &&
                existing.getAppointmentId() != null) {

            appointment = lockAppointment(
                    existing.getAppointmentId()
            );
        }

        // Validate mileage before completing job
        if (status == ServiceJob.JobStatus.COMPLETED ||
                status == ServiceJob.JobStatus.CLOSED) {

            existing.setMileageAtService(
                    resolveServiceMileage(existing)
            );
        }

        // Complete linked appointment
        if (appointment != null &&
                appointment.getStatus() !=
                        AppointmentStatus.DONE) {

            appointmentService.completeAppointment(
                    existing.getAppointmentId(),
                    appointment.getStaffNotes()
            );
        }

        existing.setStatus(status);

        if (status == ServiceJob.JobStatus.COMPLETED) {

            existing.setActualCompletionDate(
                    LocalDateTime.now()
            );
        }

        ServiceJob savedEntity = repository.save(existing);

        // Member 06 - Service History
        if (status == ServiceJob.JobStatus.COMPLETED ||
                status == ServiceJob.JobStatus.CLOSED) {

            try {

                JobCompletionRequest request =
                        buildHistoryRequest(savedEntity);

                historyAdapter
                        .createHistoryFromJobCompletion(request);

                log.info(
                        "Service history created for completed job {}",
                        savedEntity.getId()
                );

            } catch (IllegalArgumentException e) {

                log.error(
                        "Failed to create service history for job {}: {}",
                        savedEntity.getId(),
                        e.getMessage()
                );
            }
        }

        return convertToDTO(savedEntity);
    }

    // =====================================================
    // SERVICE HISTORY INTEGRATION
    // =====================================================

    private JobCompletionRequest buildHistoryRequest(
            ServiceJob job) {

        JobCompletionRequest request =
                new JobCompletionRequest();

        request.setJobId(job.getId());
        request.setVehicleId(job.getVehicleId());

        request.setServiceDate(
                job.getActualCompletionDate() != null
                        ? job.getActualCompletionDate().toLocalDate()
                        : LocalDate.now()
        );

        // Use validated job-specific mileage
        request.setOdometer(
                job.getMileageAtService()
        );

        // Use actual completed work description
        String summary = job.getCompletionNotes();

        if (summary == null || summary.isBlank()) {

            summary = job.getComplaintDescription() != null
                    ? "Job completed: " +
                    job.getComplaintDescription()
                    : "Service completed";
        }

        request.setSummary(summary);

        request.setTechnicianId(
                job.getAssignedEmployeeId()
        );

        // Pending Member 05 and Member 06 integration
        request.setInvoiceId(null);
        request.setTotalCost(BigDecimal.ZERO);
        request.setNextServiceDate(null);

        return request;
    }

    // =====================================================
    // DELETE JOB
    // =====================================================

    @Override
    @Transactional
    public void deleteJob(Long id) {

        repository.findByIdForUpdate(id)
                .ifPresent(job -> {

                    if (job.getStatus() != ServiceJob.JobStatus.PENDING) {

                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Only pending Job Cards can be deleted"
                        );
                    }

                    if (job.getAppointmentId() != null) {

                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "An appointment-linked Job Card cannot be deleted"
                        );
                    }

                    // Deletion remains disabled until Inventory confirms
                    // safe handling of previously issued parts.
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "Job Card deletion is pending Inventory validation"
                    );
                });
    }

    // =====================================================
    // ADVANCED JOB SEARCH
    // =====================================================

    @Override
    @Transactional(readOnly = true)
    public Page<ServiceJobDTO> searchJobs(
            String jobNo,
            String vehicleNumber,
            Long customerId,
            UUID technicianId,
            ServiceJob.JobStatus status,
            LocalDate fromDate,
            LocalDate toDate,
            Pageable pageable) {

        if (fromDate != null &&
                toDate != null &&
                fromDate.isAfter(toDate)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "From date cannot be after to date"
            );
        }

        if (LocalDate.MAX.equals(toDate)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid end date"
            );
        }

        if (customerId != null && customerId <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid customer ID"
            );
        }

        if (pageable == null ||
                pageable.isUnpaged() ||
                pageable.getPageSize() < 1 ||
                pageable.getPageSize() > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page size must be between 1 and 100"
            );
        }

        Specification<ServiceJob> specification =
                (root, query, criteriaBuilder) -> {

                    List<Predicate> predicates =
                            new ArrayList<>();

                    // Job number
                    if (jobNo != null && !jobNo.isBlank()) {

                        predicates.add(
                                criteriaBuilder.equal(
                                        criteriaBuilder.upper(
                                                root.get("jobNo")
                                        ),
                                        jobNo.trim()
                                                .toUpperCase(Locale.ROOT)
                                )
                        );
                    }

                    // Vehicle number
                    if (vehicleNumber != null &&
                            !vehicleNumber.isBlank()) {

                        Subquery<Long> vehicleQuery =
                                query.subquery(Long.class);

                        Root<Vehicle> vehicleRoot =
                                vehicleQuery.from(Vehicle.class);

                        vehicleQuery.select(
                                vehicleRoot.get("id")
                        );

                        vehicleQuery.where(
                                criteriaBuilder.equal(
                                        criteriaBuilder.upper(
                                                vehicleRoot.get(
                                                        "vehicleNumber"
                                                )
                                        ),
                                        vehicleNumber.trim()
                                                .toUpperCase(Locale.ROOT)
                                )
                        );

                        predicates.add(
                                root.get("vehicleId")
                                        .in(vehicleQuery)
                        );
                    }

                    // Customer
                    if (customerId != null) {

                        predicates.add(
                                criteriaBuilder.equal(
                                        root.get("customerId"),
                                        customerId
                                )
                        );
                    }

                    // Technician
                    if (technicianId != null) {

                        predicates.add(
                                criteriaBuilder.equal(
                                        root.get("assignedEmployeeId"),
                                        technicianId
                                )
                        );
                    }

                    // Status
                    if (status != null) {

                        predicates.add(
                                criteriaBuilder.equal(
                                        root.get("status"),
                                        status
                                )
                        );
                    }

                    // Start date
                    if (fromDate != null) {

                        predicates.add(
                                criteriaBuilder.greaterThanOrEqualTo(
                                        root.<LocalDateTime>get("jobDate"),
                                        fromDate.atStartOfDay()
                                )
                        );
                    }

                    // End date
                    if (toDate != null) {

                        predicates.add(
                                criteriaBuilder.lessThan(
                                        root.<LocalDateTime>get("jobDate"),
                                        toDate.plusDays(1).atStartOfDay()
                                )
                        );
                    }

                    return criteriaBuilder.and(
                            predicates.toArray(new Predicate[0])
                    );
                };

        return repository.findAll(specification, pageable)
                .map(this::convertToDTO);
    }
}