package com.richcomes.garage.history.integration;

import com.richcomes.garage.audit.actor.AuditActor;
import com.richcomes.garage.history.dto.ServiceHistoryCreateRequest;
import com.richcomes.garage.history.dto.ServiceHistoryResponse;
import com.richcomes.garage.history.service.ServiceHistoryService;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Objects;
import java.util.UUID;

/**
 * F1 Integration: Member 03 -> Member 06.
 *
 * Automatically creates service history when a job
 * transitions to COMPLETED or CLOSED.
 *
 * Responsibilities:
 * - Validate completed job information
 * - Prevent repeated history creation
 * - Map job data to service history
 * - Maintain transaction consistency
 * - Delegate reminder generation and audit logging
 */
@Component
public class JobCompletionHistoryAdapter {

    private static final BigDecimal MAX_TOTAL_COST =
            new BigDecimal("9999999999.99");

    private final ServiceHistoryService serviceHistoryService;

    public JobCompletionHistoryAdapter(
            ServiceHistoryService serviceHistoryService) {

        this.serviceHistoryService = serviceHistoryService;
    }

    // =====================================================
    // AUTOMATIC SERVICE HISTORY CREATION
    // =====================================================

    @Transactional
    public ServiceHistoryResponse createHistoryFromJobCompletion(
            JobCompletionRequest request) {

        validateIdentity(request);

        // Check whether service history already exists.

        Optional<ServiceHistoryResponse> existingHistory =
                serviceHistoryService.findExistingHistoryByJobId(
                        request.getJobId()
                );

        // Prevent duplicate creation when a completed
        // job subsequently transitions to CLOSED.

        if (existingHistory.isPresent()) {

            ServiceHistoryResponse existing =
                    existingHistory.get();

            if (!request.getVehicleId().equals(
                    existing.getVehicleId())) {

                throw new IllegalStateException(
                        "Existing history belongs to a different vehicle"
                );
            }

            return existing;
        }

        // Validate all fields before creating new history.
        validateRequest(request);
        return serviceHistoryService.recordServiceHistory(toHistoryRequest(request));
    }

    /**
     * Proposed internal path for a genuine, already-authorized COMPLETED transition.
     * Caller must hold the parent Job Card write lock in this same transaction,
     * provide authoritative snapshots, and handle repeated COMPLETED requests
     * before calling. A pre-existing history row is a reconciliation conflict,
     * not evidence that this new completion has already been correctly audited.
     * Never fall back to a synthetic system actor. Mandatory failures propagate.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public ServiceHistoryResponse createHistoryFromAuthenticatedJobCompletion(
            JobCompletionRequest request, AuditActor actor) {
        Long actorId = Objects.requireNonNull(actor, "Audit actor required").requireUserAccountId();
        validateIdentity(request);
        validateRequest(request);
        if (serviceHistoryService.findExistingHistoryByJobId(request.getJobId()).isPresent()) {
            throw new IllegalStateException("Existing history requires completion reconciliation");
        }
        return serviceHistoryService.recordHistoryFromAuthenticatedJobCompletion(
                toHistoryRequest(request), actorId);
    }

    private ServiceHistoryCreateRequest toHistoryRequest(JobCompletionRequest request) {
        ServiceHistoryCreateRequest historyRequest =
                new ServiceHistoryCreateRequest();

        historyRequest.setJobId(
                request.getJobId()
        );

        historyRequest.setVehicleId(
                request.getVehicleId()
        );

        historyRequest.setServiceDate(
                request.getServiceDate()
        );

        historyRequest.setOdometer(
                request.getOdometer()
        );

        historyRequest.setSummary(
                request.getSummary().trim()
        );

        historyRequest.setTechnicianId(
                request.getTechnicianId()
        );

        historyRequest.setInvoiceId(
                request.getInvoiceId()
        );

        historyRequest.setTotalCost(
                request.getTotalCost()
        );

        historyRequest.setNextServiceDate(
                request.getNextServiceDate()
        );

        return historyRequest;
    }

    // =====================================================
    // JOB AND VEHICLE ID VALIDATION
    // =====================================================

    private void validateIdentity(
            JobCompletionRequest request) {

        if (request == null) {

            throw new IllegalArgumentException(
                    "Job completion request is required"
            );
        }

        if (request.getJobId() == null ||
                request.getJobId() <= 0) {

            throw new IllegalArgumentException(
                    "Valid job ID is required"
            );
        }

        if (request.getVehicleId() == null ||
                request.getVehicleId() <= 0) {

            throw new IllegalArgumentException(
                    "Valid vehicle ID is required"
            );
        }
    }

    // =====================================================
    // JOB COMPLETION REQUEST VALIDATION
    // =====================================================

    private void validateRequest(
            JobCompletionRequest request) {

        if (request.getServiceDate() == null) {

            throw new IllegalArgumentException(
                    "Service date is required"
            );
        }

        if (request.getOdometer() == null ||
                request.getOdometer() < 0) {

            throw new IllegalArgumentException(
                    "Valid odometer reading is required"
            );
        }

        if (request.getSummary() == null ||
                request.getSummary().isBlank()) {

            throw new IllegalArgumentException(
                    "Service summary is required"
            );
        }

        if (request.getTechnicianId() == null) {

            throw new IllegalArgumentException(
                    "Valid technician ID is required"
            );
        }

        if (request.getInvoiceId() != null &&
                request.getInvoiceId() <= 0) {

            throw new IllegalArgumentException(
                    "Invoice ID must be positive"
            );
        }

        validateTotalCost(
                request.getTotalCost()
        );

        validateNextServiceDate(
                request.getServiceDate(),
                request.getNextServiceDate()
        );
    }

    // =====================================================
    // TOTAL COST VALIDATION
    // =====================================================

    private void validateTotalCost(
            BigDecimal totalCost) {

        if (totalCost == null ||
                totalCost.compareTo(BigDecimal.ZERO) < 0) {

            throw new IllegalArgumentException(
                    "Valid total cost is required"
            );
        }

        if (totalCost.compareTo(MAX_TOTAL_COST) > 0) {

            throw new IllegalArgumentException(
                    "Total cost exceeds the maximum supported value"
            );
        }

        if (totalCost.scale() > 2) {

            throw new IllegalArgumentException(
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

        if (nextServiceDate != null &&
                !nextServiceDate.isAfter(serviceDate)) {

            throw new IllegalArgumentException(
                    "Next service date must be after service date"
            );
        }
    }

    // =====================================================
    // MEMBER 03 - JOB COMPLETION REQUEST DTO
    // =====================================================

    public static class JobCompletionRequest {

        private Long jobId;

        private Long vehicleId;

        private LocalDate serviceDate;

        private Integer odometer;

        private String summary;

        private UUID technicianId;

        private Long invoiceId;

        private BigDecimal totalCost;

        private LocalDate nextServiceDate;

        // =================================================
        // CONSTRUCTOR
        // =================================================

        public JobCompletionRequest() {
        }

        // =================================================
        // GETTERS AND SETTERS
        // =================================================

        public Long getJobId() {
            return jobId;
        }

        public void setJobId(Long jobId) {
            this.jobId = jobId;
        }

        public Long getVehicleId() {
            return vehicleId;
        }

        public void setVehicleId(Long vehicleId) {
            this.vehicleId = vehicleId;
        }

        public LocalDate getServiceDate() {
            return serviceDate;
        }

        public void setServiceDate(LocalDate serviceDate) {
            this.serviceDate = serviceDate;
        }

        public Integer getOdometer() {
            return odometer;
        }

        public void setOdometer(Integer odometer) {
            this.odometer = odometer;
        }

        public String getSummary() {
            return summary;
        }

        public void setSummary(String summary) {
            this.summary = summary;
        }

        public UUID getTechnicianId() {
            return technicianId;
        }

        public void setTechnicianId(UUID technicianId) {
            this.technicianId = technicianId;
        }

        public Long getInvoiceId() {
            return invoiceId;
        }

        public void setInvoiceId(Long invoiceId) {
            this.invoiceId = invoiceId;
        }

        public BigDecimal getTotalCost() {
            return totalCost;
        }

        public void setTotalCost(BigDecimal totalCost) {
            this.totalCost = totalCost;
        }

        public LocalDate getNextServiceDate() {
            return nextServiceDate;
        }

        public void setNextServiceDate(
                LocalDate nextServiceDate) {

            this.nextServiceDate = nextServiceDate;
        }
    }
}
