package com.richcomes.garage.audit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Internal request DTO for creating audit log records.
 *
 * F4 - Cross-member audit logging integration.
 *
 * Actor identity must be obtained from a trusted
 * authentication context or an approved system actor.
 */
public class AuditLogCreateRequest {

    // =====================================================
    // ACTOR INFORMATION
    // =====================================================

    @NotNull(message = "Actor user ID is required")
    @Positive(message = "Actor user ID must be positive")
    private Long actorUserId;

    // =====================================================
    // ACTION INFORMATION
    // =====================================================

    @NotBlank(message = "Action code is required")
    private String action;

    @NotBlank(message = "Entity type is required")
    private String entityType;

    @NotNull(message = "Entity ID is required")
    @Positive(message = "Entity ID must be positive")
    private Long entityId;

    // =====================================================
    // PREVIOUS AND UPDATED VALUES
    // =====================================================

    private String oldValue;

    private String newValue;

    // =====================================================
    // AUDIT DESCRIPTION
    // =====================================================

    @NotBlank(message = "Summary cannot be blank")
    private String summary;

    // =====================================================
    // REQUEST INFORMATION
    // =====================================================

    private String ipAddress;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public AuditLogCreateRequest() {
    }

    // =====================================================
    // GETTERS AND SETTERS
    // =====================================================

    public Long getActorUserId() {
        return actorUserId;
    }

    public void setActorUserId(Long actorUserId) {
        this.actorUserId = actorUserId;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getEntityType() {
        return entityType;
    }

    public void setEntityType(String entityType) {
        this.entityType = entityType;
    }

    public Long getEntityId() {
        return entityId;
    }

    public void setEntityId(Long entityId) {
        this.entityId = entityId;
    }

    public String getOldValue() {
        return oldValue;
    }

    public void setOldValue(String oldValue) {
        this.oldValue = oldValue;
    }

    public String getNewValue() {
        return newValue;
    }

    public void setNewValue(String newValue) {
        this.newValue = newValue;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }
}
