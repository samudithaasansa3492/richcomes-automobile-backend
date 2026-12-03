package com.richcomes.garage.history.entity;

import jakarta.persistence.*;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.time.LocalDateTime;

/**
 * Permanent service history generated from completed jobs.
 */
@Entity
@Table(name = "service_history", schema = "garage")
public class ServiceHistory {

    // =====================================================
    // PRIMARY KEY
    // =====================================================

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // =====================================================
    // VEHICLE AND JOB REFERENCES
    // =====================================================

    @NotNull
    @Positive
    @Column(name = "vehicle_id", nullable = false)
    private Long vehicleId;

    @NotNull
    @Positive
    @Column(
            name = "job_id",
            nullable = false,
            unique = true
    )
    private Long jobId;

    // =====================================================
    // SERVICE INFORMATION
    // =====================================================

    @NotNull
    @Column(name = "service_date", nullable = false)
    private LocalDate serviceDate;

    @NotNull
    @Min(
            value = 0,
            message = "Odometer cannot be negative"
    )
    @Column(name = "odometer", nullable = false)
    private Integer odometer;

    @NotBlank(message = "Service summary cannot be blank")
    @Column(
            name = "summary",
            columnDefinition = "TEXT",
            nullable = false
    )
    private String summary;

    // =====================================================
    // TECHNICIAN INFORMATION
    // =====================================================

    @NotNull
    @Column(name = "technician_id", nullable = false)
    private UUID technicianId;

    // =====================================================
    // BILLING INFORMATION
    // =====================================================

    @Positive
    @Column(name = "invoice_id")
    private Long invoiceId;

    @NotNull
    @DecimalMin(
            value = "0.0",
            inclusive = true,
            message = "Total cost cannot be negative"
    )
    @Digits(
            integer = 10,
            fraction = 2,
            message = "Total cost must fit precision 12 and scale 2"
    )
    @Column(
            name = "total_cost",
            precision = 12,
            scale = 2,
            nullable = false
    )
    private BigDecimal totalCost;

    // =====================================================
    // NEXT SERVICE REMINDER
    // =====================================================

    @Column(name = "next_service_date")
    private LocalDate nextServiceDate;

    // =====================================================
    // RECORD TIMESTAMPS
    // =====================================================

    @Column(
            name = "created_at",
            nullable = false,
            updatable = false
    )
    private LocalDateTime createdAt;

    @Column(
            name = "updated_at",
            nullable = false
    )
    private LocalDateTime updatedAt;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ServiceHistory() {
    }

    // =====================================================
    // ENTITY LIFECYCLE
    // =====================================================

    @PrePersist
    protected void onCreate() {

        LocalDateTime now = LocalDateTime.now();

        this.createdAt = now;

        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {

        this.updatedAt = LocalDateTime.now();
    }

    // =====================================================
    // GETTERS AND SETTERS
    // =====================================================

    public Long getId() {
        return id;
    }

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

    public void setNextServiceDate(LocalDate nextServiceDate) {
        this.nextServiceDate = nextServiceDate;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
