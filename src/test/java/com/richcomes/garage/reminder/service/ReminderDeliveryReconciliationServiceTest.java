package com.richcomes.garage.reminder.service;

import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.audit.service.SystemAuditActor;

import com.richcomes.garage.notification.entity.Notification;
import com.richcomes.garage.notification.enums.*;
import com.richcomes.garage.notification.repository.NotificationRepository;

import com.richcomes.garage.reminder.entity.ServiceReminder;
import com.richcomes.garage.reminder.enums.ServiceReminderStatus;
import com.richcomes.garage.reminder.repository.ServiceReminderRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReminderDeliveryReconciliationServiceTest {

    private static final Long NOTIFICATION_ID = 10L;

    private static final Long REMINDER_ID = 20L;

    private static final Long CUSTOMER_ID = 30L;

    private static final Long VEHICLE_ID = 40L;

    private static final Long SYSTEM_ACTOR_ID = 99L;

    @Mock
    private ServiceReminderRepository reminderRepository;

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private SystemAuditActor systemAuditActor;

    private ReminderDeliveryReconciliationService service;

    private Notification notification;

    private ServiceReminder reminder;

    // =====================================================
    // TEST SETUP
    // =====================================================

    @BeforeEach
    void setUp() {

        service = new ReminderDeliveryReconciliationService(
                reminderRepository,
                notificationRepository,
                auditLogService,
                systemAuditActor
        );

        notification = new Notification();

        ReflectionTestUtils.setField(
                notification,
                "id",
                NOTIFICATION_ID
        );

        notification.setCustomerId(CUSTOMER_ID);

        notification.setVehicleId(VEHICLE_ID);

        notification.setType(
                NotificationType.SERVICE_REMINDER
        );

        notification.setChannel(
                NotificationChannel.SMS
        );

        notification.setStatus(
                NotificationStatus.SENT
        );

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.DELIVERED
        );

        notification.setDeliveredAt(
                Instant.parse("2026-11-26T10:00:00Z")
        );

        reminder = new ServiceReminder();

        ReflectionTestUtils.setField(
                reminder,
                "id",
                REMINDER_ID
        );

        reminder.setCustomerId(CUSTOMER_ID);

        reminder.setVehicleId(VEHICLE_ID);

        reminder.setNotificationId(NOTIFICATION_ID);

        reminder.setStatus(
                ServiceReminderStatus.PENDING
        );
    }

    // =====================================================
    // SUCCESSFUL DELIVERY
    // =====================================================

    @Test
    void confirmedDeliveryShouldMarkReminderSent() {

        mockNotification();

        mockReminder();

        mockSuccessfulSave();

        service.markReminderDelivered(NOTIFICATION_ID);

        assertEquals(
                ServiceReminderStatus.SENT,
                reminder.getStatus()
        );

        verify(reminderRepository).save(reminder);
    }

    @Test
    void confirmedDeliveryShouldCreateAuditLog() {

        mockNotification();

        mockReminder();

        mockSuccessfulSave();

        service.markReminderDelivered(NOTIFICATION_ID);

        verify(auditLogService).logEvent(
                eq(SYSTEM_ACTOR_ID),
                eq("DELIVERY_CONFIRMED"),
                eq("SERVICE_REMINDER"),
                eq(REMINDER_ID),
                contains("status=PENDING"),
                contains("status=SENT"),
                eq("Service reminder SMS delivery confirmed"),
                isNull()
        );
    }

    @Test
    void notificationLinkShouldBePreserved() {

        mockNotification();

        mockReminder();

        mockSuccessfulSave();

        service.markReminderDelivered(NOTIFICATION_ID);

        assertEquals(
                NOTIFICATION_ID,
                reminder.getNotificationId()
        );
    }

    // =====================================================
    // INVALID NOTIFICATION IDS
    // =====================================================

    @Test
    void nullNotificationIdShouldBeRejected() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.markReminderDelivered(null)
        );

        verifyNoInteractions(
                notificationRepository,
                reminderRepository,
                auditLogService,
                systemAuditActor
        );
    }

    @Test
    void zeroNotificationIdShouldBeRejected() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.markReminderDelivered(0L)
        );

        verifyNoInteractions(
                notificationRepository,
                reminderRepository,
                auditLogService,
                systemAuditActor
        );
    }

    @Test
    void negativeNotificationIdShouldBeRejected() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.markReminderDelivered(-1L)
        );

        verifyNoInteractions(
                notificationRepository,
                reminderRepository,
                auditLogService,
                systemAuditActor
        );
    }

    // =====================================================
    // NOTIFICATION LOOKUP
    // =====================================================

    @Test
    void missingNotificationShouldBeRejected() {

        when(notificationRepository.findByIdForUpdate(
                NOTIFICATION_ID
        )).thenReturn(Optional.empty());

        assertThrows(
                IllegalStateException.class,
                () -> service.markReminderDelivered(
                        NOTIFICATION_ID
                )
        );

        verifyNoInteractions(
                reminderRepository,
                auditLogService,
                systemAuditActor
        );
    }

    // =====================================================
    // NOTIFICATION TYPE AND CHANNEL
    // =====================================================

    @Test
    void unrelatedNotificationTypeShouldBeIgnored() {

        notification.setType(
                NotificationType.APPOINTMENT_CONFIRMATION
        );

        assertNotificationIgnored();
    }

    @Test
    void emailNotificationShouldBeIgnored() {

        notification.setChannel(
                NotificationChannel.EMAIL
        );

        assertNotificationIgnored();
    }

    @Test
    void systemNotificationShouldBeIgnored() {

        notification.setChannel(
                NotificationChannel.SYSTEM
        );

        assertNotificationIgnored();
    }

    // =====================================================
    // SUBMISSION STATUS VALIDATION
    // =====================================================

    @Test
    void pendingNotificationShouldBeIgnored() {

        notification.setStatus(
                NotificationStatus.PENDING
        );

        assertNotificationIgnored();
    }

    @Test
    void failedNotificationShouldBeIgnored() {

        notification.setStatus(
                NotificationStatus.FAILED
        );

        assertNotificationIgnored();
    }

    // =====================================================
    // DELIVERY STATUS VALIDATION
    // =====================================================

    @Test
    void unknownDeliveryShouldBeIgnored() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.UNKNOWN
        );

        assertNotificationIgnored();
    }

    @Test
    void queuedDeliveryShouldBeIgnored() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.QUEUED
        );

        assertNotificationIgnored();
    }

    @Test
    void sendingDeliveryShouldBeIgnored() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.SENDING
        );

        assertNotificationIgnored();
    }

    @Test
    void providerSentStatusShouldNotConfirmDelivery() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.SENT
        );

        assertNotificationIgnored();
    }

    @Test
    void undeliveredNotificationShouldBeIgnored() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.UNDELIVERED
        );

        assertNotificationIgnored();
    }

    @Test
    void failedDeliveryShouldBeIgnored() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.FAILED
        );

        assertNotificationIgnored();
    }

    @Test
    void nullDeliveryStatusShouldBeIgnored() {

        notification.setDeliveryStatus(null);

        assertNotificationIgnored();
    }

    @Test
    void missingDeliveryTimestampShouldBeIgnored() {

        notification.setDeliveredAt(null);

        assertNotificationIgnored();
    }

    // =====================================================
    // LINKED REMINDER VALIDATION
    // =====================================================

    @Test
    void missingLinkedReminderShouldBeIgnored() {

        mockNotification();

        when(reminderRepository.findLockedByNotificationId(
                NOTIFICATION_ID
        )).thenReturn(List.of());

        service.markReminderDelivered(NOTIFICATION_ID);

        verify(reminderRepository, never()).save(any());

        verifyNoInteractions(
                auditLogService,
                systemAuditActor
        );
    }

    @Test
    void multipleLinkedRemindersShouldBeRejected() {

        mockNotification();

        ServiceReminder anotherReminder =
                new ServiceReminder();

        when(reminderRepository.findLockedByNotificationId(
                NOTIFICATION_ID
        )).thenReturn(
                List.of(reminder, anotherReminder)
        );

        assertThrows(
                IllegalStateException.class,
                () -> service.markReminderDelivered(
                        NOTIFICATION_ID
                )
        );

        verify(reminderRepository, never()).save(any());

        verifyNoInteractions(
                auditLogService,
                systemAuditActor
        );
    }

    @Test
    void notificationIdMismatchShouldBeRejected() {

        reminder.setNotificationId(999L);

        assertRelationshipRejected();
    }

    @Test
    void customerIdMismatchShouldBeRejected() {

        reminder.setCustomerId(999L);

        assertRelationshipRejected();
    }

    @Test
    void vehicleIdMismatchShouldBeRejected() {

        reminder.setVehicleId(999L);

        assertRelationshipRejected();
    }

    // =====================================================
    // IDEMPOTENCY
    // =====================================================

    @Test
    void alreadySentReminderShouldNotBeUpdatedAgain() {

        reminder.setStatus(
                ServiceReminderStatus.SENT
        );

        mockNotification();

        mockReminder();

        service.markReminderDelivered(NOTIFICATION_ID);

        verify(reminderRepository, never()).save(any());

        verifyNoInteractions(
                auditLogService,
                systemAuditActor
        );
    }

    @Test
    void repeatedDeliveryShouldNotCreateDuplicateAudit() {

        mockNotification();

        mockReminder();

        mockSuccessfulSave();

        service.markReminderDelivered(NOTIFICATION_ID);

        service.markReminderDelivered(NOTIFICATION_ID);

        assertEquals(
                ServiceReminderStatus.SENT,
                reminder.getStatus()
        );

        verify(reminderRepository, times(1))
                .save(reminder);

        verify(auditLogService, times(1)).logEvent(
                eq(SYSTEM_ACTOR_ID),
                eq("DELIVERY_CONFIRMED"),
                eq("SERVICE_REMINDER"),
                eq(REMINDER_ID),
                anyString(),
                anyString(),
                anyString(),
                isNull()
        );
    }

    // =====================================================
    // CANCELLED REMINDER PROTECTION
    // =====================================================

    @Test
    void cancelledReminderShouldRemainCancelled() {

        reminder.setStatus(
                ServiceReminderStatus.CANCELLED
        );

        mockNotification();

        mockReminder();

        service.markReminderDelivered(NOTIFICATION_ID);

        assertEquals(
                ServiceReminderStatus.CANCELLED,
                reminder.getStatus()
        );

        verify(reminderRepository, never()).save(any());

        verifyNoInteractions(
                auditLogService,
                systemAuditActor
        );
    }

    // =====================================================
    // SYSTEM AUDIT ACTOR VALIDATION
    // =====================================================

    @Test
    void unavailableSystemActorShouldPreventUpdate() {

        mockNotification();

        mockReminder();

        when(systemAuditActor.getId())
                .thenThrow(
                        new IllegalStateException(
                                "Approved system audit actor required"
                        )
                );

        assertThrows(
                IllegalStateException.class,
                () -> service.markReminderDelivered(
                        NOTIFICATION_ID
                )
        );

        assertEquals(
                ServiceReminderStatus.PENDING,
                reminder.getStatus()
        );

        verify(reminderRepository, never()).save(any());

        verifyNoInteractions(auditLogService);
    }

    // =====================================================
    // PERSISTENCE FAILURE
    // =====================================================

    @Test
    void repositoryFailureShouldPropagate() {

        mockNotification();

        mockReminder();

        when(systemAuditActor.getId())
                .thenReturn(SYSTEM_ACTOR_ID);

        when(reminderRepository.save(reminder))
                .thenThrow(
                        new IllegalStateException(
                                "Persistence failed"
                        )
                );

        assertThrows(
                IllegalStateException.class,
                () -> service.markReminderDelivered(
                        NOTIFICATION_ID
                )
        );

        verifyNoInteractions(auditLogService);
    }

    // =====================================================
    // AUDIT FAILURE
    // =====================================================

    @Test
    void auditFailureShouldPropagate() {

        mockNotification();

        mockReminder();

        mockSuccessfulSave();

        doThrow(
                new IllegalStateException("Audit failed")
        ).when(auditLogService).logEvent(
                eq(SYSTEM_ACTOR_ID),
                eq("DELIVERY_CONFIRMED"),
                eq("SERVICE_REMINDER"),
                eq(REMINDER_ID),
                anyString(),
                anyString(),
                anyString(),
                isNull()
        );

        assertThrows(
                IllegalStateException.class,
                () -> service.markReminderDelivered(
                        NOTIFICATION_ID
                )
        );
    }

    // =====================================================
    // LOCK ORDER AND AUDIT ORDER
    // =====================================================

    @Test
    void notificationShouldBeLockedBeforeReminder() {

        mockNotification();

        mockReminder();

        mockSuccessfulSave();

        service.markReminderDelivered(NOTIFICATION_ID);

        var order = inOrder(
                notificationRepository,
                reminderRepository,
                systemAuditActor,
                auditLogService
        );

        order.verify(notificationRepository)
                .findByIdForUpdate(NOTIFICATION_ID);

        order.verify(reminderRepository)
                .findLockedByNotificationId(NOTIFICATION_ID);

        order.verify(systemAuditActor).getId();

        order.verify(reminderRepository).save(reminder);

        order.verify(auditLogService).logEvent(
                eq(SYSTEM_ACTOR_ID),
                eq("DELIVERY_CONFIRMED"),
                eq("SERVICE_REMINDER"),
                eq(REMINDER_ID),
                anyString(),
                anyString(),
                anyString(),
                isNull()
        );
    }

    // =====================================================
    // TEST HELPERS
    // =====================================================

    private void mockNotification() {

        when(notificationRepository.findByIdForUpdate(
                NOTIFICATION_ID
        )).thenReturn(Optional.of(notification));
    }

    private void mockReminder() {

        when(reminderRepository.findLockedByNotificationId(
                NOTIFICATION_ID
        )).thenReturn(List.of(reminder));
    }

    private void mockSuccessfulSave() {

        when(systemAuditActor.getId())
                .thenReturn(SYSTEM_ACTOR_ID);

        when(reminderRepository.save(reminder))
                .thenReturn(reminder);
    }

    private void assertNotificationIgnored() {

        mockNotification();

        service.markReminderDelivered(NOTIFICATION_ID);

        assertEquals(
                ServiceReminderStatus.PENDING,
                reminder.getStatus()
        );

        verifyNoInteractions(
                reminderRepository,
                auditLogService,
                systemAuditActor
        );
    }

    private void assertRelationshipRejected() {

        mockNotification();

        mockReminder();

        assertThrows(
                IllegalStateException.class,
                () -> service.markReminderDelivered(
                        NOTIFICATION_ID
                )
        );

        assertEquals(
                ServiceReminderStatus.PENDING,
                reminder.getStatus()
        );

        verify(reminderRepository, never()).save(any());

        verifyNoInteractions(
                auditLogService,
                systemAuditActor
        );
    }
}
