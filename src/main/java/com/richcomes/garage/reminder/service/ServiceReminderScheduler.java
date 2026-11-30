package com.richcomes.garage.reminder.service;

import com.richcomes.garage.reminder.dto.ServiceReminderResponse;
import com.richcomes.garage.reminder.enums.ServiceReminderStatus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.List;

/**
 * Automatically processes due service reminders.
 *
 * Responsibilities:
 * - Identify due reminders
 * - Resolve verified customer phone numbers
 * - Respect customer notification consent
 * - Queue SMS notifications
 * - Prevent repeated notification queuing
 * - Continue processing when individual reminders fail
 *
 * Notification queuing does not confirm SMS delivery.
 */
@Component
@Profile("!test & !isolated-pg")
public class ServiceReminderScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    ServiceReminderScheduler.class
            );

    private final ServiceReminderService reminderService;

    private final CustomerPhoneResolver phoneResolver;

    // =====================================================
    // SCHEDULER CONFIGURATION
    // =====================================================

    @Value("${reminder.scheduler.enabled:false}")
    private boolean enabled;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ServiceReminderScheduler(
            ServiceReminderService reminderService,
            CustomerPhoneResolver phoneResolver) {

        this.reminderService = reminderService;
        this.phoneResolver = phoneResolver;
    }

    // =====================================================
    // DAILY REMINDER PROCESSING
    // =====================================================

    @Scheduled(
            cron = "${reminder.scheduler.cron:0 0 9 * * *}",
            zone = "Asia/Colombo"
    )
    public void checkDueReminders() {

        // Disabled by default for deployment safety.

        if (!enabled) {

            log.debug(
                    "Service reminder scheduler is disabled"
            );

            return;
        }

        log.info(
                "Starting scheduled reminder processing"
        );

        List<ServiceReminderResponse> dueReminders;

        try {

            dueReminders =
                    reminderService.getDueReminders();

        } catch (RuntimeException exception) {

            log.error(
                    "Unable to retrieve due service reminders",
                    exception
            );

            return;
        }

        if (dueReminders == null ||
                dueReminders.isEmpty()) {

            log.info(
                    "No due service reminders found"
            );

            return;
        }

        log.info(
                "Found {} due reminders",
                dueReminders.size()
        );

        int queued = 0;

        int skippedInvalid = 0;

        int skippedNoPhone = 0;

        int skippedConflict = 0;

        int failed = 0;

        // =================================================
        // PROCESS EACH REMINDER INDEPENDENTLY
        // =================================================

        for (ServiceReminderResponse reminder : dueReminders) {

            if (!isValidReminder(reminder)) {

                skippedInvalid++;

                continue;
            }

            Long reminderId =
                    reminder.getId();

            try {

                // Resolve a verified and consented
                // customer phone number.

                String phone =
                        phoneResolver.phoneForCustomer(
                                reminder.getCustomerId()
                        );

                if (phone == null || phone.isBlank()) {

                    skippedNoPhone++;

                    log.warn(
                            "Reminder {} skipped: "
                            + "no eligible customer phone",
                            reminderId
                    );

                    continue;
                }

                // Queue the notification.
                // The service locks the reminder and
                // checks its current database state.

                ServiceReminderResponse result =
                        reminderService.sendReminder(
                                reminderId,
                                phone.trim()
                        );

                // Only count successful queuing when
                // a valid notification ID is returned.

                if (!isSuccessfullyQueued(result)) {

                    failed++;

                    log.warn(
                            "Reminder {} was not queued "
                            + "successfully",
                            reminderId
                    );

                    continue;
                }

                queued++;

                log.info(
                        "Reminder {} queued successfully. "
                        + "Notification ID: {}",
                        reminderId,
                        result.getNotificationId()
                );

            } catch (ResponseStatusException exception) {

                if (exception.getStatusCode()
                        .equals(HttpStatus.CONFLICT)) {

                    // Another scheduler or request may
                    // have already processed this reminder.

                    skippedConflict++;

                    log.debug(
                            "Reminder {} skipped due "
                            + "to a state conflict",
                            reminderId
                    );

                } else if (exception.getStatusCode()
                        .equals(HttpStatus.FORBIDDEN)) {

                    // Customer consent or eligibility
                    // may have changed since retrieval.

                    skippedNoPhone++;

                    log.warn(
                            "Reminder {} skipped due "
                            + "to customer eligibility",
                            reminderId
                    );

                } else {

                    failed++;

                    log.error(
                            "Reminder {} processing failed "
                            + "with status {}",
                            reminderId,
                            exception.getStatusCode()
                    );
                }

            } catch (RuntimeException exception) {

                failed++;

                // Do not log phone numbers, notification
                // messages or provider credentials.

                log.error(
                        "Unexpected failure processing "
                        + "reminder {}. Exception type: {}",
                        reminderId,
                        exception.getClass().getSimpleName()
                );
            }
        }

        // =================================================
        // PROCESSING SUMMARY
        // =================================================

        log.info(
                "Reminder processing complete: "
                + "total={}, queued={}, skippedInvalid={}, "
                + "skippedNoPhone={}, skippedConflict={}, "
                + "failed={}",

                dueReminders.size(),

                queued,

                skippedInvalid,

                skippedNoPhone,

                skippedConflict,

                failed
        );
    }

    // =====================================================
    // VALIDATE REMINDER BEFORE PROCESSING
    // =====================================================

    private boolean isValidReminder(
            ServiceReminderResponse reminder) {

        if (reminder == null) {
            return false;
        }

        if (reminder.getId() == null ||
                reminder.getId() <= 0) {

            return false;
        }

        if (reminder.getCustomerId() == null ||
                reminder.getCustomerId() <= 0) {

            return false;
        }

        if (reminder.getStatus()
                != ServiceReminderStatus.PENDING) {

            return false;
        }

        return reminder.getNotificationId() == null;
    }

    // =====================================================
    // VERIFY NOTIFICATION QUEUING
    // =====================================================

    private boolean isSuccessfullyQueued(
            ServiceReminderResponse response) {

        return response != null

                && response.getNotificationId() != null

                && response.getNotificationId() > 0;
    }
}
