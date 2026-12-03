package com.richcomes.garage.notification.provider;

import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationType;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.nio.charset.StandardCharsets;

import java.time.Duration;
import java.time.Instant;

import java.util.Base64;
import java.util.Objects;
import java.util.regex.Pattern;

@Component
@Profile("!test & !isolated-pg")
public class SmsNotificationProvider
        implements NotificationProvider {

    private static final Logger log =
            LoggerFactory.getLogger(
                    SmsNotificationProvider.class
            );

    // =====================================================
    // VALIDATION PATTERNS
    // =====================================================

    private static final Pattern MOBILE_PATTERN =
            Pattern.compile("^(?:\\+94|0)7[0-9]{8}$");

    private static final Pattern ACCOUNT_SID_PATTERN =
            Pattern.compile("^AC[a-fA-F0-9]{32}$");

    private static final Pattern MESSAGE_SID_PATTERN =
            Pattern.compile("^(?:SM|MM)[a-fA-F0-9]{32}$");

    // =====================================================
    // HTTP CLIENT AND JSON MAPPER
    // =====================================================

    private final HttpClient httpClient;

    private final ObjectMapper objectMapper;

    // Default production constructor.

    @Autowired
    public SmsNotificationProvider() {

        this(
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(10))
                        .build(),

                new ObjectMapper()
        );
    }

    // Package-private constructor for offline unit tests.

    SmsNotificationProvider(
            HttpClient httpClient,
            ObjectMapper objectMapper) {

        this.httpClient =
                Objects.requireNonNull(httpClient);

        this.objectMapper =
                Objects.requireNonNull(objectMapper);
    }

    // =====================================================
    // PROVIDER CONFIGURATION
    // =====================================================

    @Value("${notification.sms.enabled:false}")
    private boolean enabled;

    @Value("${notification.sms.provider:disabled}")
    private String providerType;

    // =====================================================
    // TWILIO CONFIGURATION
    // =====================================================

    @Value("${notification.sms.twilio.account-sid:}")
    private String twilioAccountSid;

    @Value("${notification.sms.twilio.auth-token:}")
    private String twilioAuthToken;

    @Value("${notification.sms.twilio.from-number:}")
    private String twilioFromNumber;

    // =====================================================
    // RETRY CONFIGURATION
    // =====================================================

    @Value("${notification.sms.max-retries:3}")
    private int maxRetries;

    @Value("${notification.sms.base-backoff-ms:1000}")
    private long baseBackoffMs;

    // =====================================================
    // NOTIFICATION CHANNEL
    // =====================================================

    @Override
    public NotificationChannel getChannel() {

        return NotificationChannel.SMS;
    }

    // =====================================================
    // ENABLED CHECK
    // =====================================================

    @Override
    public boolean isEnabled() {

        if (!enabled) {
            return false;
        }

        if (!validateConfiguration()) {

            log.warn(
                    "SMS provider configuration invalid"
            );

            return false;
        }

        return true;
    }

    // =====================================================
    // SEND NOTIFICATION
    // =====================================================

    @Override
    public ProviderSendResponse send(
            ProviderSendRequest request) {

        if (!isEnabled()) {

            return failure(
                    FailureCategory.PROVIDER_UNAVAILABLE,
                    "PROVIDER_DISABLED",
                    "SMS provider disabled or not configured",
                    false
            );
        }

        if (request == null) {

            return failure(
                    FailureCategory.INVALID_MESSAGE,
                    "INVALID_REQUEST",
                    "Notification request is required",
                    false
            );
        }

        String recipient =
                request.recipient().trim();

        // Validate mobile number.

        if (!MOBILE_PATTERN.matcher(recipient).matches()) {

            return failure(
                    FailureCategory.INVALID_RECIPIENT,
                    "INVALID_FORMAT",
                    "Invalid Sri Lankan mobile number",
                    false
            );
        }

        // Validate SMS message.

        if (request.message().length() > 1600) {

            return failure(
                    FailureCategory.INVALID_MESSAGE,
                    "MESSAGE_TOO_LONG",
                    "SMS exceeds maximum message length",
                    false
            );
        }

        // Check supported notification type.

        if (!supportsType(request.type())) {

            return failure(
                    FailureCategory.INVALID_MESSAGE,
                    "UNSUPPORTED_TYPE",
                    "Unsupported SMS notification type",
                    false
            );
        }

        try {

            // ProviderSendRequest now guarantees
            // that callbackUrl Optional is non-null.

            String callbackUrl =
                    request.callbackUrl().orElse(null);

            String providerMessageId =
                    sendViaTwilio(
                            normalizePhone(recipient),
                            request.message(),
                            callbackUrl
                    );

            log.info(
                    "SMS accepted by provider: messageId={}",
                    providerMessageId
            );

            return ProviderSendResponse.of(
                    true,
                    providerMessageId,
                    null,
                    Instant.now().toEpochMilli()
            );

        } catch (NotificationProviderException e) {

            log.warn(
                    "SMS submission failed: category={}, retryable={}",
                    e.getCategory(),
                    e.isRetryable()
            );

            return failure(
                    e.getCategory(),
                    "PROVIDER_ERROR",
                    e.getMessage(),
                    e.isRetryable()
            );

        } catch (Exception e) {

            log.error(
                    "Unexpected SMS submission error: {}",
                    e.getClass().getSimpleName()
            );

            return failure(
                    FailureCategory.UNKNOWN,
                    "UNEXPECTED_ERROR",
                    "Submission outcome uncertain; reconcile before retry",
                    false
            );
        }
    }

    // =====================================================
    // TWILIO SMS SUBMISSION
    // =====================================================

    private String sendViaTwilio(
            String recipient,
            String message,
            String callbackUrl) {

        String credentials =
                twilioAccountSid
                        + ":"
                        + twilioAuthToken;

        String authorization =
                Base64.getEncoder()
                        .encodeToString(
                                credentials.getBytes(
                                        StandardCharsets.UTF_8
                                )
                        );

        String url =
                "https://api.twilio.com/2010-04-01/Accounts/"
                        + twilioAccountSid
                        + "/Messages.json";

        String body =
                "To=" + encode(recipient)
                        + "&From=" + encode(twilioFromNumber)
                        + "&Body=" + encode(message);

        // Validate optional callback URL.

        if (hasText(callbackUrl)) {

            validateCallbackUrl(callbackUrl);

            body += "&StatusCallback="
                    + encode(callbackUrl);
        }

        /*
         * The delivery worker maintains a stable local
         * idempotency key.
         *
         * This does not guarantee provider-side
         * deduplication for Twilio message creation.
         */

        HttpRequest request =
                HttpRequest.newBuilder()

                        .uri(URI.create(url))

                        .timeout(Duration.ofSeconds(15))

                        .header(
                                "Authorization",
                                "Basic " + authorization
                        )

                        .header(
                                "Content-Type",
                                "application/x-www-form-urlencoded"
                        )

                        .header(
                                "Accept",
                                "application/json"
                        )

                        .POST(
                                HttpRequest.BodyPublishers
                                        .ofString(body)
                        )

                        .build();

        try {

            HttpResponse<String> response =
                    httpClient.send(
                            request,
                            HttpResponse.BodyHandlers.ofString()
                    );

            int status = response.statusCode();

            // Successful provider acceptance.

            if (status >= 200 && status < 300) {

                return extractMessageId(
                        response.body()
                );
            }

            // Rate limit: eligible for automatic retry.

            if (status == 429) {

                throw new NotificationProviderException(
                        "SMS provider rate limited",
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        true
                );
            }

            // Authentication failure.

            if (status == 401 || status == 403) {

                throw new NotificationProviderException(
                        "SMS provider authentication failed",
                        FailureCategory.AUTHENTICATION_FAILED,
                        false
                );
            }

            // Uncertain submission outcome.
            // Do not automatically resend.

            if (status >= 500 || status == 408) {

                throw new NotificationProviderException(
                        "SMS submission outcome uncertain; reconcile before retry",
                        FailureCategory.PROVIDER_TEMPORARY_ERROR,
                        false
                );
            }

            // Other provider rejection.

            throw new NotificationProviderException(
                    "SMS provider rejected request: HTTP "
                            + status,
                    FailureCategory.PROVIDER_REJECTED,
                    false
            );

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

            throw new NotificationProviderException(
                    "SMS submission interrupted; reconcile before retry",
                    FailureCategory.NETWORK_ERROR,
                    false
            );

        } catch (IOException e) {

            throw new NotificationProviderException(
                    "SMS submission outcome uncertain; reconcile before retry",
                    FailureCategory.NETWORK_ERROR,
                    false
            );
        }
    }

    // =====================================================
    // VALIDATE CALLBACK URL
    // =====================================================

    private void validateCallbackUrl(
            String callbackUrl) {

        try {

            URI uri = URI.create(callbackUrl);

            if (!"https".equalsIgnoreCase(uri.getScheme())

                    || uri.getHost() == null

                    || uri.getUserInfo() != null

                    || uri.getFragment() != null

                    || uri.getQuery() != null) {

                throw new NotificationProviderException(
                        "Invalid HTTPS callback URL",
                        FailureCategory.INVALID_MESSAGE,
                        false
                );
            }

        } catch (IllegalArgumentException e) {

            throw new NotificationProviderException(
                    "Invalid callback URL",
                    FailureCategory.INVALID_MESSAGE,
                    false
            );
        }
    }

    // =====================================================
    // EXTRACT PROVIDER MESSAGE ID
    // =====================================================

    private String extractMessageId(
            String responseBody) {

        try {

            JsonNode json =
                    objectMapper.readTree(responseBody);

            if (json == null) {

                throw new IllegalStateException(
                        "Empty provider response"
                );
            }

            JsonNode sidNode =
                    json.path("sid");

            if (!sidNode.isString()) {

                throw new IllegalStateException(
                        "Missing provider message SID"
                );
            }

            String sid = sidNode.asString();

            if (!hasText(sid)

                    || !MESSAGE_SID_PATTERN
                            .matcher(sid)
                            .matches()) {

                throw new IllegalStateException(
                        "Invalid provider message SID"
                );
            }

            return sid;

        } catch (Exception e) {

            throw new NotificationProviderException(
                    "Invalid provider response; reconcile before retry",
                    FailureCategory.UNKNOWN,
                    false
            );
        }
    }

    // =====================================================
    // CONFIGURATION VALIDATION
    // =====================================================

    private boolean validateConfiguration() {

        return "twilio".equalsIgnoreCase(providerType)

                && hasText(twilioAccountSid)

                && ACCOUNT_SID_PATTERN
                        .matcher(twilioAccountSid)
                        .matches()

                && hasText(twilioAuthToken)

                && hasText(twilioFromNumber);
    }

    // =====================================================
    // RETRY CONFIGURATION
    // =====================================================

    @Override
    public int getMaxRetries() {

        return Math.max(0, maxRetries);
    }

    @Override
    public long getBaseBackoffMs() {

        return Math.max(1000L, baseBackoffMs);
    }

    @Override
    public boolean isRetryableFailure(
            ProviderSendResponse response) {

        // Only explicit rate-limit failures
        // are eligible for automatic retry.

        return response != null

                && !response.accepted()

                && response.failureDetails() != null

                && response.failureDetails().category()
                        == FailureCategory.PROVIDER_RATE_LIMITED

                && response.failureDetails().retryable();
    }

    // =====================================================
    // SUPPORTED NOTIFICATION TYPES
    // =====================================================

    @Override
    public boolean supportsType(
            NotificationType type) {

        if (type == null) {
            return false;
        }

        return switch (type) {

            case SERVICE_REMINDER,
                 APPOINTMENT_CONFIRMATION,
                 JOB_STATUS_UPDATE,
                 INVOICE_READY,
                 PAYMENT_RECEIPT,
                 GENERAL_ALERT -> true;

            default -> false;
        };
    }

    // =====================================================
    // FAILURE RESPONSE
    // =====================================================

    private ProviderSendResponse failure(

            FailureCategory category,

            String errorCode,

            String message,

            boolean retryable) {

        return ProviderSendResponse.of(

                false,

                null,

                FailureDetails.of(
                        category,
                        errorCode,
                        message,
                        retryable
                ),

                Instant.now().toEpochMilli()
        );
    }

    // =====================================================
    // HELPER METHODS
    // =====================================================

    private boolean hasText(String value) {

        return value != null
                && !value.isBlank();
    }

    private String encode(String value) {

        return URLEncoder.encode(
                value,
                StandardCharsets.UTF_8
        );
    }

    private String normalizePhone(String phone) {

        String clean = phone.trim();

        if (clean.startsWith("07")) {

            return "+94"
                    + clean.substring(1);
        }

        return clean;
    }
}