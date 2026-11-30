package com.richcomes.garage.notification.service;

import com.richcomes.garage.notification.entity.Notification;
import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationStatus;
import com.richcomes.garage.notification.enums.NotificationDeliveryStatus;
import com.richcomes.garage.notification.repository.NotificationRepository;
import com.richcomes.garage.reminder.service.ReminderDeliveryReconciliationService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationCallbackServiceTest {

    private static final Long NOTIFICATION_ID = 1L;

    private static final String MESSAGE_SID =
            "SM0123456789abcdef0123456789abcdef";

    private static final String DIFFERENT_SID =
            "SM" + "1".repeat(32);

    @Mock
    private NotificationRepository repository;

    @Mock
    private ReminderDeliveryReconciliationService reminderDeliveryReconciliationService;

    private NotificationCallbackService service;

    private Notification notification;

    // =====================================================
    // TEST SETUP
    // =====================================================

    @BeforeEach
    void setUp() {

        service =
                new NotificationCallbackService(
                        repository,
                        reminderDeliveryReconciliationService
                );

        notification = new Notification();

        notification.setChannel(
                NotificationChannel.SMS
        );

        notification.setStatus(
                NotificationStatus.SENT
        );

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.UNKNOWN
        );

        notification.setProviderMessageId(
                MESSAGE_SID
        );
    }

    // =====================================================
    // NOTIFICATION ID VALIDATION
    // =====================================================

    @Test
    void invalidNotificationIdShouldBeRejected() {

        assertCallbackError(
                400,
                0L,
                MESSAGE_SID,
                "delivered",
                null
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void negativeNotificationIdShouldBeRejected() {

        assertCallbackError(
                400,
                -1L,
                MESSAGE_SID,
                "delivered",
                null
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void nullNotificationIdShouldBeRejected() {

        assertCallbackError(
                400,
                null,
                MESSAGE_SID,
                "delivered",
                null
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // PROVIDER MESSAGE ID VALIDATION
    // =====================================================

    @Test
    void missingProviderMessageIdShouldBeRejected() {

        assertCallbackError(
                400,
                NOTIFICATION_ID,
                null,
                "delivered",
                null
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void blankProviderMessageIdShouldBeRejected() {

        assertCallbackError(
                400,
                NOTIFICATION_ID,
                " ",
                "delivered",
                null
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void malformedProviderMessageIdShouldBeRejected() {

        assertCallbackError(
                400,
                NOTIFICATION_ID,
                "SM-invalid",
                "delivered",
                null
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // PROVIDER STATUS VALIDATION
    // =====================================================

    @Test
    void missingStatusShouldBeRejected() {

        assertCallbackError(
                400,
                NOTIFICATION_ID,
                MESSAGE_SID,
                null,
                null
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void blankStatusShouldBeRejected() {

        assertCallbackError(
                400,
                NOTIFICATION_ID,
                MESSAGE_SID,
                " ",
                null
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void unsupportedStatusShouldBeRejected() {

        assertCallbackError(
                400,
                NOTIFICATION_ID,
                MESSAGE_SID,
                "unsupported",
                null
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void oversizedStatusShouldBeRejected() {

        assertCallbackError(
                400,
                NOTIFICATION_ID,
                MESSAGE_SID,
                "A".repeat(31),
                null
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void oversizedErrorCodeShouldBeRejected() {

        assertCallbackError(
                400,
                NOTIFICATION_ID,
                MESSAGE_SID,
                "failed",
                "A".repeat(101)
        );

        verifyNoInteractions(repository);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // NOTIFICATION LOOKUP
    // =====================================================

    @Test
    void unknownNotificationShouldReturnNotFound() {

        when(repository.findByIdForUpdate(
                NOTIFICATION_ID
        )).thenReturn(Optional.empty());

        assertCallbackError(
                404,
                NOTIFICATION_ID,
                MESSAGE_SID,
                "delivered",
                null
        );

        verify(repository, never()).save(any());
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // CHANNEL VALIDATION
    // =====================================================

    @Test
    void wrongChannelShouldBeRejected() {

        notification.setChannel(
                NotificationChannel.EMAIL
        );

        mockNotification();

        assertCallbackError(
                409,
                NOTIFICATION_ID,
                MESSAGE_SID,
                "delivered",
                null
        );

        verify(repository, never()).save(any());
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void systemChannelShouldBeRejected() {

        notification.setChannel(
                NotificationChannel.SYSTEM
        );

        mockNotification();

        assertCallbackError(
                409,
                NOTIFICATION_ID,
                MESSAGE_SID,
                "delivered",
                null
        );

        verify(repository, never()).save(any());
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // PROVIDER MESSAGE ID MATCHING
    // =====================================================

    @Test
    void mismatchedMessageIdShouldBeRejected() {

        mockNotification();

        assertCallbackError(
                409,
                NOTIFICATION_ID,
                DIFFERENT_SID,
                "delivered",
                null
        );

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                notification.getDeliveryStatus()
        );

        verify(repository, never()).save(any());
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void missingPersistedProviderIdShouldRequireReconciliation() {

        notification.setProviderMessageId(null);

        mockNotification();

        assertCallbackError(
                409,
                NOTIFICATION_ID,
                MESSAGE_SID,
                "delivered",
                null
        );

        verify(repository, never()).save(any());
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void blankPersistedProviderIdShouldRequireReconciliation() {

        notification.setProviderMessageId(" ");

        mockNotification();

        assertCallbackError(
                409,
                NOTIFICATION_ID,
                MESSAGE_SID,
                "delivered",
                null
        );

        verify(repository, never()).save(any());
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // SUBMISSION STATUS VALIDATION
    // =====================================================

    @Test
    void pendingSubmissionShouldRequireReconciliation() {

        notification.setStatus(
                NotificationStatus.PENDING
        );

        mockNotification();

        assertCallbackError(
                409,
                NOTIFICATION_ID,
                MESSAGE_SID,
                "delivered",
                null
        );

        verify(repository, never()).save(any());
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void failedSubmissionShouldRequireReconciliation() {

        notification.setStatus(
                NotificationStatus.FAILED
        );

        mockNotification();

        assertCallbackError(
                409,
                NOTIFICATION_ID,
                MESSAGE_SID,
                "delivered",
                null
        );

        verify(repository, never()).save(any());
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // SUCCESSFUL DELIVERY STATUS UPDATES
    // =====================================================

    @Test
    void acceptedCallbackShouldMapToQueued() {

        mockNotification();

        update("accepted", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.QUEUED
        );

        assertNotNull(
                notification.getLastCallbackAt()
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void queuedCallbackShouldUpdateDeliveryStatus() {

        mockNotification();

        update("queued", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.QUEUED
        );

        assertNull(notification.getDeliveredAt());

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void sendingCallbackShouldUpdateDeliveryStatus() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.QUEUED
        );

        mockNotification();

        update("sending", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.SENDING
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void sentCallbackShouldUpdateDeliveryStatus() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.SENDING
        );

        mockNotification();

        update("sent", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.SENT
        );

        assertNull(notification.getDeliveredAt());

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void deliveredCallbackShouldConfirmDelivery() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.SENT
        );

        mockNotification();

        update("delivered", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.DELIVERED
        );

        assertNotNull(
                notification.getDeliveredAt()
        );

        assertNotNull(
                notification.getLastCallbackAt()
        );

        assertNull(
                notification.getProviderErrorCode()
        );

        verify(repository).save(notification);
        verify(reminderDeliveryReconciliationService).markReminderDelivered(NOTIFICATION_ID);
    }

    @Test
    void deliveredCallbackMaySkipIntermediateStatuses() {

        mockNotification();

        update("delivered", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.DELIVERED
        );

        verify(repository).save(notification);
        verify(reminderDeliveryReconciliationService).markReminderDelivered(NOTIFICATION_ID);
    }

    @Test
    void queuedStatusMayAdvanceDirectlyToSent() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.QUEUED
        );

        mockNotification();

        update("sent", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.SENT
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // FAILED DELIVERY STATUS UPDATES
    // =====================================================

    @Test
    void failedCallbackShouldRecordProviderErrorCode() {

        mockNotification();

        update("failed", "30003");

        assertDeliveryStatus(
                NotificationDeliveryStatus.FAILED
        );

        assertEquals(
                "30003",
                notification.getProviderErrorCode()
        );

        assertNotNull(
                notification.getLastCallbackAt()
        );

        assertNull(
                notification.getDeliveredAt()
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void undeliveredCallbackShouldRecordProviderErrorCode() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.SENT
        );

        mockNotification();

        update("undelivered", "30007");

        assertDeliveryStatus(
                NotificationDeliveryStatus.UNDELIVERED
        );

        assertEquals(
                "30007",
                notification.getProviderErrorCode()
        );

        assertNull(
                notification.getDeliveredAt()
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void failedCallbackWithoutErrorCodeShouldBeAccepted() {

        mockNotification();

        update("failed", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.FAILED
        );

        assertNull(
                notification.getProviderErrorCode()
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void blankErrorCodeShouldBecomeNull() {

        mockNotification();

        update("failed", "   ");

        assertNull(
                notification.getProviderErrorCode()
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void errorCodeShouldBeTrimmed() {

        mockNotification();

        update("failed", " 30003 ");

        assertEquals(
                "30003",
                notification.getProviderErrorCode()
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // CALLBACK STATUS NORMALIZATION
    // =====================================================

    @Test
    void uppercaseStatusShouldBeAccepted() {

        mockNotification();

        update("DELIVERED", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.DELIVERED
        );

        verify(repository).save(notification);
        verify(reminderDeliveryReconciliationService).markReminderDelivered(NOTIFICATION_ID);
    }

    @Test
    void statusWithWhitespaceShouldBeAccepted() {

        mockNotification();

        update(" delivered ", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.DELIVERED
        );

        verify(repository).save(notification);
        verify(reminderDeliveryReconciliationService).markReminderDelivered(NOTIFICATION_ID);
    }

    @Test
    void nullCurrentDeliveryStatusShouldBeTreatedAsUnknown() {

        notification.setDeliveryStatus(null);

        mockNotification();

        update("queued", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.QUEUED
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // DUPLICATE CALLBACK PROTECTION
    // =====================================================

    @Test
    void duplicateQueuedCallbackShouldBeIgnored() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.QUEUED
        );

        mockNotification();

        update("queued", null);

        assertDeliveryStatus(
                NotificationDeliveryStatus.QUEUED
        );

        verify(repository, never()).save(any());
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void duplicateDeliveredCallbackShouldPreserveTimestamp() {

        Instant originalTimestamp =
                Instant.parse("2026-01-01T10:00:00Z");

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.DELIVERED
        );

        notification.setDeliveredAt(
                originalTimestamp
        );

        notification.setLastCallbackAt(
                originalTimestamp
        );

        mockNotification();

        update("delivered", null);

        assertEquals(
                originalTimestamp,
                notification.getDeliveredAt()
        );

        assertEquals(
                originalTimestamp,
                notification.getLastCallbackAt()
        );

        verify(repository, never()).save(any());
        verify(reminderDeliveryReconciliationService).markReminderDelivered(NOTIFICATION_ID);
    }

    @Test
    void duplicateFailedCallbackShouldPreserveErrorCode() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.FAILED
        );

        notification.setProviderErrorCode("30003");

        mockNotification();

        update("failed", "30007");

        assertDeliveryStatus(
                NotificationDeliveryStatus.FAILED
        );

        assertEquals(
                "30003",
                notification.getProviderErrorCode()
        );

        verify(repository, never()).save(any());
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // OUT-OF-ORDER CALLBACK PROTECTION
    // =====================================================

    @Test
    void sendingMustNotReturnToQueued() {

        assertIgnoredTransition(
                NotificationDeliveryStatus.SENDING,
                "queued"
        );
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void sentMustNotReturnToQueued() {

        assertIgnoredTransition(
                NotificationDeliveryStatus.SENT,
                "queued"
        );
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void sentMustNotReturnToSending() {

        assertIgnoredTransition(
                NotificationDeliveryStatus.SENT,
                "sending"
        );
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // TERMINAL STATE PROTECTION
    // =====================================================

    @Test
    void deliveredMustNotReturnToSent() {

        assertIgnoredTransition(
                NotificationDeliveryStatus.DELIVERED,
                "sent"
        );
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void deliveredMustNotBecomeFailed() {

        assertIgnoredTransition(
                NotificationDeliveryStatus.DELIVERED,
                "failed"
        );
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void deliveredMustNotBecomeUndelivered() {

        assertIgnoredTransition(
                NotificationDeliveryStatus.DELIVERED,
                "undelivered"
        );
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void failedMustNotReturnToQueued() {

        assertIgnoredTransition(
                NotificationDeliveryStatus.FAILED,
                "queued"
        );
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void failedMustNotBecomeDelivered() {

        assertIgnoredTransition(
                NotificationDeliveryStatus.FAILED,
                "delivered"
        );
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void undeliveredMustNotBecomeDelivered() {

        assertIgnoredTransition(
                NotificationDeliveryStatus.UNDELIVERED,
                "delivered"
        );
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void undeliveredMustNotReturnToSending() {

        assertIgnoredTransition(
                NotificationDeliveryStatus.UNDELIVERED,
                "sending"
        );
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // TIMESTAMP AND ERROR CODE TRACKING
    // =====================================================

    @Test
    void deliveryTimestampShouldMatchCallbackReceiptTime() {

        mockNotification();

        Instant before = Instant.now();

        update("delivered", null);

        Instant after = Instant.now();

        Instant deliveredAt =
                notification.getDeliveredAt();

        assertNotNull(deliveredAt);

        assertFalse(deliveredAt.isBefore(before));

        assertFalse(deliveredAt.isAfter(after));

        assertEquals(
                deliveredAt,
                notification.getLastCallbackAt()
        );

        verify(repository).save(notification);
        verify(reminderDeliveryReconciliationService).markReminderDelivered(NOTIFICATION_ID);
    }

    @Test
    void successfulDeliveryShouldClearOldErrorCode() {

        notification.setProviderErrorCode(
                "OLD_ERROR"
        );

        mockNotification();

        update("delivered", null);

        assertNull(
                notification.getProviderErrorCode()
        );

        verify(repository).save(notification);
        verify(reminderDeliveryReconciliationService).markReminderDelivered(NOTIFICATION_ID);
    }

    @Test
    void nonTerminalProgressShouldClearOldErrorCode() {

        notification.setProviderErrorCode(
                "OLD_ERROR"
        );

        mockNotification();

        update("queued", null);

        assertNull(
                notification.getProviderErrorCode()
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    // =====================================================
    // SUBMISSION STATUS PROTECTION
    // =====================================================

    @Test
    void deliveryFailureMustPreserveSubmissionStatus() {

        mockNotification();

        update("undelivered", "30007");

        assertEquals(
                NotificationStatus.SENT,
                notification.getStatus()
        );

        assertEquals(
                NotificationDeliveryStatus.UNDELIVERED,
                notification.getDeliveryStatus()
        );

        assertEquals(
                MESSAGE_SID,
                notification.getProviderMessageId()
        );

        verify(repository).save(notification);
        verifyNoInteractions(reminderDeliveryReconciliationService);
    }

    @Test
    void confirmedDeliveryShouldSaveBeforeReconciliation() {
        mockNotification();
        update("delivered", null);
        var order = inOrder(repository, reminderDeliveryReconciliationService);
        order.verify(repository).save(notification);
        order.verify(reminderDeliveryReconciliationService)
                .markReminderDelivered(NOTIFICATION_ID);
    }

    @Test
    void repeatedDeliveryShouldRetryReconciliationWithoutResaving() {
        mockNotification();
        update("delivered", null);
        Instant original = notification.getDeliveredAt();
        update("delivered", null);
        assertEquals(original, notification.getDeliveredAt());
        verify(repository, times(1)).save(notification);
        verify(reminderDeliveryReconciliationService, times(2))
                .markReminderDelivered(NOTIFICATION_ID);
    }

    @Test
    void reconciliationFailureShouldPropagate() {
        mockNotification();
        doThrow(new IllegalStateException("Reconciliation failed"))
                .when(reminderDeliveryReconciliationService)
                .markReminderDelivered(NOTIFICATION_ID);
        assertThrows(IllegalStateException.class,
                () -> update("delivered", null));
        verify(reminderDeliveryReconciliationService)
                .markReminderDelivered(NOTIFICATION_ID);
    }

    // =====================================================
    // TEST HELPERS
    // =====================================================

    private void mockNotification() {

        when(repository.findByIdForUpdate(
                NOTIFICATION_ID
        )).thenReturn(
                Optional.of(notification)
        );
    }

    private void update(
            String providerStatus,
            String errorCode) {

        service.updateDeliveryStatus(
                NOTIFICATION_ID,
                MESSAGE_SID,
                providerStatus,
                errorCode
        );
    }

    private void assertDeliveryStatus(
            NotificationDeliveryStatus expected) {

        assertEquals(
                expected,
                notification.getDeliveryStatus()
        );

        assertEquals(
                NotificationStatus.SENT,
                notification.getStatus()
        );
    }

    private void assertCallbackError(
            int expectedStatus,
            Long notificationId,
            String providerMessageId,
            String providerStatus,
            String providerErrorCode) {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.updateDeliveryStatus(
                                notificationId,
                                providerMessageId,
                                providerStatus,
                                providerErrorCode
                        )
                );

        assertEquals(
                expectedStatus,
                exception.getStatusCode().value()
        );
    }

    private void assertIgnoredTransition(
            NotificationDeliveryStatus current,
            String incoming) {

        notification.setDeliveryStatus(current);

        Instant originalTimestamp =
                Instant.parse("2026-01-01T10:00:00Z");

        notification.setLastCallbackAt(
                originalTimestamp
        );

        mockNotification();

        update(incoming, null);

        assertDeliveryStatus(current);

        assertEquals(
                originalTimestamp,
                notification.getLastCallbackAt()
        );

        verify(repository, never()).save(any());
    }
}
