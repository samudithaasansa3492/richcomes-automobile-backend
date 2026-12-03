package com.richcomes.garage.audit.controller;

import com.richcomes.garage.audit.dto.AuditLogResponse;
import com.richcomes.garage.audit.service.AuditLogService;

import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

/**
 * F4 - Cross-member Audit Logging Integration.
 *
 * Provides read-only access to audit records.
 *
 * Audit records must be created internally
 * by trusted backend services.
 *
 * Endpoint authorization must be enforced by
 * the existing Spring Security configuration.
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditLogController {

    private final AuditLogService auditLogService;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public AuditLogController(
            AuditLogService auditLogService) {

        this.auditLogService = auditLogService;
    }

    // =====================================================
    // GET ALL AUDIT LOGS
    // =====================================================

    @GetMapping
    public ResponseEntity<Page<AuditLogResponse>>
    getAllAuditLogs(

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "10")
            int size) {

        validatePagination(page, size);

        return ResponseEntity.ok(
                auditLogService.getAllAuditLogs(
                        page,
                        size
                )
        );
    }

    // =====================================================
    // GET AUDIT LOG BY ID
    // =====================================================

    @GetMapping("/{id}")
    public ResponseEntity<AuditLogResponse>
    getAuditLogById(

            @PathVariable Long id) {

        validateId(id, "Audit log");

        return ResponseEntity.ok(
                auditLogService.getAuditLogById(id)
        );
    }

    // =====================================================
    // GET AUDIT LOGS BY ENTITY
    // =====================================================

    @GetMapping("/entity/{entityType}/{entityId}")
    public ResponseEntity<List<AuditLogResponse>>
    getAuditLogsByEntity(

            @PathVariable String entityType,

            @PathVariable Long entityId) {

        validateId(entityId, "Entity");

        validateText(entityType, "Entity type");

        return ResponseEntity.ok(
                auditLogService.getAuditLogsByEntity(
                        entityType.trim(),
                        entityId
                )
        );
    }

    // =====================================================
    // GET AUDIT LOGS BY DATE RANGE
    // =====================================================

    @GetMapping("/date-range")
    public ResponseEntity<List<AuditLogResponse>>
    getAuditLogsByDateRange(

            @RequestParam
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE_TIME
            )
            LocalDateTime start,

            @RequestParam
            @DateTimeFormat(
                    iso = DateTimeFormat.ISO.DATE_TIME
            )
            LocalDateTime end) {

        if (start == null || end == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Start date and end date are required"
            );
        }

        if (start.isAfter(end)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Start date cannot be after end date"
            );
        }

        return ResponseEntity.ok(
                auditLogService.getAuditLogsByDateRange(
                        start,
                        end
                )
        );
    }

    // =====================================================
    // GET AUDIT LOGS BY ACTOR
    // =====================================================

    @GetMapping("/actor/{actorUserId}")
    public ResponseEntity<List<AuditLogResponse>>
    getAuditLogsByActor(

            @PathVariable Long actorUserId) {

        validateId(actorUserId, "Actor user");

        return ResponseEntity.ok(
                auditLogService.getAuditLogsByActor(
                        actorUserId
                )
        );
    }

    // =====================================================
    // GET AUDIT LOGS BY ACTION
    // =====================================================

    @GetMapping("/action/{action}")
    public ResponseEntity<List<AuditLogResponse>>
    getAuditLogsByAction(

            @PathVariable String action) {

        validateText(action, "Action");

        return ResponseEntity.ok(
                auditLogService.getAuditLogsByAction(
                        action.trim()
                )
        );
    }

    // =====================================================
    // PAGINATION VALIDATION
    // =====================================================

    private void validatePagination(
            int page,
            int size) {

        if (page < 0 || size < 1 || size > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page must be >= 0 and size must "
                            + "be between 1 and 100"
            );
        }
    }

    // =====================================================
    // POSITIVE ID VALIDATION
    // =====================================================

    private void validateId(
            Long id,
            String fieldName) {

        if (id == null || id <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    fieldName + " ID must be positive"
            );
        }
    }

    // =====================================================
    // TEXT VALIDATION
    // =====================================================

    private void validateText(
            String value,
            String fieldName) {

        if (value == null || value.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    fieldName + " cannot be blank"
            );
        }
    }
}
