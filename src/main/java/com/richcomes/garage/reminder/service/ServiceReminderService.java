package com.richcomes.garage.reminder.service;

import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.audit.service.SystemAuditActor;

import com.richcomes.garage.history.entity.ServiceHistory;
import com.richcomes.garage.history.repository.ServiceHistoryRepository;
import com.richcomes.garage.history.service.VehicleCustomerResolver;

import com.richcomes.garage.reminder.dto.GenerateReminderRequest;
import com.richcomes.garage.reminder.dto.ServiceReminderCreateRequest;
import com.richcomes.garage.reminder.dto.ServiceReminderResponse;
import com.richcomes.garage.reminder.dto.ServiceReminderUpdateRequest;
import com.richcomes.garage.reminder.entity.ServiceReminder;
import com.richcomes.garage.reminder.enums.ServiceReminderStatus;
import com.richcomes.garage.reminder.repository.ServiceReminderRepository;

import com.richcomes.garage.notification.service.NotificationService;
import com.richcomes.garage.notification.dto.NotificationSendRequest;
import com.richcomes.garage.notification.dto.NotificationResponse;
import com.richcomes.garage.notification.enums.NotificationType;
import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationStatus;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

@Service
@Transactional
public class ServiceReminderService {

    private static final ZoneId BUSINESS_ZONE =
            ZoneId.of("Asia/Colombo");

    private static final int REMINDER_LEAD_DAYS = 7;

    private final ServiceReminderRepository reminderRepository;

    private final ServiceHistoryRepository serviceHistoryRepository;

    private final NotificationService notificationService;

    private final AuditLogService auditLogService;

    private final SystemAuditActor systemAuditActor;

    private final VehicleCustomerResolver vehicleCustomerResolver;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ServiceReminderService(
            ServiceReminderRepository reminderRepository,
            ServiceHistoryRepository serviceHistoryRepository,
            NotificationService notificationService,
            AuditLogService auditLogService,
            SystemAuditActor systemAuditActor,
            VehicleCustomerResolver vehicleCustomerResolver) {

        this.reminderRepository = reminderRepository;
        this.serviceHistoryRepository = serviceHistoryRepository;
        this.notificationService = notificationService;
        this.auditLogService = auditLogService;
        this.systemAuditActor = systemAuditActor;
        this.vehicleCustomerResolver = vehicleCustomerResolver;
    }

    private LocalDate today() {
        return LocalDate.now(BUSINESS_ZONE);
    }

    // =====================================================
    // CREATE REMINDER
    // =====================================================

    public ServiceReminderResponse createReminder(
            ServiceReminderCreateRequest request) {

        if (request == null) {
            throw badRequest("Reminder request is required");
        }

        validateId(request.getVehicleId(), "Vehicle");
        validateId(request.getCustomerId(), "Customer");

        validateOwnership(
                request.getVehicleId(),
                request.getCustomerId()
        );

        validateSchedule(
                request.getNextServiceDate(),
                request.getReminderDate()
        );

        validateMessage(request.getMessage());

        if (request.getServiceHistoryId() != null) {

            ServiceHistory history =
                    findHistoryById(request.getServiceHistoryId());

            if (!Objects.equals(
                    history.getVehicleId(),
                    request.getVehicleId())) {

                throw badRequest(
                        "Vehicle does not match service history"
                );
            }

            if (!Objects.equals(
                    history.getNextServiceDate(),
                    request.getNextServiceDate())) {

                throw badRequest(
                        "Next service date does not match service history"
                );
            }

            checkDuplicateHistoryReminder(history.getId());
        }

        long actorId = systemAuditActor.getId();

        ServiceReminder reminder = new ServiceReminder();

        reminder.setVehicleId(request.getVehicleId());
        reminder.setCustomerId(request.getCustomerId());
        reminder.setServiceHistoryId(request.getServiceHistoryId());
        reminder.setNextServiceDate(request.getNextServiceDate());
        reminder.setReminderDate(request.getReminderDate());
        reminder.setMessage(request.getMessage().trim());
        reminder.setAiSuggestedDate(request.getAiSuggestedDate());
        reminder.setStatus(ServiceReminderStatus.PENDING);

        ServiceReminder saved =
                reminderRepository.save(reminder);

        auditLogService.logEvent(
                actorId,
                "CREATE",
                "SERVICE_REMINDER",
                saved.getId(),
                null,
                reminderSnapshot(saved),
                "Service reminder created",
                null
        );

        return mapToResponse(saved);
    }

    // =====================================================
    // GENERATE REMINDER FROM SERVICE HISTORY
    // =====================================================

    public ServiceReminderResponse generateFromServiceHistory(
            GenerateReminderRequest request) {

        if (request == null) {
            throw badRequest("Reminder request is required");
        }

        validateId(
                request.getServiceHistoryId(),
                "Service history"
        );

        validateId(
                request.getCustomerId(),
                "Customer"
        );

        ServiceHistory history =
                findHistoryById(
                        request.getServiceHistoryId()
                );

        validateOwnership(
                history.getVehicleId(),
                request.getCustomerId()
        );

        checkDuplicateHistoryReminder(history.getId());

        LocalDate nextServiceDate =
                history.getNextServiceDate();

        if (nextServiceDate == null) {

            throw badRequest(
                    "Next service date is missing in service history"
            );
        }

        LocalDate reminderDate =
                nextServiceDate.minusDays(REMINDER_LEAD_DAYS);

        validateSchedule(
                nextServiceDate,
                reminderDate
        );

        return createFromHistory(
                history,
                request.getCustomerId(),
                systemAuditActor.getId(),
                null
        );
    }

    // =====================================================
    // SHARED AUTOMATIC REMINDER CREATION
    // =====================================================

    private ServiceReminderResponse createFromHistory(
            ServiceHistory history,
            Long customerId,
            Long actorUserId,
            String ipAddress) {

        validateId(actorUserId, "Actor user");

        ServiceReminder reminder = new ServiceReminder();

        reminder.setVehicleId(history.getVehicleId());
        reminder.setCustomerId(customerId);
        reminder.setServiceHistoryId(history.getId());
        reminder.setNextServiceDate(history.getNextServiceDate());

        reminder.setReminderDate(
                history.getNextServiceDate()
                        .minusDays(REMINDER_LEAD_DAYS)
        );

        reminder.setMessage(buildReminderMessage(history));
        reminder.setAiSuggestedDate(null);
        reminder.setStatus(ServiceReminderStatus.PENDING);

        ServiceReminder saved =
                reminderRepository.save(reminder);

        auditLogService.logEvent(
                actorUserId,
                "CREATE",
                "SERVICE_REMINDER",
                saved.getId(),
                null,
                reminderSnapshot(saved),
                "Service reminder generated from service history",
                ipAddress
        );

        return mapToResponse(saved);
    }

    // =====================================================
    // F1 - SYNCHRONIZE REMINDER WITH SERVICE HISTORY
    // =====================================================

    public void synchronizeFromServiceHistory(
            Long historyId,
            Long actorUserId,
            String ipAddress) {

        validateId(historyId, "Service history");
        validateId(actorUserId, "Actor user");

        ServiceHistory history =
                findHistoryById(historyId);

        List<ServiceReminder> existingReminders =
                reminderRepository
                        .findByServiceHistoryId(historyId)
                        .stream()
                        .toList();

        if (existingReminders.size() > 1) {

            throw conflict(
                    "Multiple reminders exist for this service history"
            );
        }

        LocalDate nextServiceDate =
                history.getNextServiceDate();

        // No reminder currently exists.

        if (existingReminders.isEmpty()) {

            if (nextServiceDate == null) {
                return;
            }

            LocalDate reminderDate =
                    nextServiceDate.minusDays(REMINDER_LEAD_DAYS);

            if (reminderDate.isBefore(today())) {
                return;
            }

            Long customerId =
                    resolveCustomerId(history.getVehicleId());

            createFromHistory(
                    history,
                    customerId,
                    actorUserId,
                    ipAddress
            );

            return;
        }

        // Lock existing reminder before updating.

        ServiceReminder reminder =
                findLockedReminder(
                        existingReminders.get(0).getId()
                );

        ensureEditable(reminder);

        if (nextServiceDate == null) {

            throw conflict(
                    "Cannot remove the next service date "
                    + "while a linked reminder exists"
            );
        }

        LocalDate reminderDate =
                nextServiceDate.minusDays(REMINDER_LEAD_DAYS);

        validateSchedule(
                nextServiceDate,
                reminderDate
        );

        Long customerId =
                resolveCustomerId(history.getVehicleId());

        String oldValue =
                reminderSnapshot(reminder);

        reminder.setCustomerId(customerId);
        reminder.setNextServiceDate(nextServiceDate);
        reminder.setReminderDate(reminderDate);
        reminder.setMessage(buildReminderMessage(history));

        // Old AI suggestion may no longer be relevant.
        reminder.setAiSuggestedDate(null);

        String newValue =
                reminderSnapshot(reminder);

        if (Objects.equals(oldValue, newValue)) {
            return;
        }

        ServiceReminder saved =
                reminderRepository.save(reminder);

        auditLogService.logEvent(
                actorUserId,
                "UPDATE",
                "SERVICE_REMINDER",
                saved.getId(),
                oldValue,
                newValue,
                "Reminder synchronized with service history",
                ipAddress
        );
    }

    // =====================================================
    // GET ALL REMINDERS
    // =====================================================

    @Transactional(readOnly = true)
    public List<ServiceReminderResponse> getAllReminders(
            ServiceReminderStatus status) {

        List<ServiceReminder> reminders;

        if (status != null) {

            reminders =
                    reminderRepository
                            .findByStatusOrderByReminderDateAsc(
                                    status
                            );

        } else {

            reminders = reminderRepository.findAll();
        }

        return reminders.stream()
                .map(this::mapToResponse)
                .toList();
    }

    // =====================================================
    // GET REMINDER BY ID
    // =====================================================

    @Transactional(readOnly = true)
    public ServiceReminderResponse getReminderById(Long id) {

        return mapToResponse(
                findReminderById(id)
        );
    }

    // =====================================================
    // GET REMINDERS BY VEHICLE
    // =====================================================

    @Transactional(readOnly = true)
    public List<ServiceReminderResponse> getRemindersByVehicle(
            Long vehicleId) {

        validateId(vehicleId, "Vehicle");

        return reminderRepository
                .findByVehicleIdOrderByNextServiceDateAsc(vehicleId)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    // =====================================================
    // GET REMINDERS BY CUSTOMER
    // =====================================================

    @Transactional(readOnly = true)
    public List<ServiceReminderResponse> getRemindersByCustomer(
            Long customerId) {

        validateId(customerId, "Customer");

        return reminderRepository
                .findByCustomerIdOrderByReminderDateAsc(customerId)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    // =====================================================
    // GET DUE REMINDERS
    // =====================================================

    @Transactional(readOnly = true)
    public List<ServiceReminderResponse> getDueReminders() {

        LocalDate currentDate = today();

        return reminderRepository
                .findByStatusAndNotificationIdIsNullAndReminderDateLessThanEqual(
                        ServiceReminderStatus.PENDING,
                        currentDate
                )
                .stream()
                .filter(reminder ->
                        reminder.getNextServiceDate() != null
                        && !reminder.getNextServiceDate()
                                .isBefore(currentDate)
                )
                .map(this::mapToResponse)
                .toList();
    }

    // =====================================================
    // QUEUE NOTIFICATION FOR REMINDER
    // =====================================================

    public ServiceReminderResponse sendReminder(
            Long id,
            String recipient) {

        ServiceReminder reminder =
                findLockedReminder(id);

        ensureEditable(reminder);

        LocalDate currentDate = today();

        if (reminder.getReminderDate() == null
                || reminder.getNextServiceDate() == null) {

            throw conflict(
                    "Reminder schedule is incomplete"
            );
        }

        if (reminder.getReminderDate().isAfter(currentDate)) {

            throw conflict(
                    "Reminder is not due yet"
            );
        }

        if (reminder.getNextServiceDate().isBefore(currentDate)) {

            throw conflict(
                    "The next service date has already passed"
            );
        }

        if (recipient == null || recipient.isBlank()) {

            throw badRequest(
                    "Customer phone number is required"
            );
        }

        // Confirm that the customer still owns the vehicle.

        validateOwnership(
                reminder.getVehicleId(),
                reminder.getCustomerId()
        );

        long actorId = systemAuditActor.getId();

        NotificationSendRequest request =
                new NotificationSendRequest();

        request.setCustomerId(reminder.getCustomerId());
        request.setVehicleId(reminder.getVehicleId());
        request.setType(NotificationType.SERVICE_REMINDER);
        request.setChannel(NotificationChannel.SMS);
        request.setRecipient(recipient.trim());
        request.setMessage(reminder.getMessage());

        // NotificationService must verify consent
        // and the customer's verified phone number.

        NotificationResponse notification =
                notificationService.sendNotification(request);

        if (notification == null) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Notification service returned no response"
            );
        }

        if (notification.getStatus()
                == NotificationStatus.FAILED) {

            // Do not mark a failed notification as queued.
            return mapToResponse(reminder);
        }

        if (notification.getStatus()
                != NotificationStatus.PENDING) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Unexpected notification status"
            );
        }

        if (notification.getId() == null
                || notification.getId() <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Notification service returned an invalid ID"
            );
        }

        String oldValue =
                reminderSnapshot(reminder);

        reminder.setNotificationId(notification.getId());

        ServiceReminder saved =
                reminderRepository.save(reminder);

        auditLogService.logEvent(
                actorId,
                "NOTIFICATION_QUEUED",
                "SERVICE_REMINDER",
                saved.getId(),
                oldValue,
                "notificationId=" + notification.getId()
                        + ", channel=" + NotificationChannel.SMS
                        + ", recipient=" + maskPhone(recipient),
                "Notification queued for service reminder",
                null
        );

        // PENDING is preserved because queueing does not
        // confirm provider acceptance or SMS delivery.

        return mapToResponse(saved);
    }

    // =====================================================
    // CANCEL REMINDER
    // =====================================================

    public ServiceReminderResponse cancelReminder(Long id) {

        return cancelReminder(
                id,
                systemAuditActor.getId(),
                null
        );
    }

    public ServiceReminderResponse cancelReminder(
            Long id,
            Long actorUserId,
            String ipAddress) {

        validateId(actorUserId, "Actor user");

        ServiceReminder reminder =
                findLockedReminder(id);

        ensureEditable(reminder);

        String oldValue =
                reminderSnapshot(reminder);

        reminder.setStatus(
                ServiceReminderStatus.CANCELLED
        );

        ServiceReminder saved =
                reminderRepository.save(reminder);

        auditLogService.logEvent(
                actorUserId,
                "CANCEL",
                "SERVICE_REMINDER",
                saved.getId(),
                oldValue,
                reminderSnapshot(saved),
                "Service reminder cancelled",
                ipAddress
        );

        return mapToResponse(saved);
    }

    // =====================================================
    // UPDATE REMINDER
    // =====================================================

    public ServiceReminderResponse updateReminder(
            Long id,
            ServiceReminderUpdateRequest request) {

        return updateReminder(
                id,
                request,
                systemAuditActor.getId(),
                null
        );
    }

    public ServiceReminderResponse updateReminder(
            Long id,
            ServiceReminderUpdateRequest request,
            Long actorUserId,
            String ipAddress) {

        if (request == null) {

            throw badRequest(
                    "Update request is required"
            );
        }

        validateId(actorUserId, "Actor user");

        ServiceReminder reminder =
                findLockedReminder(id);

        ensureEditable(reminder);

        LocalDate nextServiceDate =
                request.getNextServiceDate() != null
                        ? request.getNextServiceDate()
                        : reminder.getNextServiceDate();

        LocalDate reminderDate;

        if (request.getReminderDate() != null) {

            reminderDate = request.getReminderDate();

        } else if (request.getNextServiceDate() != null) {

            reminderDate =
                    nextServiceDate.minusDays(
                            REMINDER_LEAD_DAYS
                    );

        } else {

            reminderDate = reminder.getReminderDate();
        }

        validateSchedule(
                nextServiceDate,
                reminderDate
        );

        // History-linked reminders must not have
        // conflicting service dates.

        if (reminder.getServiceHistoryId() != null) {

            ServiceHistory history =
                    findHistoryById(
                            reminder.getServiceHistoryId()
                    );

            if (!Objects.equals(
                    history.getNextServiceDate(),
                    nextServiceDate)) {

                throw conflict(
                        "Update the linked service history "
                        + "to change the next service date"
                );
            }
        }

        if (request.getMessage() != null) {
            validateMessage(request.getMessage());
        }

        // IMPORTANT: capture before changing any values.

        String oldValue =
                reminderSnapshot(reminder);

        boolean dateChanged =
                !Objects.equals(
                        reminder.getNextServiceDate(),
                        nextServiceDate
                );

        reminder.setNextServiceDate(nextServiceDate);
        reminder.setReminderDate(reminderDate);

        if (request.getMessage() != null) {

            reminder.setMessage(
                    request.getMessage().trim()
            );

        } else if (dateChanged) {

            reminder.setMessage(
                    "Dear Customer, your vehicle is scheduled "
                    + "for periodic service on "
                    + nextServiceDate
                    + ". Please book an appointment with "
                    + "Richcomes Automobile."
            );
        }

        if (request.getAiSuggestedDate() != null) {

            reminder.setAiSuggestedDate(
                    request.getAiSuggestedDate()
            );
        }

        String newValue =
                reminderSnapshot(reminder);

        if (Objects.equals(oldValue, newValue)) {

            throw badRequest(
                    "No reminder changes were provided"
            );
        }

        ServiceReminder saved =
                reminderRepository.save(reminder);

        auditLogService.logEvent(
                actorUserId,
                "UPDATE",
                "SERVICE_REMINDER",
                saved.getId(),
                oldValue,
                newValue,
                "Service reminder updated",
                ipAddress
        );

        return mapToResponse(saved);
    }

    // =====================================================
    // PROTECT REMINDER HISTORY
    // =====================================================

    public void deleteReminder(Long id) {

        findReminderById(id);

        throw conflict(
                "Reminder records cannot be deleted. "
                + "Use the cancel endpoint instead."
        );
    }

    // =====================================================
    // CUSTOMER OWNERSHIP VALIDATION
    // =====================================================

    private Long resolveCustomerId(Long vehicleId) {

        validateId(vehicleId, "Vehicle");

        Long customerId =
                vehicleCustomerResolver.resolveCustomerId(
                        vehicleId
                );

        if (customerId == null || customerId <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "No customer is associated with this vehicle"
            );
        }

        return customerId;
    }

    private void validateOwnership(
            Long vehicleId,
            Long customerId) {

        validateId(customerId, "Customer");

        Long actualCustomerId =
                resolveCustomerId(vehicleId);

        if (!Objects.equals(
                actualCustomerId,
                customerId)) {

            throw badRequest(
                    "Customer does not match vehicle ownership"
            );
        }
    }

    // =====================================================
    // VALIDATE REMINDER SCHEDULE
    // =====================================================

    private void validateSchedule(
            LocalDate nextServiceDate,
            LocalDate reminderDate) {

        if (nextServiceDate == null
                || reminderDate == null) {

            throw badRequest(
                    "Service date and reminder date are required"
            );
        }

        if (!reminderDate.equals(
                nextServiceDate.minusDays(
                        REMINDER_LEAD_DAYS
                ))) {

            throw badRequest(
                    "Reminder date must be exactly "
                    + "7 days before next service date"
            );
        }

        if (reminderDate.isBefore(today())) {

            throw badRequest(
                    "The reminder date has already passed"
            );
        }
    }

    // =====================================================
    // VALIDATE REMINDER STATE
    // =====================================================

    private void ensureEditable(ServiceReminder reminder) {

        if (reminder.getNotificationId() != null) {

            throw conflict(
                    "A notification has already been queued "
                    + "for this reminder"
            );
        }

        if (reminder.getStatus()
                != ServiceReminderStatus.PENDING) {

            throw conflict(
                    "Only pending reminders can be modified"
            );
        }
    }

    private void validateMessage(String message) {

        if (message == null || message.isBlank()) {

            throw badRequest(
                    "Reminder message cannot be blank"
            );
        }

        if (message.length() > 1600) {

            throw badRequest(
                    "Reminder SMS message exceeds 1600 characters"
            );
        }
    }

    private void validateId(Long id, String fieldName) {

        if (id == null || id <= 0) {

            throw badRequest(
                    fieldName + " ID must be positive"
            );
        }
    }

    // =====================================================
    // BUILD REMINDER MESSAGE
    // =====================================================

    private String buildReminderMessage(
            ServiceHistory history) {

        return String.format(
                "Dear Customer, your vehicle is scheduled "
                + "for periodic service on %s. Previous service "
                + "at %d km was completed on %s. "
                + "Please book an appointment with "
                + "Richcomes Automobile.",
                history.getNextServiceDate(),
                history.getOdometer(),
                history.getServiceDate()
        );
    }

    // =====================================================
    // AUDIT SNAPSHOT
    // =====================================================

    private String reminderSnapshot(
            ServiceReminder reminder) {

        return "vehicleId=" + reminder.getVehicleId()
                + ", customerId=" + reminder.getCustomerId()
                + ", serviceHistoryId="
                + reminder.getServiceHistoryId()
                + ", notificationId="
                + reminder.getNotificationId()
                + ", nextServiceDate="
                + reminder.getNextServiceDate()
                + ", reminderDate="
                + reminder.getReminderDate()
                + ", status=" + reminder.getStatus()
                + ", message=" + reminder.getMessage()
                + ", aiSuggestedDate="
                + reminder.getAiSuggestedDate();
    }

    // =====================================================
    // MASK PHONE NUMBER
    // =====================================================

    private String maskPhone(String phone) {

        if (phone == null || phone.length() <= 4) {
            return "****";
        }

        return phone.substring(0, 3)
                + "****"
                + phone.substring(phone.length() - 1);
    }

    // =====================================================
    // FIND SERVICE HISTORY
    // =====================================================

    private ServiceHistory findHistoryById(Long id) {

        validateId(id, "Service history");

        return serviceHistoryRepository.findById(id)

                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service history ID "
                                        + id + " not found"
                        )
                );
    }

    // =====================================================
    // PREVENT DUPLICATE HISTORY REMINDERS
    // =====================================================

    private void checkDuplicateHistoryReminder(
            Long historyId) {

        if (!reminderRepository
                .findByServiceHistoryId(historyId)
                .isEmpty()) {

            throw conflict(
                    "A reminder already exists "
                    + "for this service history"
            );
        }
    }

    // =====================================================
    // FIND REMINDER
    // =====================================================

    private ServiceReminder findReminderById(Long id) {

        validateId(id, "Reminder");

        return reminderRepository.findById(id)

                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service reminder ID "
                                        + id + " not found"
                        )
                );
    }

    // =====================================================
    // FIND AND LOCK REMINDER
    // =====================================================

    private ServiceReminder findLockedReminder(Long id) {

        validateId(id, "Reminder");

        return reminderRepository.findLockedById(id)

                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Service reminder ID "
                                        + id + " not found"
                        )
                );
    }

    // =====================================================
    // ERROR HELPERS
    // =====================================================

    private ResponseStatusException badRequest(
            String message) {

        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }

    private ResponseStatusException conflict(
            String message) {

        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                message
        );
    }

    // =====================================================
    // ENTITY TO RESPONSE DTO
    // =====================================================

    public ServiceReminderResponse mapToResponse(
            ServiceReminder reminder) {

        ServiceReminderResponse response =
                new ServiceReminderResponse();

        response.setId(reminder.getId());
        response.setVehicleId(reminder.getVehicleId());
        response.setCustomerId(reminder.getCustomerId());

        response.setServiceHistoryId(
                reminder.getServiceHistoryId()
        );

        response.setNotificationId(
                reminder.getNotificationId()
        );

        response.setNextServiceDate(
                reminder.getNextServiceDate()
        );

        response.setReminderDate(
                reminder.getReminderDate()
        );

        response.setStatus(reminder.getStatus());
        response.setMessage(reminder.getMessage());

        response.setAiSuggestedDate(
                reminder.getAiSuggestedDate()
        );

        response.setCreatedAt(reminder.getCreatedAt());
        response.setUpdatedAt(reminder.getUpdatedAt());

        return response;
    }
}
