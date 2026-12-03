package com.richcomes.garage.reminder.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Request DTO for partially updating an existing
 * service reminder.
 *
 * All fields are optional.
 * Existing values are preserved when fields are null.
 */
public class ServiceReminderUpdateRequest {

    // =====================================================
    // REMINDER SCHEDULE
    // =====================================================

    private LocalDate nextServiceDate;

    private LocalDate reminderDate;

    // =====================================================
    // REMINDER MESSAGE
    // =====================================================

    @Pattern(
            regexp = "(?s).*\\S.*",
            message = "Reminder message cannot be blank"
    )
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

    public ServiceReminderUpdateRequest() {
    }

    // =====================================================
    // CROSS-FIELD DATE VALIDATION
    // =====================================================

    @JsonIgnore
    @AssertTrue(
            message = "Reminder date must be exactly 7 days before next service date"
    )
    public boolean isReminderScheduleValid() {

        // Partial updates are allowed.
        // The service validates the final combined dates.

        if (nextServiceDate == null ||
                reminderDate == null) {

            return true;
        }

        return reminderDate.equals(
                nextServiceDate.minusDays(7)
        );
    }

    // =====================================================
    // GETTERS AND SETTERS
    // =====================================================

    public LocalDate getNextServiceDate() {
        return nextServiceDate;
    }

    public void setNextServiceDate(
            LocalDate nextServiceDate) {

        this.nextServiceDate = nextServiceDate;
    }

    public LocalDate getReminderDate() {
        return reminderDate;
    }

    public void setReminderDate(
            LocalDate reminderDate) {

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

    public void setAiSuggestedDate(
            LocalDate aiSuggestedDate) {

        this.aiSuggestedDate = aiSuggestedDate;
    }
}
