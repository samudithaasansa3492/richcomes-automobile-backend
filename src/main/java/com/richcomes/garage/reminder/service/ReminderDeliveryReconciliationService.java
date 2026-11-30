package com.richcomes.garage.reminder.service;

import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.audit.service.SystemAuditActor;

import com.richcomes.garage.notification.entity.Notification;
import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationDeliveryStatus;
import com.richcomes.garage.notification.enums.NotificationStatus;
import com.richcomes.garage.notification.enums.NotificationType;
import com.richcomes.garage.notification.repository.NotificationRepository;

import com.richcomes.garage.reminder.entity.ServiceReminder;
import com.richcomes.garage.reminder.enums.ServiceReminderStatus;
import com.richcomes.garage.reminder.repository.ServiceReminderRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
public class ReminderDeliveryReconciliationService {

    private final ServiceReminderRepository reminderRepository;

    private final NotificationRepository notificationRepository;

    private final AuditLogService auditLogService;

    private final SystemAuditActor systemAuditActor;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ReminderDeliveryReconciliationService(
            ServiceReminderRepository reminderRepository,
            NotificationRepository notificationRepository,
            AuditLogService auditLogService,
            SystemAuditActor systemAuditActor) {

        this.reminderRepository = reminderRepository;
        this.notificationRepository = notificationRepository;
        this.auditLogService = auditLogService;
        this.systemAuditActor = systemAuditActor;
    }

    // =====================================================
    // RECONCILE CONFIRMED REMINDER DELIVERY
    // =====================================================

    @Transactional
    public void markReminderDelivered(Long notificationId) {

        if (notificationId == null || notificationId <= 0) {

            throw new IllegalArgumentException(
                    "Notification ID must be positive"
            );
        }

        // Lock notification before inspecting its state.

        Notification notification =
                notificationRepository
                        .findByIdForUpdate(notificationId)
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "Notification not found"
                                )
                        );

        // Only service reminder SMS notifications
        // are supported by this reconciliation workflow.

        if (notification.getType()
                != NotificationType.SERVICE_REMINDER

                || notification.getChannel()
                != NotificationChannel.SMS) {

            return;
        }

        // Provider acceptance alone does not establish
        // confirmed delivery.

        if (notification.getStatus()
                != NotificationStatus.SENT

                || notification.getDeliveryStatus()
                != NotificationDeliveryStatus.DELIVERED

                || notification.getDeliveredAt() == null) {

            return;
        }

        // Find and lock the linked reminder.

        List<ServiceReminder> reminders =
                reminderRepository
                        .findLockedByNotificationId(
                                notificationId
                        );

        if (reminders.isEmpty()) {
            return;
        }

        // A notification must not belong to
        // multiple service reminders.

        if (reminders.size() > 1) {

            throw new IllegalStateException(
                    "Multiple reminders reference the same notification"
            );
        }

        ServiceReminder reminder = reminders.getFirst();

        // Validate the notification relationship.

        if (!Objects.equals(
                reminder.getNotificationId(),
                notificationId)

                || !Objects.equals(
                reminder.getCustomerId(),
                notification.getCustomerId())

                || !Objects.equals(
                reminder.getVehicleId(),
                notification.getVehicleId())) {

            throw new IllegalStateException(
                    "Reminder and notification relationship mismatch"
            );
        }

        // Repeated delivery events must not create
        // duplicate state transitions or audit entries.

        if (reminder.getStatus()
                == ServiceReminderStatus.SENT) {

            return;
        }

        // Do not overwrite cancelled reminders.

        if (reminder.getStatus()
                != ServiceReminderStatus.PENDING) {

            return;
        }

        long actorUserId =
                systemAuditActor.getId();

        // Capture the previous state.

        String oldValue =
                "status=" + reminder.getStatus()
                        + ", notificationId="
                        + notificationId;

        // Confirm reminder delivery.

        reminder.setStatus(
                ServiceReminderStatus.SENT
        );

        ServiceReminder saved =
                reminderRepository.save(reminder);

        String newValue =
                "status=" + saved.getStatus()
                        + ", notificationId="
                        + notificationId
                        + ", deliveredAt="
                        + notification.getDeliveredAt();

        // F4 - Record confirmed reminder delivery.

        auditLogService.logEvent(

                actorUserId,

                "DELIVERY_CONFIRMED",

                "SERVICE_REMINDER",

                saved.getId(),

                oldValue,

                newValue,

                "Service reminder SMS delivery confirmed",

                null
        );
    }
}
