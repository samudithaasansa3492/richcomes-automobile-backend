package com.richcomes.garage.history.service;

import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.audit.service.SystemAuditActor;

import com.richcomes.garage.history.dto.ServiceHistoryCreateRequest;
import com.richcomes.garage.history.dto.ServiceHistoryResponse;
import com.richcomes.garage.history.dto.ServiceHistoryUpdateRequest;

import com.richcomes.garage.history.entity.ServiceHistory;
import com.richcomes.garage.history.repository.ServiceHistoryRepository;

import com.richcomes.garage.reminder.service.ServiceReminderService;
import com.richcomes.garage.reminder.dto.GenerateReminderRequest;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.dao.DataIntegrityViolationException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
@Transactional
public class ServiceHistoryService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Colombo");

    private static final BigDecimal MAX_TOTAL_COST =
            new BigDecimal("9999999999.99");

    private final ServiceHistoryRepository serviceHistoryRepository;

    private final AuditLogService auditLogService;

    private final ServiceReminderService serviceReminderService;

    private final VehicleCustomerResolver vehicleCustomerResolver;

    private final SystemAuditActor systemAuditActor;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ServiceHistoryService(

            ServiceHistoryRepository serviceHistoryRepository,

            AuditLogService auditLogService,

            ServiceReminderService serviceReminderService,

            VehicleCustomerResolver vehicleCustomerResolver,

            SystemAuditActor systemAuditActor) {

        this.serviceHistoryRepository =
                serviceHistoryRepository;

        this.auditLogService =
                auditLogService;

        this.serviceReminderService =
                serviceReminderService;

        this.vehicleCustomerResolver =
                vehicleCustomerResolver;

        this.systemAuditActor =
                systemAuditActor;
    }

    // =====================================================
    // CREATE SERVICE HISTORY - AUTOMATIC SYSTEM WORKFLOW
    // =====================================================

    public ServiceHistoryResponse recordServiceHistory(
            ServiceHistoryCreateRequest request) {

        validateCreateRequest(request);

        long actorUserId =
                systemAuditActor.getId();

        return createHistory(
                request,
                actorUserId,
                "Service history created from job completion",
                null
        );
    }

    // =====================================================
    // CREATE SERVICE HISTORY - AUTHENTICATED USER
    // =====================================================

    public ServiceHistoryResponse recordServiceHistory(

            ServiceHistoryCreateRequest request,

            Long actorUserId,

            String ipAddress) {

        validateCreateRequest(request);

        validateId(
                actorUserId,
                "Actor user"
        );

        return createHistory(
                request,
                actorUserId,
                "Service history created manually",
                ipAddress
        );
    }

    /**
     * Internal authenticated completion path. The caller owns the Job Card lock
     * and transaction; unlike the legacy automatic path this never resolves a
     * configured system actor. No externally supplied actor or request IP.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ServiceHistoryResponse recordHistoryFromAuthenticatedJobCompletion(
            ServiceHistoryCreateRequest request, Long actorUserId) {
        validateCreateRequest(request);
        validateId(actorUserId, "Actor user");
        return createHistory(request, actorUserId,
                "Service history created from authenticated job completion", null);
    }

    // =====================================================
    // SHARED SERVICE HISTORY CREATION
    // =====================================================

    private ServiceHistoryResponse createHistory(

            ServiceHistoryCreateRequest request,

            Long actorUserId,

            String auditDescription,

            String ipAddress) {

        validateId(
                actorUserId,
                "Actor user"
        );

        // Reject duplicate manual history creation.
        // Automatic repeated job events are handled by
        // JobCompletionHistoryAdapter.

        if (serviceHistoryRepository.existsByJobId(
                request.getJobId())) {

            throw new ResponseStatusException(

                    HttpStatus.CONFLICT,

                    "Service history for Job ID "
                            + request.getJobId()
                            + " already exists"
            );
        }

        ServiceHistory history =
                new ServiceHistory();

        history.setVehicleId(
                request.getVehicleId()
        );

        history.setJobId(
                request.getJobId()
        );

        history.setServiceDate(
                request.getServiceDate()
        );

        history.setOdometer(
                request.getOdometer()
        );

        history.setSummary(
                request.getSummary().trim()
        );

        history.setTechnicianId(
                request.getTechnicianId()
        );

        history.setInvoiceId(
                request.getInvoiceId()
        );

        history.setTotalCost(
                request.getTotalCost()
        );

        history.setNextServiceDate(
                request.getNextServiceDate()
        );

        ServiceHistory saved =
                serviceHistoryRepository.save(history);

        // F4 - Record service history creation.

        auditLogService.logEvent(

                actorUserId,

                "CREATE",

                "SERVICE_HISTORY",

                saved.getId(),

                null,

                historySnapshot(saved),

                auditDescription,

                ipAddress
        );

        // Generate the next service reminder when eligible.

        generateReminderIfEligible(saved);

        return mapToResponse(saved);
    }

    // =====================================================
    // F1 - FIND EXISTING SERVICE HISTORY BY JOB
    // =====================================================

    @Transactional(readOnly = true)
    public Optional<ServiceHistoryResponse>
    findExistingHistoryByJobId(Long jobId) {

        validateId(jobId, "Job");

        return serviceHistoryRepository
                .findByJobId(jobId)
                .map(this::mapToResponse);
    }

    // =====================================================
    // AUTOMATIC SERVICE REMINDER GENERATION
    // =====================================================

    private void generateReminderIfEligible(
            ServiceHistory history) {

        LocalDate nextServiceDate =
                history.getNextServiceDate();

        if (nextServiceDate == null) {
            return;
        }

        LocalDate reminderDate =
                nextServiceDate.minusDays(7);

        // Preserve the existing seven-day lead policy.

        if (reminderDate.isBefore(LocalDate.now(BUSINESS_ZONE))) {
            return;
        }

        Long customerId =
                vehicleCustomerResolver.resolveCustomerId(
                        history.getVehicleId()
                );

        if (customerId == null || customerId <= 0) {

            throw new ResponseStatusException(

                    HttpStatus.UNPROCESSABLE_ENTITY,

                    "No customer is associated with this vehicle"
            );
        }

        GenerateReminderRequest reminderRequest =
                new GenerateReminderRequest();

        reminderRequest.setServiceHistoryId(
                history.getId()
        );

        reminderRequest.setCustomerId(
                customerId
        );

        serviceReminderService.generateFromServiceHistory(
                reminderRequest
        );
    }

    // =====================================================
    // GET ALL SERVICE HISTORIES
    // =====================================================

    @Transactional(readOnly = true)
    public Page<ServiceHistoryResponse> getAllServiceHistories(

            int page,

            int size) {

        validatePagination(page, size);

        Pageable pageable =
                createPageable(page, size);

        return serviceHistoryRepository
                .findAll(pageable)
                .map(this::mapToResponse);
    }

    // =====================================================
    // GET HISTORY BY ID
    // =====================================================

    @Transactional(readOnly = true)
    public ServiceHistoryResponse getServiceHistoryById(
            Long id) {

        return mapToResponse(
                findHistoryById(id)
        );
    }

    // =====================================================
    // GET HISTORY BY VEHICLE
    // =====================================================

    @Transactional(readOnly = true)
    public List<ServiceHistoryResponse>
    getServiceHistoryByVehicleId(Long vehicleId) {

        validateId(vehicleId, "Vehicle");

        return serviceHistoryRepository

                .findByVehicleIdOrderByServiceDateDesc(
                        vehicleId
                )

                .stream()

                .map(this::mapToResponse)

                .toList();
    }

    // =====================================================
    // GET HISTORY BY JOB
    // =====================================================

    @Transactional(readOnly = true)
    public ServiceHistoryResponse getServiceHistoryByJobId(
            Long jobId) {

        return findExistingHistoryByJobId(jobId)

                .orElseThrow(() ->
                        new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "Service history not found for Job ID "
                                        + jobId
                        )
                );
    }

    // =====================================================
    // GET HISTORY BY TECHNICIAN
    // =====================================================

    @Transactional(readOnly = true)
    public List<ServiceHistoryResponse>
    getServiceHistoryByTechnician(UUID technicianId) {

        validateTechnicianId(technicianId);

        return serviceHistoryRepository

                .findByTechnicianIdOrderByServiceDateDesc(
                        technicianId
                )

                .stream()

                .map(this::mapToResponse)

                .toList();
    }

    // =====================================================
    // GET HISTORY BY DATE RANGE
    // =====================================================

    @Transactional(readOnly = true)
    public Page<ServiceHistoryResponse>
    getServiceHistoryByDateRange(

            LocalDate start,

            LocalDate end,

            int page,

            int size) {

        validatePagination(page, size);

        if (start == null || end == null) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Start date and end date are required"
            );
        }

        if (start.isAfter(end)) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Start date cannot be after end date"
            );
        }

        Pageable pageable =
                createPageable(page, size);

        return serviceHistoryRepository

                .findByServiceDateBetween(
                        start,
                        end,
                        pageable
                )

                .map(this::mapToResponse);
    }

    // =====================================================
    // UPDATE SERVICE HISTORY
    // =====================================================

    public ServiceHistoryResponse updateServiceHistory(

            Long id,

            ServiceHistoryUpdateRequest request,

            Long actorUserId,

            String reason,

            String ipAddress) {

        if (request == null) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Update request is required"
            );
        }

        validateId(
                actorUserId,
                "Actor user"
        );

        if (reason == null || reason.isBlank()) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Reason for updating service history is required"
            );
        }

        ServiceHistory history =
                findHistoryById(id);

        // Validate all supplied fields before modifying
        // the managed entity.

        validateUpdateRequest(
                request,
                history
        );

        String oldValue =
                historySnapshot(history);

        boolean reminderInputsChanged =
                (request.getOdometer() != null
                        && !Objects.equals(request.getOdometer(), history.getOdometer()))
                || (request.getNextServiceDate() != null
                        && !Objects.equals(request.getNextServiceDate(), history.getNextServiceDate()));

        // Update only supplied fields.

        if (request.getOdometer() != null) {

            history.setOdometer(
                    request.getOdometer()
            );
        }

        if (request.getSummary() != null) {

            history.setSummary(
                    request.getSummary().trim()
            );
        }

        if (request.getInvoiceId() != null) {

            history.setInvoiceId(
                    request.getInvoiceId()
            );
        }

        if (request.getTotalCost() != null) {

            history.setTotalCost(
                    request.getTotalCost()
            );
        }

        if (request.getNextServiceDate() != null) {

            history.setNextServiceDate(
                    request.getNextServiceDate()
            );
        }

        String newValue =
                historySnapshot(history);

        if (Objects.equals(oldValue, newValue)) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "No service history changes were provided"
            );
        }

        ServiceHistory updated =
                serviceHistoryRepository.save(history);

        // F4 - Audit record for history updates.

        auditLogService.logEvent(

                actorUserId,

                "UPDATE",

                "SERVICE_HISTORY",

                updated.getId(),

                oldValue,

                newValue,

                "Service history updated: "
                        + reason.trim(),

                ipAddress
        );

        // Synchronize only when reminder-relevant history fields change.
        if (reminderInputsChanged) {
            serviceReminderService.synchronizeFromServiceHistory(
                    updated.getId(), actorUserId, ipAddress);
        }

        return mapToResponse(updated);
    }

    // =====================================================
    // DELETE SERVICE HISTORY
    // =====================================================

    public void deleteServiceHistory(

            Long id,

            Long actorUserId,

            String ipAddress) {

        validateId(
                actorUserId,
                "Actor user"
        );

        ServiceHistory history =
                findHistoryById(id);

        String oldValue =
                historySnapshot(history);

        // Flush now so database foreign-key violations surface here.
        // Never cascade-delete linked reminder records.
        try {
            serviceHistoryRepository.delete(history);
            serviceHistoryRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Service history cannot be deleted because related records or database constraints prevent deletion",
                    exception);
        }

        // F4 - Audit record for history deletion.

        auditLogService.logEvent(

                actorUserId,

                "DELETE",

                "SERVICE_HISTORY",

                id,

                oldValue,

                null,

                "Service history deleted",

                ipAddress
        );
    }

    // =====================================================
    // CREATE REQUEST VALIDATION
    // =====================================================

    private void validateCreateRequest(
            ServiceHistoryCreateRequest request) {

        if (request == null) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Request body is required"
            );
        }

        validateId(
                request.getJobId(),
                "Job"
        );

        validateId(
                request.getVehicleId(),
                "Vehicle"
        );

        validateTechnicianId(request.getTechnicianId());

        if (request.getInvoiceId() != null) {

            validateId(
                    request.getInvoiceId(),
                    "Invoice"
            );
        }

        if (request.getServiceDate() == null) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Service date is required"
            );
        }

        validateOdometer(
                request.getOdometer()
        );

        validateSummary(
                request.getSummary()
        );

        validateTotalCost(
                request.getTotalCost()
        );

        validateNextServiceDate(

                request.getServiceDate(),

                request.getNextServiceDate()
        );
    }

    // =====================================================
    // UPDATE REQUEST VALIDATION
    // =====================================================

    private void validateUpdateRequest(

            ServiceHistoryUpdateRequest request,

            ServiceHistory history) {

        if (request.getOdometer() != null) {

            validateOdometer(
                    request.getOdometer()
            );
        }

        if (request.getSummary() != null) {

            validateSummary(
                    request.getSummary()
            );
        }

        if (request.getInvoiceId() != null) {

            validateId(
                    request.getInvoiceId(),
                    "Invoice"
            );
        }

        if (request.getTotalCost() != null) {

            validateTotalCost(
                    request.getTotalCost()
            );
        }

        if (request.getNextServiceDate() != null) {

            validateNextServiceDate(

                    history.getServiceDate(),

                    request.getNextServiceDate()
            );
        }
    }

    // =====================================================
    // ODOMETER VALIDATION
    // =====================================================

    private void validateOdometer(
            Integer odometer) {

        if (odometer == null || odometer < 0) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Odometer must be zero or greater"
            );
        }
    }

    // =====================================================
    // SERVICE SUMMARY VALIDATION
    // =====================================================

    private void validateSummary(
            String summary) {

        if (summary == null || summary.isBlank()) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Service summary is required"
            );
        }
    }

    // =====================================================
    // TOTAL COST VALIDATION
    // =====================================================

    private void validateTotalCost(
            BigDecimal totalCost) {

        if (totalCost == null ||
                totalCost.compareTo(BigDecimal.ZERO) < 0) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Total cost must be zero or greater"
            );
        }

        if (totalCost.compareTo(MAX_TOTAL_COST) > 0) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Total cost exceeds the maximum supported value"
            );
        }

        if (totalCost.scale() > 2) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Total cost cannot exceed two decimal places"
            );
        }
    }

    // =====================================================
    // NEXT SERVICE DATE VALIDATION
    // =====================================================

    private void validateNextServiceDate(

            LocalDate serviceDate,

            LocalDate nextServiceDate) {

        if (nextServiceDate == null) {
            return;
        }

        if (serviceDate == null ||
                !nextServiceDate.isAfter(serviceDate)) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Next service date must be after service date"
            );
        }
    }

    // =====================================================
    // PAGINATION VALIDATION
    // =====================================================

    private void validatePagination(

            int page,

            int size) {

        if (page < 0 || size < 1 || size > 100) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    "Page must be >= 0 and size must be "
                            + "between 1 and 100"
            );
        }
    }

    // =====================================================
    // POSITIVE ID VALIDATION
    // =====================================================

    private void validateTechnicianId(UUID technicianId) {
        if (technicianId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Technician ID is required"
            );
        }
    }

    private void validateId(

            Long id,

            String fieldName) {

        if (id == null || id <= 0) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    fieldName + " ID must be positive"
            );
        }
    }

    // =====================================================
    // STABLE PAGINATION
    // =====================================================

    private Pageable createPageable(

            int page,

            int size) {

        return PageRequest.of(

                page,

                size,

                Sort.by(
                        Sort.Direction.DESC,
                        "serviceDate"
                ).and(
                        Sort.by(
                                Sort.Direction.DESC,
                                "id"
                        )
                )
        );
    }

    // =====================================================
    // AUDIT SNAPSHOT
    // =====================================================

    private String historySnapshot(
            ServiceHistory history) {

        return "odometer=" + history.getOdometer()

                + ", summary=" + history.getSummary()

                + ", invoiceId=" + history.getInvoiceId()

                + ", totalCost=" + history.getTotalCost()

                + ", nextServiceDate="
                + history.getNextServiceDate();
    }

    // =====================================================
    // FIND HISTORY BY ID
    // =====================================================

    private ServiceHistory findHistoryById(
            Long id) {

        validateId(
                id,
                "History"
        );

        return serviceHistoryRepository

                .findById(id)

                .orElseThrow(() ->
                        new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "Service history with ID "
                                        + id
                                        + " not found"
                        )
                );
    }

    // =====================================================
    // ENTITY TO RESPONSE DTO
    // =====================================================

    public ServiceHistoryResponse mapToResponse(
            ServiceHistory history) {

        ServiceHistoryResponse response =
                new ServiceHistoryResponse();

        response.setId(
                history.getId()
        );

        response.setVehicleId(
                history.getVehicleId()
        );

        response.setJobId(
                history.getJobId()
        );

        response.setServiceDate(
                history.getServiceDate()
        );

        response.setOdometer(
                history.getOdometer()
        );

        response.setSummary(
                history.getSummary()
        );

        response.setTechnicianId(
                history.getTechnicianId()
        );

        response.setInvoiceId(
                history.getInvoiceId()
        );

        response.setTotalCost(
                history.getTotalCost()
        );

        response.setNextServiceDate(
                history.getNextServiceDate()
        );

        response.setCreatedAt(
                history.getCreatedAt()
        );

        response.setUpdatedAt(
                history.getUpdatedAt()
        );

        return response;
    }
}
