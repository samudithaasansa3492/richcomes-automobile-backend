package com.richcomes.garage.reminder.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Request DTO for creating a service reminder.
 */
public class ServiceReminderCreateRequest {

    // =====================================================
    // VEHICLE AND CUSTOMER REFERENCES
    // =====================================================

    @NotNull(message = "Vehicle ID is required")
    @Positive(message = "Vehicle ID must be positive")
    private Long vehicleId;

    @NotNull(message = "Customer ID is required")
    @Positive(message = "Customer ID must be positive")
    private Long customerId;

    // =====================================================
    // OPTIONAL SERVICE HISTORY REFERENCE
    // =====================================================

    @Positive(message = "Service history ID must be positive")
    private Long serviceHistoryId;

    // =====================================================
    // REMINDER SCHEDULE
    // =====================================================

    @NotNull(message = "Next service date is required")
    private LocalDate nextServiceDate;

    @NotNull(message = "Reminder date is required")
    private LocalDate reminderDate;

    // =====================================================
    // REMINDER MESSAGE
    // =====================================================

    @NotBlank(message = "Reminder message cannot be blank")
    @Size(
            max = 1600,
            message = "Reminder message cannot exceed 1600 characters"
    )
    private String message;

    // =====================================================
    // OPTIONAL AI SUGGESTED DATE
    // =====================================================

    private LocalDate aiSuggestedDate;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ServiceReminderCreateRequest() {
    }

    // =====================================================
    // CROSS-FIELD DATE VALIDATION
    // =====================================================

    @JsonIgnore
    @AssertTrue(
            message = "Reminder date must be exactly 7 days before next service date"
    )
    public boolean isReminderScheduleValid() {

        if (nextServiceDate == null || reminderDate == null) {
            return true;
        }

        return reminderDate.equals(
                nextServiceDate.minusDays(7)
        );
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

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public Long getServiceHistoryId() {
        return serviceHistoryId;
    }

    public void setServiceHistoryId(Long serviceHistoryId) {
        this.serviceHistoryId = serviceHistoryId;
    }

    public LocalDate getNextServiceDate() {
        return nextServiceDate;
    }

    public void setNextServiceDate(LocalDate nextServiceDate) {
        this.nextServiceDate = nextServiceDate;
    }

    public LocalDate getReminderDate() {
        return reminderDate;
    }

    public void setReminderDate(LocalDate reminderDate) {
        this.reminderDate = reminderDate;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public LocalDate getAiSuggestedDate() {
        return aiSuggestedDate;
    }

    public void setAiSuggestedDate(LocalDate aiSuggestedDate) {
        this.aiSuggestedDate = aiSuggestedDate;
    }
}
