package com.richcomes.garage.notification.service;

import com.richcomes.garage.notification.entity.Notification;
import com.richcomes.garage.notification.enums.*;
import com.richcomes.garage.notification.provider.NotificationProvider;
import com.richcomes.garage.notification.provider.NotificationProvider.*;
import com.richcomes.garage.notification.repository.NotificationRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

@Component
public class NotificationDeliveryWorker {

    private static final Logger log =
            LoggerFactory.getLogger(
                    NotificationDeliveryWorker.class
            );

    private static final String CLAIM =
            "Submission reserved; reconcile before resend";

    private static final Pattern MESSAGE_SID_PATTERN =
            Pattern.compile("^(?:SM|MM)[a-fA-F0-9]{32}$");

    private static final long MAX_BACKOFF_MS =
            60000L;

    private final NotificationRepository repository;

    private final List<NotificationProvider> providers;

    private final NotificationConsentService consent;

    private final TransactionTemplate tx;

    private final int batchSize;

    private final AtomicInteger processed =
            new AtomicInteger();

    private final AtomicInteger failed =
            new AtomicInteger();

    private final AtomicInteger skipped =
            new AtomicInteger();

    @Value("${notification.worker.enabled:false}")
    private boolean enabled;

    @Value("${notification.callback.enabled:false}")
    private boolean callbackEnabled;

    @Value("${notification.callback.base-url:}")
    private String baseUrl;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public NotificationDeliveryWorker(

            NotificationRepository repository,

            List<NotificationProvider> providers,

            NotificationConsentService consent,

            PlatformTransactionManager manager,

            @Value("${notification.worker.batch-size:50}")
            int batchSize) {

        this.repository = repository;
        this.providers = providers;
        this.consent = consent;

        this.batchSize =
                Math.max(1, Math.min(100, batchSize));

        this.tx = new TransactionTemplate(manager);

        this.tx.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );
    }

    // =====================================================
    // SCHEDULED WORKER
    // =====================================================

    @Scheduled(
            fixedDelayString =
                    "${notification.worker.interval-ms:30000}"
    )
    public void processPendingNotifications() {

        if (!enabled) {
            return;
        }

        var active = providers.stream()
                .filter(NotificationProvider::isEnabled)
                .toList();

        var channels = active.stream()
                .map(NotificationProvider::getChannel)
                .distinct()
                .toList();

        if (channels.isEmpty()) {
            return;
        }

        var ids = tx.execute(status ->

                repository.findPendingForProcessing(

                        channels,

                        Instant.now(),

                        PageRequest.of(0, batchSize)

                )
                .stream()
                .map(Notification::getId)
                .toList()
        );

        if (ids == null) {
            return;
        }

        for (Long id : ids) {

            try {

                deliver(id, active);

            } catch (RuntimeException e) {

                failed.incrementAndGet();

                log.warn(
                        "Notification {} processing interrupted; inspect persisted state",
                        id
                );
            }
        }
    }

    // =====================================================
    // DELIVERY CLAIM
    // =====================================================

    private record Claim(

            NotificationProvider provider,

            ProviderSendRequest request

    ) {}

    private enum Outcome {

        ACCEPTED,

        RETRY_SCHEDULED,

        FAILED,

        SKIPPED
    }

    // =====================================================
    // PROCESS INDIVIDUAL NOTIFICATION
    // =====================================================

    private void deliver(

            Long id,

            List<NotificationProvider> active) {

        // Transaction 1:
        // Lock, validate and reserve notification.

        Claim claim = tx.execute(status -> {

            Notification n =
                    repository.findByIdForUpdate(id)
                            .orElse(null);

            if (n == null

                    || n.getStatus()
                        != NotificationStatus.PENDING

                    || (
                        n.getNextRetryAt() != null

                        && n.getNextRetryAt()
                                .isAfter(Instant.now())
                    )) {

                return null;
            }

            NotificationProvider provider =
                    active.stream()

                            .filter(p ->
                                    p.getChannel()
                                            == n.getChannel())

                            .findFirst()

                            .orElse(null);

            if (provider == null) {

                return null;
            }

            // Duplicate protection, retry limits
            // and customer consent validation.

            if (n.getProviderMessageId() != null

                    || n.getRetryCount() < 0

                    || n.getRetryCount()
                        > provider.getMaxRetries()

                    || (
                        n.getDeliveryStatus() != null

                        && n.getDeliveryStatus()
                            != NotificationDeliveryStatus.UNKNOWN
                    )

                    || !provider.supportsType(n.getType())

                    || !consent.isAllowed(

                            n.getCustomerId(),

                            n.getChannel(),

                            n.getRecipient()
                    )) {

                n.setStatus(
                        NotificationStatus.FAILED
                );

                n.setFailureReason(
                        "Not eligible for submission; review"
                );

                n.setNextRetryAt(null);

                return null;
            }

            Optional<String> callbackUrl =
                    Optional.empty();

            if (n.getChannel()
                    == NotificationChannel.SMS) {

                callbackUrl = callback(id);

                // Do not silently submit without a callback
                // when callback tracking is explicitly enabled.

                if (callbackEnabled
                        && callbackUrl.isEmpty()) {

                    log.warn(
                            "Invalid callback configuration; notification {} not submitted",
                            id
                    );

                    return null;
                }
            }

            ProviderSendRequest request =
                    new ProviderSendRequest(

                            n.getRecipient(),

                            n.getMessage(),

                            n.getType(),

                            Optional.of(
                                    "richcomes-notification-" + id
                            ),

                            callbackUrl
                    );

            /*
             * Reserve before making the external API call.
             *
             * FAILED temporarily acts as a quarantine state
             * using the existing submission status model.
             *
             * Do not manually resend reserved records.
             */

            n.setStatus(
                    NotificationStatus.FAILED
            );

            n.setFailureReason(CLAIM);

            n.setNextRetryAt(null);

            // No provider delivery information yet.

            n.setDeliveryStatus(
                    NotificationDeliveryStatus.UNKNOWN
            );

            n.setDeliveredAt(null);

            n.setProviderErrorCode(null);

            n.setLastCallbackAt(null);

            return new Claim(provider, request);
        });

        if (claim == null) {

            skipped.incrementAndGet();

            return;
        }

        // External provider call outside the database
        // transaction.
        //
        // If this throws unexpectedly, the reservation
        // remains quarantined for reconciliation.

        ProviderSendResponse response =
                claim.provider().send(claim.request());

        // Transaction 2:
        // Persist the provider submission result.

        Outcome outcome = tx.execute(status -> {

            Notification n =
                    repository.findByIdForUpdate(id)
                            .orElseThrow();

            if (n.getStatus()
                    != NotificationStatus.FAILED

                    || !CLAIM.equals(
                            n.getFailureReason()
                    )) {

                return Outcome.SKIPPED;
            }

            // =================================================
            // SUCCESSFUL PROVIDER ACCEPTANCE
            // =================================================

            if (response != null && response.accepted()) {

                // An accepted SMS must contain
                // a valid provider message SID.

                if (n.getChannel()
                        == NotificationChannel.SMS

                        && (
                            response.providerMessageId() == null

                            || !MESSAGE_SID_PATTERN.matcher(
                                    response.providerMessageId()
                            ).matches()
                        )) {

                    n.setFailureReason(
                            "Provider accepted submission but message identity is invalid; reconcile"
                    );

                    n.setProviderErrorCode(
                            "INVALID_PROVIDER_MESSAGE_ID"
                    );

                    return Outcome.FAILED;
                }

                n.setStatus(
                        NotificationStatus.SENT
                );

                n.setSentAt(
                        LocalDateTime.now()
                );

                n.setProviderMessageId(
                        response.providerMessageId()
                );

                n.setFailureReason(null);

                n.setNextRetryAt(null);

                /*
                 * Provider acceptance does not confirm
                 * actual delivery.
                 *
                 * Both SMS and email remain UNKNOWN
                 * until verified delivery information
                 * becomes available.
                 */

                n.setDeliveryStatus(
                        NotificationDeliveryStatus.UNKNOWN
                );

                n.setDeliveredAt(null);

                n.setProviderErrorCode(null);

                n.setLastCallbackAt(null);

                return Outcome.ACCEPTED;
            }

            // =================================================
            // RETRY EXPLICIT RATE-LIMIT FAILURES
            // =================================================

            if (response != null

                    && response.failureDetails() != null

                    && response.failureDetails().category()
                        == FailureCategory.PROVIDER_RATE_LIMITED

                    && response.failureDetails().retryable()

                    && claim.provider()
                            .isRetryableFailure(response)

                    && n.getRetryCount()
                        < claim.provider().getMaxRetries()) {

                int count = n.getRetryCount() + 1;

                n.setRetryCount(count);

                long delay = calculateBackoff(

                        count,

                        claim.provider().getBaseBackoffMs()
                );

                n.setNextRetryAt(
                        Instant.now().plusMillis(delay)
                );

                n.setStatus(
                        NotificationStatus.PENDING
                );

                n.setFailureReason(
                        "Rate limited; retry scheduled"
                );

                n.setDeliveryStatus(
                        NotificationDeliveryStatus.UNKNOWN
                );

                n.setProviderErrorCode(
                        safeErrorCode(response)
                );

                return Outcome.RETRY_SCHEDULED;
            }

            // =================================================
            // FAILED OR UNCERTAIN SUBMISSION
            // =================================================

            n.setStatus(
                    NotificationStatus.FAILED
            );

            n.setFailureReason(
                    "Submission failed or uncertain; reconcile before resend"
            );

            n.setNextRetryAt(null);

            // No verified delivery outcome is available.

            n.setDeliveryStatus(
                    NotificationDeliveryStatus.UNKNOWN
            );

            n.setProviderErrorCode(
                    safeErrorCode(response)
            );

            return Outcome.FAILED;
        });

        // Update metrics after successful transaction commit.

        if (outcome == null) {

            return;
        }

        switch (outcome) {

            case ACCEPTED ->

                    processed.incrementAndGet();

            case FAILED ->

                    failed.incrementAndGet();

            case SKIPPED ->

                    skipped.incrementAndGet();

            case RETRY_SCHEDULED ->

                    log.debug(
                            "Notification {} scheduled for retry",
                            id
                    );
        }
    }

    // =====================================================
    // EXPONENTIAL BACKOFF
    // =====================================================

    private long calculateBackoff(

            int retryCount,

            long baseBackoffMs) {

        long base = Math.min(

                MAX_BACKOFF_MS,

                Math.max(
                        1000L,
                        baseBackoffMs
                )
        );

        long multiplier =
                1L << Math.min(
                        Math.max(0, retryCount - 1),
                        10
                );

        return Math.min(

                MAX_BACKOFF_MS,

                base * multiplier
        );
    }

    // =====================================================
    // SAFE PROVIDER ERROR CODE
    // =====================================================

    private String safeErrorCode(
            ProviderSendResponse response) {

        if (response == null) {

            return "UNKNOWN_PROVIDER_RESPONSE";
        }

        if (response.failureDetails() == null) {

            return null;
        }

        String code =
                response.failureDetails()
                        .providerErrorCode();

        if (code == null || code.isBlank()) {

            return null;
        }

        code = code.trim();

        // Store only short, structured error codes.

        if (!code.matches(
                "[A-Za-z0-9_.-]{1,100}"
        )) {

            return "PROVIDER_ERROR";
        }

        return code;
    }

    // =====================================================
    // CALLBACK URL CONFIGURATION
    // =====================================================

    private Optional<String> callback(Long id) {

        if (!callbackEnabled

                || baseUrl == null

                || baseUrl.isBlank()) {

            return Optional.empty();
        }

        try {

            String base = baseUrl.trim()
                    .replaceAll("/+$", "");

            URI uri = URI.create(base);

            if (!"https".equalsIgnoreCase(uri.getScheme())

                    || uri.getHost() == null

                    || uri.getUserInfo() != null

                    || uri.getQuery() != null

                    || uri.getFragment() != null) {

                return Optional.empty();
            }

            return Optional.of(

                    base

                    + "/api/v1/notifications/callback/"

                    + id
            );

        } catch (IllegalArgumentException e) {

            return Optional.empty();
        }
    }

    // =====================================================
    // METRICS
    // =====================================================

    public long getProcessedCount() {

        return processed.get();
    }

    public long getFailedCount() {

        return failed.get();
    }

    public long getSkippedCount() {

        return skipped.get();
    }
}
