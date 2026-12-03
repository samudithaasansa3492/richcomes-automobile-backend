package com.richcomes.garage.auth;

import com.richcomes.garage.audit.actor.AuditActor;
import com.richcomes.garage.audit.actor.TransactionalUserAuditWriter;
import com.richcomes.garage.audit.entity.AuditLog;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuditActorContractTest {
    private AccountPrincipal principal(Long accountId) {
        return new AccountPrincipal(accountId, UUID.fromString("00000000-0000-0000-0000-000000000007"),
                "synthetic.staff", Set.of("OWNER"), Set.of("service:update"));
    }

    @Test void authenticatedUserUsesAccountIdNotEmployeeUuid() {
        var actor = AuditActor.fromAuthenticatedPrincipal(principal(42L));
        assertEquals(AuditActor.Kind.USER, actor.kind());
        assertEquals(42L, actor.requireUserAccountId());
        assertNull(actor.systemOperation());
        assertNull(actor.guestOperation());
    }

    @Test void invalidUserIdsAndMissingPrincipalFailClosed() {
        assertThrows(NullPointerException.class, () -> AuditActor.fromAuthenticatedPrincipal(null));
        for (Long id : new Long[]{null, 0L, -7L}) {
            assertThrows(IllegalArgumentException.class,
                    () -> AuditActor.fromAuthenticatedPrincipal(principal(id)));
        }
    }

    @Test void systemAttributionNeverContainsAnAccountId() {
        for (var operation : AuditActor.SystemOperation.values()) {
            var actor = AuditActor.forSystemOperation(operation);
            assertEquals(AuditActor.Kind.SYSTEM, actor.kind());
            assertEquals(operation, actor.systemOperation());
            assertNull(actor.accountId());
            assertNull(actor.guestOperation());
            assertThrows(IllegalStateException.class, actor::requireUserAccountId);
        }
    }

    @Test void guestAttributionNeverContainsAnAccountId() {
        var actor = AuditActor.forGuestOperation(AuditActor.GuestOperation.APPOINTMENT_BOOKING);
        assertEquals(AuditActor.Kind.GUEST, actor.kind());
        assertNull(actor.accountId());
        assertNull(actor.systemOperation());
        assertEquals(AuditActor.GuestOperation.APPOINTMENT_BOOKING, actor.guestOperation());
        assertThrows(IllegalStateException.class, actor::requireUserAccountId);
    }

    @Test void missingNonUserOperationCannotCreateActor() {
        assertThrows(NullPointerException.class, () -> AuditActor.forSystemOperation(null));
        assertThrows(NullPointerException.class, () -> AuditActor.forGuestOperation(null));
    }

    @Test void userBridgePreservesActorAndEventArguments() {
        var existing = mock(AuditLogService.class);
        var writer = new TransactionalUserAuditWriter(existing);
        var saved = mock(AuditLog.class);
        when(existing.logEvent(42L, "CREATE", "SERVICE_HISTORY", 7L, null,
                "safe-snapshot", "synthetic event", null)).thenReturn(saved);
        assertSame(saved, writer.record(AuditActor.fromAuthenticatedPrincipal(principal(42L)),
                "CREATE", "SERVICE_HISTORY", 7L, null, "safe-snapshot", "synthetic event", null));
        verify(existing).logEvent(42L, "CREATE", "SERVICE_HISTORY", 7L, null,
                "safe-snapshot", "synthetic event", null);
        verifyNoMoreInteractions(existing);
    }

    @Test void bridgeRejectsSystemGuestAndMissingActorsWithoutWriting() {
        var existing = mock(AuditLogService.class);
        var writer = new TransactionalUserAuditWriter(existing);
        var system = AuditActor.forSystemOperation(AuditActor.SystemOperation.REMINDER_SCHEDULER);
        var guest = AuditActor.forGuestOperation(AuditActor.GuestOperation.APPOINTMENT_BOOKING);
        for (var actor : new AuditActor[]{system, guest}) {
            assertThrows(IllegalStateException.class, () -> writer.record(actor,
                    "CREATE", "SERVICE_HISTORY", 7L, null, null, "synthetic", null));
        }
        assertThrows(NullPointerException.class, () -> writer.record(null,
                "CREATE", "SERVICE_HISTORY", 7L, null, null, "synthetic", null));
        verifyNoInteractions(existing);
    }

    @Test void requiredAuditFailurePropagates() {
        var existing = mock(AuditLogService.class);
        var writer = new TransactionalUserAuditWriter(existing);
        when(existing.logEvent(42L, "CREATE", "SERVICE_HISTORY", 7L, null, null,
                "synthetic", null)).thenThrow(new IllegalStateException("synthetic failure"));
        assertThrows(IllegalStateException.class, () -> writer.record(
                AuditActor.fromAuthenticatedPrincipal(principal(42L)), "CREATE", "SERVICE_HISTORY",
                7L, null, null, "synthetic", null));
    }

    @Test void mandatoryBusinessTransactionIsDeclared() throws Exception {
        var annotation = TransactionalUserAuditWriter.class.getMethod("record", AuditActor.class,
                String.class, String.class, Long.class, String.class, String.class,
                String.class, String.class).getAnnotation(Transactional.class);
        assertEquals(Propagation.MANDATORY, annotation.propagation());
    }
}
