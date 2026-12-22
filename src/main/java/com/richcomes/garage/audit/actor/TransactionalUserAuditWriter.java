package com.richcomes.garage.audit.actor;

import com.richcomes.garage.audit.entity.AuditLog;
import com.richcomes.garage.audit.service.AuditLogService;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Optional internal bridge for mandatory business audit events on existing V11.
 * No route, no schema change, no automatic replacement of legacy writers.
 * Operation authorization and safe, redacted event content remain caller duties.
 */
@Service
public class TransactionalUserAuditWriter {
    private final AuditLogService auditLogs;

    public TransactionalUserAuditWriter(AuditLogService auditLogs) {
        this.auditLogs = auditLogs;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public AuditLog record(AuditActor actor, String action, String entityType,
            Long entityId, String oldValue, String newValue, String summary, String ipAddress) {
        Long accountId = Objects.requireNonNull(actor, "Audit actor required").requireUserAccountId();
        // Preserve the original V11 writer, validation and timestamp behavior
        // until a separately approved timestamp/schema compatibility change.
        return auditLogs.logEvent(accountId, action, entityType, entityId,
                oldValue, newValue, summary, ipAddress);
    }
}
