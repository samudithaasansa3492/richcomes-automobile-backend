package com.richcomes.garage.audit.repository;

import com.richcomes.garage.audit.entity.AuditLog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface AuditLogRepository
        extends JpaRepository<AuditLog, Long> {

    // =====================================================
    // GET AUDIT LOGS BY ENTITY
    // =====================================================

    List<AuditLog>
    findByEntityTypeAndEntityIdOrderByTimestampDesc(
            String entityType,
            Long entityId
    );

    // =====================================================
    // GET AUDIT LOGS BY ACTOR
    // =====================================================

    List<AuditLog> findByActorUserIdOrderByTimestampDesc(
            Long actorUserId
    );

    // =====================================================
    // GET AUDIT LOGS BY ACTION
    // =====================================================

    List<AuditLog> findByActionOrderByTimestampDesc(
            String action
    );

    // =====================================================
    // GET AUDIT LOGS BY DATE RANGE
    // =====================================================

    List<AuditLog> findByTimestampBetweenOrderByTimestampDesc(
            LocalDateTime start,
            LocalDateTime end
    );

    // =====================================================
    // GET LATEST 100 AUDIT LOGS
    // =====================================================

    List<AuditLog> findTop100ByOrderByTimestampDesc();

    // =====================================================
    // STABLE PAGINATION
    // =====================================================

    Page<AuditLog> findAllByOrderByTimestampDescIdDesc(
            Pageable pageable
    );

    // =====================================================
    // PAGINATED ENTITY FILTER
    // =====================================================

    Page<AuditLog>
    findByEntityTypeAndEntityIdOrderByTimestampDescIdDesc(
            String entityType,
            Long entityId,
            Pageable pageable
    );

    // =====================================================
    // PAGINATED ACTOR FILTER
    // =====================================================

    Page<AuditLog>
    findByActorUserIdOrderByTimestampDescIdDesc(
            Long actorUserId,
            Pageable pageable
    );

    // =====================================================
    // PAGINATED ACTION FILTER
    // =====================================================

    Page<AuditLog>
    findByActionOrderByTimestampDescIdDesc(
            String action,
            Pageable pageable
    );

    // =====================================================
    // PAGINATED DATE RANGE FILTER
    // =====================================================

    Page<AuditLog>
    findByTimestampBetweenOrderByTimestampDescIdDesc(
            LocalDateTime start,
            LocalDateTime end,
            Pageable pageable
    );

    // =====================================================
    // LATEST 100 RECORDS WITH STABLE ORDERING
    // =====================================================

    List<AuditLog> findTop100ByOrderByTimestampDescIdDesc();
}
