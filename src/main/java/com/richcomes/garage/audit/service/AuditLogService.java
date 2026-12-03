package com.richcomes.garage.audit.service;

import com.richcomes.garage.audit.dto.AuditLogResponse;
import com.richcomes.garage.audit.entity.AuditLog;
import com.richcomes.garage.audit.repository.AuditLogRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * F4 - Cross-member Audit Logging Integration.
 *
 * Responsibilities:
 * - Record trusted backend audit events
 * - Validate actor and entity identifiers
 * - Store previous and updated values
 * - Provide read-only audit queries
 * - Support stable pagination
 *
 * Audit records are intended to be append-only.
 */
@Service
@Transactional
public class AuditLogService {

    private static final int MAX_ACTION_LENGTH = 80;

    private static final int MAX_ENTITY_TYPE_LENGTH = 80;

    private static final int MAX_IP_ADDRESS_LENGTH = 50;

    private static final int MAX_PAGE_SIZE = 100;

    private final AuditLogRepository auditLogRepository;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public AuditLogService(
            AuditLogRepository auditLogRepository) {

        this.auditLogRepository = auditLogRepository;
    }

    // =====================================================
    // F4 - RECORD AUDIT EVENT
    // =====================================================

    /**
     * Records an audit event from a trusted backend service.
     *
     * The actor must come from authenticated identity
     * or an approved system actor.
     *
     * Callers must not include credentials, tokens,
     * passwords or other secrets in audit snapshots.
     */
    public AuditLog logEvent(
            Long actorUserId,
            String action,
            String entityType,
            Long entityId,
            String oldValue,
            String newValue,
            String summary,
            String ipAddress) {

        requirePositiveId(
                actorUserId,
                "Actor user"
        );

        requirePositiveId(
                entityId,
                "Entity"
        );

        String normalizedAction =
                normalizeAction(action);

        String normalizedEntityType =
                requireText(
                        entityType,
                        "Entity type",
                        MAX_ENTITY_TYPE_LENGTH
                );

        String normalizedSummary =
                requireText(
                        summary,
                        "Summary",
                        0
                );

        String normalizedIpAddress =
                normalizeIpAddress(ipAddress);

        AuditLog log = new AuditLog();

        log.setActorUserId(actorUserId);

        log.setAction(normalizedAction);

        log.setEntityType(normalizedEntityType);

        log.setEntityId(entityId);

        log.setOldValue(oldValue);

        log.setNewValue(newValue);

        log.setSummary(normalizedSummary);

        log.setIpAddress(normalizedIpAddress);

        log.setTimestamp(LocalDateTime.now());

        return auditLogRepository.save(log);
    }

    // =====================================================
    // GET ALL AUDIT LOGS - PAGINATION
    // =====================================================

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> getAllAuditLogs(
            int page,
            int size) {

        Pageable pageable =
                createPageable(page, size);

        return auditLogRepository
                .findAll(pageable)
                .map(this::mapToResponse);
    }

    // =====================================================
    // GET AUDIT LOG BY ID
    // =====================================================

    @Transactional(readOnly = true)
    public AuditLogResponse getAuditLogById(Long id) {

        validateQueryId(id, "Audit log");

        AuditLog log =
                auditLogRepository.findById(id)

                        .orElseThrow(() ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Audit log ID "
                                                + id
                                                + " not found"
                                )
                        );

        return mapToResponse(log);
    }

    // =====================================================
    // GET AUDIT LOGS BY ENTITY
    // =====================================================

    @Transactional(readOnly = true)
    public List<AuditLogResponse> getAuditLogsByEntity(
            String entityType,
            Long entityId) {

        validateQueryId(
                entityId,
                "Entity"
        );

        String normalizedType =
                validateQueryText(
                        entityType,
                        "Entity type",
                        MAX_ENTITY_TYPE_LENGTH
                );

        return auditLogRepository

                .findByEntityTypeAndEntityIdOrderByTimestampDesc(
                        normalizedType,
                        entityId
                )

                .stream()

                .map(this::mapToResponse)

                .toList();
    }

    // =====================================================
    // GET AUDIT LOGS BY ACTOR
    // =====================================================

    @Transactional(readOnly = true)
    public List<AuditLogResponse> getAuditLogsByActor(
            Long actorUserId) {

        validateQueryId(
                actorUserId,
                "Actor user"
        );

        return auditLogRepository

                .findByActorUserIdOrderByTimestampDesc(
                        actorUserId
                )

                .stream()

                .map(this::mapToResponse)

                .toList();
    }

    // =====================================================
    // GET AUDIT LOGS BY ACTION
    // =====================================================

    @Transactional(readOnly = true)
    public List<AuditLogResponse> getAuditLogsByAction(
            String action) {

        String normalizedAction =
                validateQueryAction(action);

        return auditLogRepository

                .findByActionOrderByTimestampDesc(
                        normalizedAction
                )

                .stream()

                .map(this::mapToResponse)

                .toList();
    }

    // =====================================================
    // GET AUDIT LOGS BY DATE RANGE
    // =====================================================

    @Transactional(readOnly = true)
    public List<AuditLogResponse> getAuditLogsByDateRange(
            LocalDateTime start,
            LocalDateTime end) {

        validateDateRange(start, end);

        return auditLogRepository

                .findByTimestampBetweenOrderByTimestampDesc(
                        start,
                        end
                )

                .stream()

                .map(this::mapToResponse)

                .toList();
    }

    // =====================================================
    // PAGINATED ENTITY FILTER
    // =====================================================

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> getAuditLogsByEntity(
            String entityType,
            Long entityId,
            int page,
            int size) {

        validateQueryId(
                entityId,
                "Entity"
        );

        String normalizedType =
                validateQueryText(
                        entityType,
                        "Entity type",
                        MAX_ENTITY_TYPE_LENGTH
                );

        Pageable pageable =
                createPageable(page, size);

        return auditLogRepository

                .findByEntityTypeAndEntityIdOrderByTimestampDescIdDesc(
                        normalizedType,
                        entityId,
                        pageable
                )

                .map(this::mapToResponse);
    }

    // =====================================================
    // PAGINATED ACTOR FILTER
    // =====================================================

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> getAuditLogsByActor(
            Long actorUserId,
            int page,
            int size) {

        validateQueryId(
                actorUserId,
                "Actor user"
        );

        Pageable pageable =
                createPageable(page, size);

        return auditLogRepository

                .findByActorUserIdOrderByTimestampDescIdDesc(
                        actorUserId,
                        pageable
                )

                .map(this::mapToResponse);
    }

    // =====================================================
    // PAGINATED ACTION FILTER
    // =====================================================

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> getAuditLogsByAction(
            String action,
            int page,
            int size) {

        String normalizedAction =
                validateQueryAction(action);

        Pageable pageable =
                createPageable(page, size);

        return auditLogRepository

                .findByActionOrderByTimestampDescIdDesc(
                        normalizedAction,
                        pageable
                )

                .map(this::mapToResponse);
    }

    // =====================================================
    // PAGINATED DATE RANGE FILTER
    // =====================================================

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> getAuditLogsByDateRange(
            LocalDateTime start,
            LocalDateTime end,
            int page,
            int size) {

        validateDateRange(start, end);

        Pageable pageable =
                createPageable(page, size);

        return auditLogRepository

                .findByTimestampBetweenOrderByTimestampDescIdDesc(
                        start,
                        end,
                        pageable
                )

                .map(this::mapToResponse);
    }

    // =====================================================
    // GET LATEST 100 AUDIT LOGS
    // =====================================================

    @Transactional(readOnly = true)
    public List<AuditLogResponse> getLatestAuditLogs() {

        return auditLogRepository

                .findTop100ByOrderByTimestampDescIdDesc()

                .stream()

                .map(this::mapToResponse)

                .toList();
    }

    // =====================================================
    // INTERNAL POSITIVE ID VALIDATION
    // =====================================================

    private void requirePositiveId(
            Long id,
            String name) {

        if (id == null || id <= 0) {

            throw new IllegalArgumentException(
                    name + " ID must be positive"
            );
        }
    }

    // =====================================================
    // INTERNAL TEXT VALIDATION
    // =====================================================

    private String requireText(
            String value,
            String name,
            int maxLength) {

        if (value == null || value.isBlank()) {

            throw new IllegalArgumentException(
                    name + " is required"
            );
        }

        String clean = value.trim();

        if (maxLength > 0
                && clean.length() > maxLength) {

            throw new IllegalArgumentException(
                    name + " cannot exceed "
                            + maxLength
                            + " characters"
            );
        }

        return clean;
    }

    // =====================================================
    // ACTION NORMALIZATION
    // =====================================================

    private String normalizeAction(String action) {

        String normalizedAction =
                requireText(
                        action,
                        "Action",
                        MAX_ACTION_LENGTH
                ).toUpperCase(Locale.ROOT);

        // Uppercase conversion can increase string length.

        if (normalizedAction.length()
                > MAX_ACTION_LENGTH) {

            throw new IllegalArgumentException(
                    "Action cannot exceed "
                            + MAX_ACTION_LENGTH
                            + " characters"
            );
        }

        return normalizedAction;
    }

    // =====================================================
    // IP ADDRESS VALIDATION
    // =====================================================

    private String normalizeIpAddress(
            String ipAddress) {

        if (ipAddress == null || ipAddress.isBlank()) {
            return null;
        }

        String clean = ipAddress.trim();

        if (clean.length() > MAX_IP_ADDRESS_LENGTH) {

            throw new IllegalArgumentException(
                    "IP address cannot exceed "
                            + MAX_IP_ADDRESS_LENGTH
                            + " characters"
            );
        }

        return clean;
    }

    // =====================================================
    // HTTP QUERY ID VALIDATION
    // =====================================================

    private void validateQueryId(
            Long id,
            String name) {

        try {

            requirePositiveId(id, name);

        } catch (IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage()
            );
        }
    }

    // =====================================================
    // HTTP QUERY TEXT VALIDATION
    // =====================================================

    private String validateQueryText(
            String value,
            String name,
            int maxLength) {

        try {

            return requireText(
                    value,
                    name,
                    maxLength
            );

        } catch (IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage()
            );
        }
    }

    private String validateQueryAction(String action) {

        try {

            return normalizeAction(action);

        } catch (IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    exception.getMessage()
            );
        }
    }

    // =====================================================
    // DATE RANGE VALIDATION
    // =====================================================

    private void validateDateRange(
            LocalDateTime start,
            LocalDateTime end) {

        if (start == null
                || end == null
                || start.isAfter(end)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid date range"
            );
        }
    }

    // =====================================================
    // PAGINATION AND STABLE SORTING
    // =====================================================

    private Pageable createPageable(
            int page,
            int size) {

        if (page < 0
                || size < 1
                || size > MAX_PAGE_SIZE) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page must be >= 0 and size between 1 and "
                            + MAX_PAGE_SIZE
            );
        }

        return PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Direction.DESC,
                        "timestamp",
                        "id"
                )
        );
    }

    // =====================================================
    // ENTITY TO RESPONSE DTO
    // =====================================================

    public AuditLogResponse mapToResponse(AuditLog log) {

        AuditLogResponse response =
                new AuditLogResponse();

        response.setId(log.getId());

        response.setActorUserId(log.getActorUserId());

        response.setAction(log.getAction());

        response.setEntityType(log.getEntityType());

        response.setEntityId(log.getEntityId());

        response.setOldValue(log.getOldValue());

        response.setNewValue(log.getNewValue());

        response.setSummary(log.getSummary());

        response.setTimestamp(log.getTimestamp());

        response.setIpAddress(log.getIpAddress());

        return response;
    }
}
