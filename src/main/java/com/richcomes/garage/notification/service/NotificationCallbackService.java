package com.richcomes.garage.notification.service;

import com.richcomes.garage.notification.entity.Notification;
import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationStatus;
import com.richcomes.garage.notification.enums.NotificationDeliveryStatus;
import com.richcomes.garage.notification.repository.NotificationRepository;
import com.richcomes.garage.reminder.service.ReminderDeliveryReconciliationService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

@Service
public class NotificationCallbackService {

    private static final Logger log =
            LoggerFactory.getLogger(
                    NotificationCallbackService.class
            );

    private static final Pattern MESSAGE_SID_PATTERN =
            Pattern.compile(
                    "^(?:SM|MM)[a-fA-F0-9]{32}$"
            );

    private final NotificationRepository repository;

    private final ReminderDeliveryReconciliationService
            reminderDeliveryReconciliationService;

    public NotificationCallbackService(
            NotificationRepository repository,
            ReminderDeliveryReconciliationService
                    reminderDeliveryReconciliationService) {

        this.repository = repository;
        this.reminderDeliveryReconciliationService =
                reminderDeliveryReconciliationService;
    }

    // =====================================================
    // UPDATE PROVIDER DELIVERY STATUS
    // =====================================================

    @Transactional
    public void updateDeliveryStatus(

            Long notificationId,

            String providerMessageId,

            String providerStatus,

            String providerErrorCode) {

        // Validate callback information.

        validateCallback(
                notificationId,
                providerMessageId,
                providerStatus,
                providerErrorCode
        );

        // Convert provider status to internal status.

        NotificationDeliveryStatus incomingStatus =
                mapProviderStatus(providerStatus);

        // Lock the notification.

        Notification notification =
                repository.findByIdForUpdate(
                        notificationId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Notification not found"
                        ));

        // Verify notification channel.

        if (notification.getChannel()
                != NotificationChannel.SMS) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Callback channel mismatch"
            );
        }

        // Protect against callbacks received before
        // provider submission has been recorded.

        if (notification.getProviderMessageId() == null
                || notification.getProviderMessageId()
                        .isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Provider submission requires reconciliation"
            );
        }

        // Verify provider message identity.

        if (!Objects.equals(
                notification.getProviderMessageId(),
                providerMessageId)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Provider message ID mismatch"
            );
        }

        // Only process recorded, accepted submissions.

        if (notification.getStatus()
                != NotificationStatus.SENT) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Notification submission requires reconciliation"
            );
        }

        NotificationDeliveryStatus currentStatus =
                notification.getDeliveryStatus();

        if (currentStatus == null) {

            currentStatus =
                    NotificationDeliveryStatus.UNKNOWN;
        }

        // Ignore duplicate callbacks.

        if (currentStatus == incomingStatus) {

            if (currentStatus == NotificationDeliveryStatus.DELIVERED) {
                reminderDeliveryReconciliationService
                        .markReminderDelivered(notificationId);
            }

            log.debug(
                    "Duplicate callback ignored: notificationId={}, status={}",
                    notificationId,
                    incomingStatus
            );

            return;
        }

        // Protect terminal delivery states.

        if (isTerminal(currentStatus)) {

            log.warn(
                    "Callback ignored for terminal notification: id={}, current={}, incoming={}",
                    notificationId,
                    currentStatus,
                    incomingStatus
            );

            return;
        }

        // Protect against out-of-order callbacks.

        if (!isAllowedTransition(
                currentStatus,
                incomingStatus)) {

            log.debug(
                    "Out-of-order callback ignored: id={}, current={}, incoming={}",
                    notificationId,
                    currentStatus,
                    incomingStatus
            );

            return;
        }

        // Record callback receipt time.

        Instant now = Instant.now();

        notification.setDeliveryStatus(
                incomingStatus
        );

        notification.setLastCallbackAt(now);

        // Record confirmed delivery.

        if (incomingStatus
                == NotificationDeliveryStatus.DELIVERED) {

            notification.setDeliveredAt(now);

            notification.setProviderErrorCode(null);
        }

        // Record provider delivery failure.

        else if (incomingStatus
                    == NotificationDeliveryStatus.FAILED

                || incomingStatus
                    == NotificationDeliveryStatus.UNDELIVERED) {

            notification.setProviderErrorCode(
                    normalizeErrorCode(providerErrorCode)
            );
        }

        // Non-terminal delivery progress.

        else {

            notification.setProviderErrorCode(null);
        }

        // Preserve application submission status.
        //
        // NotificationStatus.SENT means accepted
        // by the external provider.
        //
        // NotificationDeliveryStatus describes
        // the subsequent delivery outcome.

        repository.save(notification);

        if (incomingStatus == NotificationDeliveryStatus.DELIVERED) {
            reminderDeliveryReconciliationService
                    .markReminderDelivered(notificationId);
        }

        log.info(
                "Delivery status updated: id={}, previous={}, current={}",
                notificationId,
                currentStatus,
                incomingStatus
        );
    }

    // =====================================================
    // VALIDATE CALLBACK
    // =====================================================

    private void validateCallback(

            Long notificationId,

            String providerMessageId,

            String providerStatus,

            String providerErrorCode) {

        if (notificationId == null
                || notificationId <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid notification ID"
            );
        }

        if (providerMessageId == null

                || !MESSAGE_SID_PATTERN
                        .matcher(providerMessageId)
                        .matches()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid provider message ID"
            );
        }

        if (providerStatus == null

                || providerStatus.isBlank()

                || providerStatus.length() > 30) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid provider delivery status"
            );
        }

        if (providerErrorCode != null
                && providerErrorCode.length() > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid provider error code"
            );
        }
    }

    // =====================================================
    // MAP PROVIDER STATUS
    // =====================================================

    private NotificationDeliveryStatus mapProviderStatus(
            String providerStatus) {

        return switch (
                providerStatus.trim()
                        .toLowerCase(Locale.ROOT)
        ) {

            case "accepted", "queued" ->
                    NotificationDeliveryStatus.QUEUED;

            case "sending" ->
                    NotificationDeliveryStatus.SENDING;

            case "sent" ->
                    NotificationDeliveryStatus.SENT;

            case "delivered" ->
                    NotificationDeliveryStatus.DELIVERED;

            case "undelivered" ->
                    NotificationDeliveryStatus.UNDELIVERED;

            case "failed" ->
                    NotificationDeliveryStatus.FAILED;

            default ->
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Unsupported provider delivery status"
                    );
        };
    }

    // =====================================================
    // TERMINAL STATUS CHECK
    // =====================================================

    private boolean isTerminal(
            NotificationDeliveryStatus status) {

        return status
                    == NotificationDeliveryStatus.DELIVERED

                || status
                    == NotificationDeliveryStatus.UNDELIVERED

                || status
                    == NotificationDeliveryStatus.FAILED;
    }

    // =====================================================
    // DELIVERY TRANSITION VALIDATION
    // =====================================================

    private boolean isAllowedTransition(

            NotificationDeliveryStatus current,

            NotificationDeliveryStatus incoming) {

        if (isTerminal(current)) {

            return false;
        }

        if (incoming
                == NotificationDeliveryStatus.UNKNOWN) {

            return false;
        }

        return switch (current) {

            case UNKNOWN -> true;

            case QUEUED ->

                    incoming
                        == NotificationDeliveryStatus.SENDING

                    || incoming
                        == NotificationDeliveryStatus.SENT

                    || isTerminal(incoming);

            case SENDING ->

                    incoming
                        == NotificationDeliveryStatus.SENT

                    || isTerminal(incoming);

            case SENT ->

                    isTerminal(incoming);

            case DELIVERED,
                 UNDELIVERED,
                 FAILED -> false;
        };
    }

    // =====================================================
    // NORMALIZE PROVIDER ERROR CODE
    // =====================================================

    private String normalizeErrorCode(
            String errorCode) {

        if (errorCode == null
                || errorCode.isBlank()) {

            return null;
        }

        return errorCode.trim();
    }
}
