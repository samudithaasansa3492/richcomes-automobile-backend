package com.richcomes.garage.notification.provider;

import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationType;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.regex.Pattern;

@Component
@Profile("!test & !isolated-pg")
@ConditionalOnProperty(
        name = "notification.email.enabled",
        havingValue = "true"
)
public class EmailNotificationProvider
        implements NotificationProvider {

    private static final Logger log =
            LoggerFactory.getLogger(
                    EmailNotificationProvider.class
            );

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile(
                    "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
            );

    private final JavaMailSender mailSender;

    @Value("${notification.email.enabled:false}")
    private boolean enabled;

    @Value("${notification.email.from:}")
    private String from;

    public EmailNotificationProvider(
            JavaMailSender mailSender) {

        this.mailSender = mailSender;
    }

    // =====================================================
    // CHANNEL
    // =====================================================

    @Override
    public NotificationChannel getChannel() {

        return NotificationChannel.EMAIL;
    }

    // =====================================================
    // CONFIGURATION VALIDATION
    // =====================================================

    @Override
    public boolean isEnabled() {

        return enabled
                && from != null
                && EMAIL_PATTERN.matcher(from).matches();
    }

    // =====================================================
    // SEND EMAIL
    // =====================================================

    @Override
    public ProviderSendResponse send(
            ProviderSendRequest request) {

        if (!isEnabled()) {

            return failure(
                    FailureCategory.PROVIDER_UNAVAILABLE,
                    "EMAIL_DISABLED",
                    "Email provider disabled or not configured"
            );
        }

        if (request == null) {

            return failure(
                    FailureCategory.INVALID_MESSAGE,
                    "INVALID_REQUEST",
                    "Email request is required"
            );
        }

        String recipient =
                request.recipient().trim();

        if (!EMAIL_PATTERN.matcher(recipient).matches()) {

            return failure(
                    FailureCategory.INVALID_RECIPIENT,
                    "INVALID_EMAIL",
                    "Invalid recipient email address"
            );
        }

        if (!supportsType(request.type())) {

            return failure(
                    FailureCategory.INVALID_MESSAGE,
                    "UNSUPPORTED_TYPE",
                    "Unsupported notification type"
            );
        }

        if (request.message().length() > 5000) {

            return failure(
                    FailureCategory.INVALID_MESSAGE,
                    "MESSAGE_TOO_LONG",
                    "Email message exceeds maximum length"
            );
        }

        try {

            SimpleMailMessage email =
                    new SimpleMailMessage();

            email.setFrom(from);

            email.setTo(recipient);

            email.setSubject(
                    buildSubject(request.type())
            );

            email.setText(request.message());

            mailSender.send(email);

            log.info(
                    "Email accepted for submission: type={}",
                    request.type()
            );

            return ProviderSendResponse.of(
                    true,
                    null,
                    null,
                    Instant.now().toEpochMilli()
            );

        } catch (MailException e) {

            log.warn(
                    "Email submission failed: {}",
                    e.getClass().getSimpleName()
            );

            return failure(
                    FailureCategory.UNKNOWN,
                    "EMAIL_SUBMISSION_ERROR",
                    "Email submission failed or uncertain; reconcile before resend"
            );

        } catch (RuntimeException e) {

            return failure(
                    FailureCategory.UNKNOWN,
                    "UNEXPECTED_EMAIL_ERROR",
                    "Unexpected email submission error"
            );
        }
    }

    // =====================================================
    // EMAIL SUBJECT
    // =====================================================

    private String buildSubject(
            NotificationType type) {

        return switch (type) {

            case APPOINTMENT_CONFIRMATION ->
                    "Richcomes - Appointment Confirmation";

            case SERVICE_REMINDER ->
                    "Richcomes - Service Reminder";

            case JOB_STATUS_UPDATE ->
                    "Richcomes - Job Status Update";

            case INVOICE_READY ->
                    "Richcomes - Your Invoice Is Ready";

            case PAYMENT_RECEIPT ->
                    "Richcomes - Payment Receipt";

            case GENERAL_ALERT ->
                    "Richcomes - Notification";
        };
    }

    // =====================================================
    // RETRY CONFIGURATION
    // =====================================================

    @Override
    public int getMaxRetries() {

        return 0;
    }

    @Override
    public long getBaseBackoffMs() {

        return 1000L;
    }

    @Override
    public boolean isRetryableFailure(
            ProviderSendResponse response) {

        return false;
    }

    // =====================================================
    // SUPPORTED TYPES
    // =====================================================

    @Override
    public boolean supportsType(
            NotificationType type) {

        return type != null;
    }

    // =====================================================
    // FAILURE RESPONSE
    // =====================================================

    private ProviderSendResponse failure(
            FailureCategory category,
            String code,
            String message) {

        return ProviderSendResponse.of(
                false,
                null,
                FailureDetails.of(
                        category,
                        code,
                        message,
                        false
                ),
                Instant.now().toEpochMilli()
        );
    }
}
