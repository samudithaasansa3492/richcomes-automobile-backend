package com.richcomes.garage.notification.dto;

import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationStatus;
import com.richcomes.garage.notification.enums.NotificationType;
import com.richcomes.garage.notification.enums.NotificationDeliveryStatus;

import java.time.Instant;
import java.time.LocalDateTime;

public class NotificationResponse {

    private Long id;
    private Long customerId;
    private Long vehicleId;
    private Long appointmentId;

    private NotificationType type;
    private NotificationChannel channel;

    private String recipient;
    private String message;

    private NotificationStatus status;

    private LocalDateTime sentAt;
    private String failureReason;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    // Retry tracking

    private int retryCount;
    private Instant nextRetryAt;
    private String providerMessageId;

    // Provider delivery tracking - B03

    private NotificationDeliveryStatus deliveryStatus;
    private Instant deliveredAt;
    private String providerErrorCode;
    private Instant lastCallbackAt;

    public NotificationResponse() {
    }

    // =====================================================
    // BASIC INFORMATION
    // =====================================================

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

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
    // NOTIFICATION STATUS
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

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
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

    public void setProviderMessageId(String providerMessageId) {
        this.providerMessageId = providerMessageId;
    }

    // =====================================================
    // PROVIDER DELIVERY TRACKING - B03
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

    public void setProviderErrorCode(String providerErrorCode) {
        this.providerErrorCode = providerErrorCode;
    }

    public Instant getLastCallbackAt() {
        return lastCallbackAt;
    }

    public void setLastCallbackAt(Instant lastCallbackAt) {
        this.lastCallbackAt = lastCallbackAt;
    }
}
