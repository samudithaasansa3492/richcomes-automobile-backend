package com.richcomes.garage.audit.actor;

import com.richcomes.garage.auth.security.AccountPrincipal;
import java.util.Objects;

/**
 * Internal audit attribution, NOT an authorization grant or HTTP DTO.
 * Trusted application services create it only after authenticating/authorizing
 * the operation. Do not bind these factories to user-controlled request fields.
 */
public final class AuditActor {
    public enum Kind { USER, SYSTEM, GUEST }

    /** Proposed stable backend operation identifiers; not user/account IDs. */
    public enum SystemOperation {
        REMINDER_SCHEDULER, NOTIFICATION_DELIVERY, PROVIDER_CALLBACK_RECONCILIATION
    }

    /** Proposed explicitly approved anonymous operation identifiers. */
    public enum GuestOperation { APPOINTMENT_BOOKING }

    private final Kind kind;
    private final Long accountId;
    private final SystemOperation systemOperation;
    private final GuestOperation guestOperation;

    private AuditActor(Kind kind, Long accountId, SystemOperation systemOperation,
            GuestOperation guestOperation) {
        this.kind = kind;
        this.accountId = accountId;
        this.systemOperation = systemOperation;
        this.guestOperation = guestOperation;
    }

    /**
     * Caller obtains the principal from the authenticated security context.
     * This validates attribution structure, not the operation's authorization.
     */
    public static AuditActor fromAuthenticatedPrincipal(AccountPrincipal principal) {
        Objects.requireNonNull(principal, "Authenticated account principal required");
        if (principal.accountId() == null || principal.accountId() <= 0) {
            throw new IllegalArgumentException("Positive authenticated account ID required");
        }
        return new AuditActor(Kind.USER, principal.accountId(), null, null);
    }

    /** Trusted scheduler/worker only; provider callbacks require prior verification. */
    public static AuditActor forSystemOperation(SystemOperation operation) {
        return new AuditActor(Kind.SYSTEM, null,
                Objects.requireNonNull(operation, "System operation required"), null);
    }

    /** Only explicitly authorized anonymous business operations; never a fallback. */
    public static AuditActor forGuestOperation(GuestOperation operation) {
        return new AuditActor(Kind.GUEST, null, null,
                Objects.requireNonNull(operation, "Guest operation required"));
    }

    public Kind kind() { return kind; }
    public Long accountId() { return accountId; }
    public SystemOperation systemOperation() { return systemOperation; }
    public GuestOperation guestOperation() { return guestOperation; }

    /**
     * Compatibility with V11 audit_logs.actor_user_id BIGINT NOT NULL.
     * Never invent an ID for a non-user actor or fall back to an owner/admin.
     * SYSTEM/GUEST persistence needs separate reviewed schema and writer.
     */
    public Long requireUserAccountId() {
        if (kind != Kind.USER) {
            throw new IllegalStateException("Non-user audit actor requires approved persistence contract");
        }
        return accountId;
    }
}
