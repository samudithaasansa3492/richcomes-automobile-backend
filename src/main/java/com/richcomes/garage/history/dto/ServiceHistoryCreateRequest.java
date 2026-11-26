package com.richcomes.garage.history.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

public class ServiceHistoryCreateRequest {

    // =====================================================
    // VEHICLE AND JOB INFORMATION
    // =====================================================

    @NotNull(message = "Vehicle ID is required")
    @Positive(message = "Vehicle ID must be positive")
    private Long vehicleId;

    @NotNull(message = "Job ID is required")
    @Positive(message = "Job ID must be positive")
    private Long jobId;

    // =====================================================
    // SERVICE INFORMATION
    // =====================================================

    @NotNull(message = "Service date is required")
    private LocalDate serviceDate;

    @NotNull(message = "Odometer reading is required")
    @Min(
            value = 0,
            message = "Odometer cannot be negative"
    )
    private Integer odometer;

    @NotBlank(message = "Service summary cannot be blank")
    private String summary;

    // =====================================================
    // TECHNICIAN INFORMATION
    // =====================================================

    @NotNull(message = "Technician ID is required")
    @Positive(message = "Technician ID must be positive")
    private Long technicianId;

    // =====================================================
    // BILLING INFORMATION
    // =====================================================

    @Positive(message = "Invoice ID must be positive")
    private Long invoiceId;

    @NotNull(message = "Total cost is required")
    @DecimalMin(
            value = "0.0",
            inclusive = true,
            message = "Total cost cannot be negative"
    )
    private BigDecimal totalCost;

    // =====================================================
    // SERVICE REMINDER INFORMATION
    // =====================================================

    private LocalDate nextServiceDate;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ServiceHistoryCreateRequest() {
    }

    // =====================================================
    // CROSS-FIELD DATE VALIDATION
    // =====================================================

    @JsonIgnore
    @AssertTrue(
            message = "Next service date must be after the service date"
    )
    public boolean isNextServiceDateValid() {

        if (nextServiceDate == null ||
                serviceDate == null) {

            return true;
        }

        return nextServiceDate.isAfter(serviceDate);
    }

    // =====================================================
    // GETTERS AND SETTERS
    // =====================================================

    public Long getVehicleId() {
        return vehicleId;
    }

    public void setVehicleId(Long vehicleId) {
        this.vehicleId = vehicleId;
    }

    public Long getJobId() {
        return jobId;
    }

    public void setJobId(Long jobId) {
        this.jobId = jobId;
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

    public Long getTechnicianId() {
        return technicianId;
    }

    public void setTechnicianId(Long technicianId) {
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

    public void setNextServiceDate(LocalDate nextServiceDate) {
        this.nextServiceDate = nextServiceDate;
    }
}
