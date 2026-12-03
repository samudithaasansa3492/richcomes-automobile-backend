package com.richcomes.garage.reminder.entity;

import com.richcomes.garage.reminder.enums.ServiceReminderStatus;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Represents a scheduled vehicle service reminder.
 *
 * Responsibilities:
 * - Store vehicle and customer references
 * - Associate reminders with service history
 * - Store service and reminder dates
 * - Track reminder lifecycle
 * - Associate queued notifications
 * - Store optional AI suggested dates
 * - Maintain creation and modification timestamps
 */
@Entity
@Table(name = "service_reminders", schema = "garage")
public class ServiceReminder {

    // =====================================================
    // PRIMARY KEY
    // =====================================================

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // =====================================================
    // VEHICLE AND CUSTOMER REFERENCES
    // =====================================================

    @NotNull
    @Positive
    @Column(name = "vehicle_id", nullable = false)
    private Long vehicleId;

    @NotNull
    @Positive
    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    // =====================================================
    // SERVICE HISTORY REFERENCE
    // =====================================================

    @Positive
    @Column(name = "service_history_id")
    private Long serviceHistoryId;

    // =====================================================
    // REMINDER SCHEDULE
    // =====================================================

    @NotNull
    @Column(name = "next_service_date", nullable = false)
    private LocalDate nextServiceDate;

    @NotNull
    @Column(name = "reminder_date", nullable = false)
    private LocalDate reminderDate;

    // =====================================================
    // REMINDER STATUS
    // =====================================================

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ServiceReminderStatus status =
            ServiceReminderStatus.PENDING;

    // =====================================================
    // REMINDER MESSAGE
    // =====================================================

    @NotBlank(message = "Reminder message cannot be blank")
    @Column(columnDefinition = "TEXT", nullable = false)
    private String message;

    // =====================================================
    // NOTIFICATION REFERENCE
    // =====================================================

    @Positive
    @Column(name = "notification_id")
    private Long notificationId;

    // =====================================================
    // AI SUGGESTED SERVICE DATE
    // =====================================================

    @Column(name = "ai_suggested_date")
    private LocalDate aiSuggestedDate;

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

    public ServiceReminder() {
    }

    // =====================================================
    // ENTITY LIFECYCLE
    // =====================================================

    @PrePersist
    protected void onCreate() {

        LocalDateTime now = LocalDateTime.now();

        this.createdAt = now;
        this.updatedAt = now;

        if (this.status == null) {

            this.status =
                    ServiceReminderStatus.PENDING;
        }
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

    public ServiceReminderStatus getStatus() {
        return status;
    }

    public void setStatus(ServiceReminderStatus status) {
        this.status = status;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Long getNotificationId() {
        return notificationId;
    }

    public void setNotificationId(Long notificationId) {
        this.notificationId = notificationId;
    }

    public LocalDate getAiSuggestedDate() {
        return aiSuggestedDate;
    }

    public void setAiSuggestedDate(LocalDate aiSuggestedDate) {
        this.aiSuggestedDate = aiSuggestedDate;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
