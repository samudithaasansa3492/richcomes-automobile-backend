package com.richcomes.garage.notification.provider;

import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationType;

import java.util.Optional;

/**
 * Provider-neutral interface for notification delivery.
 *
 * Supports SMS, email and future notification providers.
 *
 * Design principles:
 * - Provider-independent communication
 * - Idempotency support where available
 * - Safe retry classification
 * - External credential configuration
 * - Structured failure handling
 * - No automatic retries for uncertain submissions
 */
public interface NotificationProvider {

    // =====================================================
    // PROVIDER CONTRACT
    // =====================================================

    /**
     * Returns the notification channel handled by this provider.
     */
    NotificationChannel getChannel();

    /**
     * Checks whether the provider is enabled and configured.
     */
    boolean isEnabled();

    /**
     * Submits a notification through the provider.
     *
     * Acceptance does not necessarily confirm actual delivery.
     */
    ProviderSendResponse send(
            ProviderSendRequest request
    );

    /**
     * Returns the maximum number of automatic retries.
     */
    int getMaxRetries();

    /**
     * Returns the base retry backoff interval in milliseconds.
     */
    long getBaseBackoffMs();

    /**
     * Determines whether a failed submission can safely be retried.
     */
    boolean isRetryableFailure(
            ProviderSendResponse response
    );

    /**
     * Determines whether the notification type is supported.
     */
    boolean supportsType(
            NotificationType type
    );

    // =====================================================
    // PROVIDER SEND REQUEST
    // =====================================================

    record ProviderSendRequest(

            String recipient,

            String message,

            NotificationType type,

            Optional<String> idempotencyKey,

            Optional<String> callbackUrl

    ) {

        public ProviderSendRequest {

            // Validate recipient.

            if (recipient == null || recipient.isBlank()) {

                throw new IllegalArgumentException(
                        "Recipient is required"
                );
            }

            // Validate notification message.

            if (message == null || message.isBlank()) {

                throw new IllegalArgumentException(
                        "Message is required"
                );
            }

            // Validate notification type.

            if (type == null) {

                throw new IllegalArgumentException(
                        "Notification type is required"
                );
            }

            // Prevent null Optional values.

            idempotencyKey = idempotencyKey == null
                    ? Optional.empty()
                    : idempotencyKey;

            callbackUrl = callbackUrl == null
                    ? Optional.empty()
                    : callbackUrl;
        }
    }

    // =====================================================
    // PROVIDER SEND RESPONSE
    // =====================================================

    record ProviderSendResponse(

            boolean accepted,

            String providerMessageId,

            FailureDetails failureDetails,

            long timestamp

    ) {

        public ProviderSendResponse {

            if (!accepted && failureDetails == null) {

                throw new IllegalArgumentException(
                        "Failure details required when not accepted"
                );
            }
        }

        public static ProviderSendResponse of(

                boolean accepted,

                String providerMessageId,

                FailureDetails failureDetails,

                long timestamp

        ) {

            return new ProviderSendResponse(

                    accepted,

                    providerMessageId,

                    failureDetails,

                    timestamp
            );
        }
    }

    // =====================================================
    // FAILURE DETAILS
    // =====================================================

    record FailureDetails(

            FailureCategory category,

            String providerErrorCode,

            String providerErrorMessage,

            boolean retryable

    ) {

        public FailureDetails {

            if (category == null) {

                throw new IllegalArgumentException(
                        "Failure category is required"
                );
            }
        }

        public static FailureDetails of(

                FailureCategory category,

                String providerErrorCode,

                String providerErrorMessage,

                boolean retryable

        ) {

            return new FailureDetails(

                    category,

                    providerErrorCode,

                    providerErrorMessage,

                    retryable
            );
        }
    }

    // =====================================================
    // FAILURE CLASSIFICATION
    // =====================================================

    /**
     * Categories describe the cause of a failure.
     *
     * A category alone does not determine whether retrying
     * is safe. The provider retry policy and retryable flag
     * must also be evaluated.
     */
    enum FailureCategory {

        // Availability and submission failures.

        PROVIDER_UNAVAILABLE,

        PROVIDER_RATE_LIMITED,

        PROVIDER_TEMPORARY_ERROR,

        NETWORK_ERROR,

        // Validation and permanent failures.

        INVALID_RECIPIENT,

        INVALID_MESSAGE,

        AUTHENTICATION_FAILED,

        ACCOUNT_ERROR,

        PROVIDER_REJECTED,

        // Unclassified or uncertain failure.

        UNKNOWN
    }

    // =====================================================
    // PROVIDER EXCEPTION
    // =====================================================

    class NotificationProviderException
            extends RuntimeException {

        private final FailureCategory category;

        private final boolean retryable;

        // Constructor without underlying cause.

        public NotificationProviderException(

                String message,

                FailureCategory category,

                boolean retryable

        ) {

            super(message);

            this.category = category;

            this.retryable = retryable;
        }

        // Constructor with underlying cause.

        public NotificationProviderException(

                String message,

                Throwable cause,

                FailureCategory category,

                boolean retryable

        ) {

            super(message, cause);

            this.category = category;

            this.retryable = retryable;
        }

        public FailureCategory getCategory() {

            return category;
        }

        public boolean isRetryable() {

            return retryable;
        }
    }
}
