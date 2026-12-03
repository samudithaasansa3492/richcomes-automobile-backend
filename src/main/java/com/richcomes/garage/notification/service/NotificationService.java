package com.richcomes.garage.notification.service;

import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.audit.service.SystemAuditActor;

import com.richcomes.garage.notification.dto.NotificationResponse;
import com.richcomes.garage.notification.dto.NotificationSendRequest;

import com.richcomes.garage.notification.entity.Notification;

import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationStatus;
import com.richcomes.garage.notification.enums.NotificationDeliveryStatus;

import com.richcomes.garage.notification.repository.NotificationRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import org.springframework.http.HttpStatus;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@Transactional
public class NotificationService {

    private final NotificationRepository notificationRepository;

    private final AuditLogService auditLogService;

    private final NotificationConsentService consentService;

    private final SystemAuditActor systemAuditActor;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public NotificationService(

            NotificationRepository notificationRepository,

            AuditLogService auditLogService,

            NotificationConsentService consentService,

            SystemAuditActor systemAuditActor) {

        this.notificationRepository =
                notificationRepository;

        this.auditLogService =
                auditLogService;

        this.consentService =
                consentService;

        this.systemAuditActor =
                systemAuditActor;
    }

    // =====================================================
    // CREATE AND QUEUE NOTIFICATION
    // =====================================================

    public NotificationResponse sendNotification(
            NotificationSendRequest request) {

        // Validate request.

        if (request == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Notification request is required"
            );
        }

        // Validate optional relationship IDs.

        validateOptionalId(
                request.getCustomerId(),
                "Customer ID"
        );

        validateOptionalId(
                request.getVehicleId(),
                "Vehicle ID"
        );

        validateOptionalId(
                request.getAppointmentId(),
                "Appointment ID"
        );

        // Validate type and channel.

        if (request.getType() == null

                || request.getChannel() == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Notification type and channel are required"
            );
        }

        // Validate notification message.

        if (request.getMessage() == null

                || request.getMessage().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Notification message cannot be blank"
            );
        }

        if (request.getMessage().length() > 5000) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Notification message cannot exceed 5000 characters"
            );
        }

        // Validate recipient.

        if (request.getRecipient() == null

                || request.getRecipient().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Recipient is required"
            );
        }

        String recipient =
                request.getRecipient().trim();

        if (recipient.length() > 150) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Recipient cannot exceed 150 characters"
            );
        }

        // Verify customer consent and contact ownership.

        if (!consentService.isAllowed(

                request.getCustomerId(),

                request.getChannel(),

                recipient)) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Customer contact or consent invalid"
            );
        }

        // Resolve the approved audit actor.

        long actorId =
                systemAuditActor.getId();

        // Create notification entity.

        Notification notification =
                new Notification();

        notification.setCustomerId(
                request.getCustomerId()
        );

        notification.setVehicleId(
                request.getVehicleId()
        );

        notification.setAppointmentId(
                request.getAppointmentId()
        );

        notification.setType(
                request.getType()
        );

        notification.setChannel(
                request.getChannel()
        );

        notification.setRecipient(
                recipient
        );

        notification.setMessage(
                request.getMessage().trim()
        );

        // Initialize retry information.

        notification.setRetryCount(0);

        notification.setNextRetryAt(null);

        notification.setProviderMessageId(null);

        notification.setSentAt(null);

        // =================================================
        // B03 - INITIALIZE PROVIDER DELIVERY TRACKING
        // =================================================

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.UNKNOWN
        );

        notification.setDeliveredAt(null);

        notification.setProviderErrorCode(null);

        notification.setLastCallbackAt(null);

        // =================================================
        // APPLICATION SUBMISSION STATUS
        // =================================================

        if (validateRecipient(

                request.getChannel(),

                recipient)) {

            notification.setStatus(
                    NotificationStatus.PENDING
            );

            notification.setFailureReason(null);

        } else {

            notification.setStatus(
                    NotificationStatus.FAILED
            );

            notification.setFailureReason(
                    "Invalid recipient address format for channel "
                            + request.getChannel()
            );
        }

        // Save notification.

        Notification saved =
                notificationRepository.save(notification);

        // =================================================
        // AUDIT LOG - NOTIFICATION CREATION
        // =================================================

        String newValue =

                "type=" + saved.getType()

                + ", channel=" + saved.getChannel()

                + ", recipient="

                + maskRecipient(
                        saved.getRecipient(),
                        saved.getChannel()
                )

                + ", status=" + saved.getStatus()

                + ", deliveryStatus="
                        + saved.getDeliveryStatus();

        auditLogService.logEvent(

                actorId,

                "CREATE",

                "NOTIFICATION",

                saved.getId(),

                null,

                newValue,

                "Notification created: "
                        + saved.getType()
                        + " via "
                        + saved.getChannel(),

                null
        );

        return mapToResponse(saved);
    }

    // =====================================================
    // GET ALL NOTIFICATIONS
    // =====================================================

    @Transactional(readOnly = true)
    public Page<NotificationResponse> getAllNotifications(

            NotificationStatus status,

            NotificationChannel channel,

            int page,

            int size) {

        if (page < 0 || size < 1 || size > 100) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page must be non-negative and size must be 1 to 100"
            );
        }

        Pageable pageable =
                PageRequest.of(page, size);

        Page<Notification> notifications;

        if (status != null && channel != null) {

            notifications = notificationRepository

                    .findByStatusAndChannelOrderByCreatedAtDescIdDesc(

                            status,

                            channel,

                            pageable
                    );

        } else if (status != null) {

            notifications = notificationRepository

                    .findByStatusOrderByCreatedAtDescIdDesc(

                            status,

                            pageable
                    );

        } else if (channel != null) {

            notifications = notificationRepository

                    .findByChannelOrderByCreatedAtDescIdDesc(

                            channel,

                            pageable
                    );

        } else {

            notifications = notificationRepository

                    .findAllByOrderByCreatedAtDescIdDesc(

                            pageable
                    );
        }

        return notifications.map(
                this::mapToResponse
        );
    }

    // =====================================================
    // GET NOTIFICATION BY ID
    // =====================================================

    @Transactional(readOnly = true)
    public NotificationResponse getNotificationById(
            Long id) {

        return mapToResponse(
                findNotificationById(id)
        );
    }

    // =====================================================
    // GET NOTIFICATIONS BY CUSTOMER
    // =====================================================

    @Transactional(readOnly = true)
    public List<NotificationResponse>
    getNotificationsByCustomer(Long customerId) {

        validateRequiredId(
                customerId,
                "Customer ID"
        );

        return notificationRepository

                .findByCustomerIdOrderByCreatedAtDesc(
                        customerId
                )

                .stream()

                .map(this::mapToResponse)

                .toList();
    }

    // =====================================================
    // GET NOTIFICATIONS BY VEHICLE
    // =====================================================

    @Transactional(readOnly = true)
    public List<NotificationResponse>
    getNotificationsByVehicle(Long vehicleId) {

        validateRequiredId(
                vehicleId,
                "Vehicle ID"
        );

        return notificationRepository

                .findByVehicleIdOrderByCreatedAtDesc(
                        vehicleId
                )

                .stream()

                .map(this::mapToResponse)

                .toList();
    }

    // =====================================================
    // MANUAL RETRY
    // =====================================================

    public NotificationResponse retryNotification(
            Long id) {

        validateRequiredId(
                id,
                "Notification ID"
        );

        notificationRepository

                .findByIdForUpdate(id)

                .orElseThrow(() ->

                        new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "Notification not found"
                        ));

        /*
         * Manual resend remains intentionally blocked.
         *
         * FAILED can represent:
         *
         * - A rejected submission
         * - A reserved submission
         * - An uncertain provider outcome
         *
         * Automatically requeueing these records
         * could result in duplicate notifications.
         */

        throw new ResponseStatusException(

                HttpStatus.CONFLICT,

                "Manual resend requires provider reconciliation and approval"
        );
    }

    // =====================================================
    // PRESERVE NOTIFICATION HISTORY
    // =====================================================

    public void deleteNotification(
            Long id) {

        findNotificationById(id);

        throw new ResponseStatusException(

                HttpStatus.CONFLICT,

                "Notification records cannot be deleted because "
                        + "they are needed for audit and reporting"
        );
    }

    // =====================================================
    // VALIDATE RECIPIENT
    // =====================================================

    private boolean validateRecipient(

            NotificationChannel channel,

            String recipient) {

        if (channel == null

                || recipient == null

                || recipient.isBlank()) {

            return false;
        }

        String clean =
                recipient.trim();

        return switch (channel) {

            case SMS ->

                    clean.matches(
                            "^(?:\\+94|0)7[0-9]{8}$"
                    );

            case EMAIL ->

                    clean.matches(
                            "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
                    );

            case SYSTEM -> true;
        };
    }

    // =====================================================
    // VALIDATE OPTIONAL ID
    // =====================================================

    private void validateOptionalId(

            Long id,

            String fieldName) {

        if (id != null && id <= 0) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    fieldName + " must be positive"
            );
        }
    }

    // =====================================================
    // VALIDATE REQUIRED ID
    // =====================================================

    private void validateRequiredId(

            Long id,

            String fieldName) {

        if (id == null || id <= 0) {

            throw new ResponseStatusException(

                    HttpStatus.BAD_REQUEST,

                    fieldName + " must be positive"
            );
        }
    }

    // =====================================================
    // FIND NOTIFICATION
    // =====================================================

    private Notification findNotificationById(
            Long id) {

        validateRequiredId(
                id,
                "Notification ID"
        );

        return notificationRepository

                .findById(id)

                .orElseThrow(() ->

                        new ResponseStatusException(

                                HttpStatus.NOT_FOUND,

                                "Notification with ID "
                                        + id
                                        + " not found"
                        ));
    }

    // =====================================================
    // MASK RECIPIENT FOR AUDIT LOGS
    // =====================================================

    private String maskRecipient(

            String recipient,

            NotificationChannel channel) {

        if (recipient == null

                || recipient.length() < 4) {

            return "****";
        }

        if (channel == NotificationChannel.EMAIL) {

            int atIndex =
                    recipient.indexOf('@');

            if (atIndex < 0) {

                return "****";
            }

            if (atIndex <= 2) {

                return "****"
                        + recipient.substring(atIndex);
            }

            return recipient.substring(0, 2)

                    + "****"

                    + recipient.substring(atIndex);
        }

        if (recipient.length() <= 4) {

            return "****";
        }

        return recipient.substring(0, 3)

                + "****"

                + recipient.substring(
                        recipient.length() - 1
                );
    }

    // =====================================================
    // ENTITY TO RESPONSE DTO
    // =====================================================

    public NotificationResponse mapToResponse(
            Notification notification) {

        NotificationResponse response =
                new NotificationResponse();

        response.setId(
                notification.getId()
        );

        response.setCustomerId(
                notification.getCustomerId()
        );

        response.setVehicleId(
                notification.getVehicleId()
        );

        response.setAppointmentId(
                notification.getAppointmentId()
        );

        response.setType(
                notification.getType()
        );

        response.setChannel(
                notification.getChannel()
        );

        response.setRecipient(
                notification.getRecipient()
        );

        response.setMessage(
                notification.getMessage()
        );

        response.setStatus(
                notification.getStatus()
        );

        response.setSentAt(
                notification.getSentAt()
        );

        response.setFailureReason(
                notification.getFailureReason()
        );

        response.setCreatedAt(
                notification.getCreatedAt()
        );

        response.setUpdatedAt(
                notification.getUpdatedAt()
        );

        response.setRetryCount(
                notification.getRetryCount()
        );

        response.setNextRetryAt(
                notification.getNextRetryAt()
        );

        response.setProviderMessageId(
                notification.getProviderMessageId()
        );

        // =================================================
        // B03 - MAP DELIVERY TRACKING FIELDS
        // =================================================

        response.setDeliveryStatus(
                notification.getDeliveryStatus()
        );

        response.setDeliveredAt(
                notification.getDeliveredAt()
        );

        response.setProviderErrorCode(
                notification.getProviderErrorCode()
        );

        response.setLastCallbackAt(
                notification.getLastCallbackAt()
        );

        return response;
    }
}
