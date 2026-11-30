package com.richcomes.garage.audit.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Provides the approved system actor ID for
 * automated backend operations.
 *
 * F4 - Audit Logging Integration.
 *
 * Never uses an invalid or arbitrary fallback user ID.
 */
@Component
public class SystemAuditActor {

    private final long id;

    public SystemAuditActor(
            @Value("${audit.system-actor-id:0}") long id) {

        this.id = id;
    }

    /**
     * Returns the configured system actor ID.
     *
     * Fails closed when no valid positive ID
     * has been configured.
     */
    public long getId() {

        if (id <= 0) {

            throw new IllegalStateException(
                    "Approved system audit actor required"
            );
        }

        return id;
    }
}
