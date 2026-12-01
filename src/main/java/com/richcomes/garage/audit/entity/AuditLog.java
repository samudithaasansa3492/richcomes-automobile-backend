package com.richcomes.garage.audit.entity;

import jakarta.persistence.*;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * F4 - Cross-member Audit Logging Integration.
 *
 * Stores security and important business action history.
 *
 * Responsibilities:
 * - Record the responsible actor
 * - Record actions and affected entities
 * - Store previous and updated values
 * - Support investigations and accountability
 *
 * Audit records are intended to be append-only.
 */
@Entity
@Table(name = "audit_logs", schema = "garage")
public class AuditLog {

    // =====================================================
    // PRIMARY KEY
    // =====================================================

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // =====================================================
    // ACTOR INFORMATION
    // =====================================================

    @NotNull
    @Positive
    @Column(
            name = "actor_user_id",
            nullable = false,
            updatable = false
    )
    private Long actorUserId;

    // =====================================================
    // ACTION INFORMATION
    // =====================================================

    @NotBlank
    @Size(max = 80)
    @Column(
            nullable = false,
            length = 80,
            updatable = false
    )
    private String action;

    // =====================================================
    // ENTITY INFORMATION
    // =====================================================

    @NotBlank
    @Size(max = 80)
    @Column(
            name = "entity_type",
            nullable = false,
            length = 80,
            updatable = false
    )
    private String entityType;

    @NotNull
    @Positive
    @Column(
            name = "entity_id",
            nullable = false,
            updatable = false
    )
    private Long entityId;

    // =====================================================
    // AUDIT SNAPSHOTS
    // =====================================================

    @Column(
            name = "old_value",
            columnDefinition = "TEXT",
            updatable = false
    )
    private String oldValue;

    @Column(
            name = "new_value",
            columnDefinition = "TEXT",
            updatable = false
    )
    private String newValue;

    // =====================================================
    // AUDIT DESCRIPTION
    // =====================================================

    @NotBlank
    @Column(
            columnDefinition = "TEXT",
            nullable = false,
            updatable = false
    )
    private String summary;

    // =====================================================
    // EVENT TIMESTAMP
    // =====================================================

    @Column(
            nullable = false,
            updatable = false
    )
    private LocalDateTime timestamp;

    // =====================================================
    // REQUEST NETWORK INFORMATION
    // =====================================================

    @Size(max = 50)
    @Column(
            name = "ip_address",
            length = 50,
            updatable = false
    )
    private String ipAddress;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public AuditLog() {
    }

    // =====================================================
    // ENTITY LIFECYCLE
    // =====================================================

    @PrePersist
    protected void onCreate() {

        if (this.timestamp == null) {

            this.timestamp = LocalDateTime.now();
        }
    }

    // =====================================================
    // GETTERS AND SETTERS
    // =====================================================

    public Long getId() {
        return id;
    }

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

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }
}
