package com.richcomes.garage.notification.entity;

import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationStatus;
import com.richcomes.garage.notification.enums.NotificationType;
import com.richcomes.garage.notification.enums.NotificationDeliveryStatus;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Notification entity.
 *
 * Responsibilities:
 * - Store appointment notifications
 * - Store service reminders
 * - Store SMS and email notifications
 * - Track submission status
 * - Track retry attempts
 * - Track actual provider delivery status
 */
@Entity
@Table(name = "notifications", schema = "garage")
public class Notification {

    // =====================================================
    // PRIMARY KEY
    // =====================================================

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    // =====================================================
    // RELATED ENTITIES
    // =====================================================

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "vehicle_id")
    private Long vehicleId;

    @Column(name = "appointment_id")
    private Long appointmentId;

    // =====================================================
    // NOTIFICATION INFORMATION
    // =====================================================

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 50)
    private NotificationType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 20)
    private NotificationChannel channel;

    @Column(name = "recipient", length = 150)
    private String recipient;

    @Column(
            name = "message",
            columnDefinition = "TEXT",
            nullable = false
    )
    private String message;

    // =====================================================
    // APPLICATION SUBMISSION STATUS
    // =====================================================

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private NotificationStatus status =
            NotificationStatus.PENDING;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(
            name = "failure_reason",
            columnDefinition = "TEXT"
    )
    private String failureReason;

    // =====================================================
    // AUDIT TIMESTAMPS
    // =====================================================

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // =====================================================
    // RETRY TRACKING
    // =====================================================

    @Column(name = "retry_count", nullable = false)
    private int retryCount = 0;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Column(name = "provider_message_id", length = 100)
    private String providerMessageId;

    // =====================================================
    // B03 - PROVIDER DELIVERY TRACKING
    // =====================================================

    @Enumerated(EnumType.STRING)
    @Column(
            name = "delivery_status",
            nullable = false,
            length = 30
    )
    private NotificationDeliveryStatus deliveryStatus =
            NotificationDeliveryStatus.UNKNOWN;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "provider_error_code", length = 100)
    private String providerErrorCode;

    @Column(name = "last_callback_at")
    private Instant lastCallbackAt;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public Notification() {
    }

    // =====================================================
    // JPA LIFECYCLE CALLBACKS
    // =====================================================

    @PrePersist
    protected void onCreate() {

        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();

        if (this.status == null) {

            this.status =
                    NotificationStatus.PENDING;
        }

        if (this.deliveryStatus == null) {

            this.deliveryStatus =
                    NotificationDeliveryStatus.UNKNOWN;
        }
    }

    @PreUpdate
    protected void onUpdate() {

        this.updatedAt = LocalDateTime.now();
    }

    // =====================================================
    // PRIMARY KEY
    // =====================================================

    public Long getId() {
        return id;
    }

    // =====================================================
    // RELATED ENTITIES
    // =====================================================

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public Long getVehicleId() {
        return vehicleId;
    }

    public void setVehicleId(Long vehicleId) {
        this.vehicleId = vehicleId;
    }

    public Long getAppointmentId() {
        return appointmentId;
    }

    public void setAppointmentId(Long appointmentId) {
        this.appointmentId = appointmentId;
    }

    // =====================================================
    // NOTIFICATION INFORMATION
    // =====================================================

    public NotificationType getType() {
        return type;
    }

    public void setType(NotificationType type) {
        this.type = type;
    }

    public NotificationChannel getChannel() {
        return channel;
    }

    public void setChannel(NotificationChannel channel) {
        this.channel = channel;
    }

    public String getRecipient() {
        return recipient;
    }

    public void setRecipient(String recipient) {
        this.recipient = recipient;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    // =====================================================
    // APPLICATION SUBMISSION STATUS
    // =====================================================

    public NotificationStatus getStatus() {
        return status;
    }

    public void setStatus(NotificationStatus status) {
        this.status = status;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }

    public void setSentAt(LocalDateTime sentAt) {
        this.sentAt = sentAt;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    // =====================================================
    // AUDIT TIMESTAMPS
    // =====================================================

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    // =====================================================
    // RETRY TRACKING
    // =====================================================

    public int getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(int retryCount) {
        this.retryCount = retryCount;
    }

    public Instant getNextRetryAt() {
        return nextRetryAt;
    }

    public void setNextRetryAt(Instant nextRetryAt) {
        this.nextRetryAt = nextRetryAt;
    }

    public String getProviderMessageId() {
        return providerMessageId;
    }

    public void setProviderMessageId(
            String providerMessageId) {

        this.providerMessageId = providerMessageId;
    }

    // =====================================================
    // B03 - PROVIDER DELIVERY TRACKING
    // =====================================================

    public NotificationDeliveryStatus getDeliveryStatus() {

        return deliveryStatus;
    }

    public void setDeliveryStatus(
            NotificationDeliveryStatus deliveryStatus) {

        this.deliveryStatus = deliveryStatus;
    }

    public Instant getDeliveredAt() {

        return deliveredAt;
    }

    public void setDeliveredAt(Instant deliveredAt) {

        this.deliveredAt = deliveredAt;
    }

    public String getProviderErrorCode() {

        return providerErrorCode;
    }

    public void setProviderErrorCode(
            String providerErrorCode) {

        this.providerErrorCode = providerErrorCode;
    }

    public Instant getLastCallbackAt() {

        return lastCallbackAt;
    }

    public void setLastCallbackAt(
            Instant lastCallbackAt) {

        this.lastCallbackAt = lastCallbackAt;
    }
}
