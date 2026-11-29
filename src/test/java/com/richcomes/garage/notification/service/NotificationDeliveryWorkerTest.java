package com.richcomes.garage.notification.service;

import com.richcomes.garage.notification.entity.Notification;

import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationStatus;
import com.richcomes.garage.notification.enums.NotificationType;
import com.richcomes.garage.notification.enums.NotificationDeliveryStatus;

import com.richcomes.garage.notification.provider.NotificationProvider;
import com.richcomes.garage.notification.repository.NotificationRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.InOrder;
import org.mockito.ArgumentCaptor;

import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import org.springframework.test.util.ReflectionTestUtils;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import static com.richcomes.garage.notification.provider.NotificationProvider.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationDeliveryWorkerTest {

    private static final Long NOTIFICATION_ID = 1L;

    private static final String MESSAGE_SID =
            "SM0123456789abcdef0123456789abcdef";

    private static final String CLAIM =
            "Submission reserved; reconcile before resend";

    @Mock
    private NotificationRepository repository;

    @Mock
    private NotificationProvider provider;

    @Mock
    private NotificationConsentService consentService;

    @Mock
    private PlatformTransactionManager transactionManager;

    private NotificationDeliveryWorker worker;

    private Notification notification;

    // =====================================================
    // TEST SETUP
    // =====================================================

    @BeforeEach
    void setUp() {

        when(transactionManager.getTransaction(any()))
                .thenAnswer(invocation ->
                        new SimpleTransactionStatus()
                );

        worker = new NotificationDeliveryWorker(

                repository,

                List.of(provider),

                consentService,

                transactionManager,

                50
        );

        ReflectionTestUtils.setField(
                worker, "enabled", true
        );

        ReflectionTestUtils.setField(
                worker, "callbackEnabled", false
        );

        ReflectionTestUtils.setField(
                worker, "baseUrl", ""
        );

        notification = new Notification();

        ReflectionTestUtils.setField(
                notification,
                "id",
                NOTIFICATION_ID
        );

        notification.setCustomerId(10L);

        notification.setVehicleId(20L);

        notification.setChannel(
                NotificationChannel.SMS
        );

        notification.setType(
                NotificationType.SERVICE_REMINDER
        );

        notification.setRecipient(
                "+94771234567"
        );

        notification.setMessage(
                "Service reminder"
        );

        notification.setStatus(
                NotificationStatus.PENDING
        );

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.UNKNOWN
        );

        notification.setRetryCount(0);

        when(provider.isEnabled())
                .thenReturn(true);

        when(provider.getChannel())
                .thenReturn(NotificationChannel.SMS);

        when(provider.getMaxRetries())
                .thenReturn(3);

        when(provider.getBaseBackoffMs())
                .thenReturn(1000L);

        when(provider.supportsType(any()))
                .thenReturn(true);

        // Simulate the current SMS retry policy.

        when(provider.isRetryableFailure(any()))
                .thenAnswer(invocation -> {

                    ProviderSendResponse response =
                            invocation.getArgument(0);

                    return response != null

                            && !response.accepted()

                            && response.failureDetails() != null

                            && response.failureDetails().category()
                                == FailureCategory.PROVIDER_RATE_LIMITED

                            && response.failureDetails().retryable();
                });

        when(consentService.isAllowed(
                anyLong(),
                any(NotificationChannel.class),
                anyString()
        )).thenReturn(true);

        when(repository.findPendingForProcessing(
                anyList(),
                any(),
                any()
        )).thenReturn(
                List.of(notification)
        );

        when(repository.findByIdForUpdate(
                NOTIFICATION_ID
        )).thenReturn(
                Optional.of(notification)
        );
    }

    // =====================================================
    // WORKER CONFIGURATION TESTS
    // =====================================================

    @Test
    void disabledWorkerShouldNotProcessNotifications() {

        ReflectionTestUtils.setField(
                worker,
                "enabled",
                false
        );

        worker.processPendingNotifications();

        verifyNoInteractions(repository);

        verifyNoInteractions(provider);

        verifyNoInteractions(transactionManager);
    }

    @Test
    void noEnabledProviderShouldSkipProcessing() {

        when(provider.isEnabled())
                .thenReturn(false);

        worker.processPendingNotifications();

        verifyNoInteractions(repository);

        verify(provider, never()).send(any());
    }

    @Test
    void emptyQueueShouldReturnWithoutSending() {

        when(repository.findPendingForProcessing(
                anyList(), any(), any()
        )).thenReturn(List.of());

        worker.processPendingNotifications();

        verify(provider, never()).send(any());
    }

    @Test
    void unavailableChannelProviderShouldSkipNotification() {

        when(provider.getChannel())
                .thenReturn(NotificationChannel.EMAIL);

        worker.processPendingNotifications();

        verify(provider, never()).send(any());

        assertEquals(
                NotificationStatus.PENDING,
                notification.getStatus()
        );
    }

    // =====================================================
    // SUCCESSFUL SMS SUBMISSION
    // =====================================================

    @Test
    void acceptedNotificationShouldBeMarkedSent() {

        when(provider.send(any()))
                .thenReturn(successResponse());

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.SENT,
                notification.getStatus()
        );

        assertEquals(
                MESSAGE_SID,
                notification.getProviderMessageId()
        );

        assertNotNull(notification.getSentAt());

        assertNull(notification.getFailureReason());

        assertNull(notification.getNextRetryAt());

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                notification.getDeliveryStatus()
        );

        assertEquals(
                1L,
                worker.getProcessedCount()
        );

        verify(provider, times(1)).send(any());

        verify(repository, times(2))
                .findByIdForUpdate(NOTIFICATION_ID);
    }

    @Test
    void acceptedSmsShouldNotBeMarkedDelivered() {

        when(provider.send(any()))
                .thenReturn(successResponse());

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.SENT,
                notification.getStatus()
        );

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                notification.getDeliveryStatus()
        );

        assertNull(notification.getDeliveredAt());

        assertNull(notification.getLastCallbackAt());

        assertNull(notification.getProviderErrorCode());
    }

    @Test
    void acceptedSmsWithoutProviderSidShouldRequireReconciliation() {

        when(provider.send(any()))
                .thenReturn(
                        ProviderSendResponse.of(
                                true,
                                null,
                                null,
                                System.currentTimeMillis()
                        )
                );

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        assertEquals(
                "INVALID_PROVIDER_MESSAGE_ID",
                notification.getProviderErrorCode()
        );

        assertNull(notification.getNextRetryAt());

        assertEquals(1L, worker.getFailedCount());

        assertEquals(0L, worker.getProcessedCount());
    }

    @Test
    void acceptedSmsWithMalformedSidShouldRequireReconciliation() {

        when(provider.send(any()))
                .thenReturn(
                        ProviderSendResponse.of(
                                true,
                                "invalid-sid",
                                null,
                                System.currentTimeMillis()
                        )
                );

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        assertEquals(
                "INVALID_PROVIDER_MESSAGE_ID",
                notification.getProviderErrorCode()
        );

        assertNull(notification.getNextRetryAt());

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                notification.getDeliveryStatus()
        );
    }

    // =====================================================
    // TRANSACTION AND RESERVATION TESTS
    // =====================================================

    @Test
    void notificationShouldBeReservedBeforeSubmission() {

        when(provider.send(any()))
                .thenAnswer(invocation -> {

                    assertEquals(
                            NotificationStatus.FAILED,
                            notification.getStatus()
                    );

                    assertEquals(
                            CLAIM,
                            notification.getFailureReason()
                    );

                    assertNull(
                            notification.getNextRetryAt()
                    );

                    return successResponse();
                });

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.SENT,
                notification.getStatus()
        );
    }

    @Test
    void reservationTransactionShouldCommitBeforeProviderCall() {

        when(provider.send(any()))
                .thenReturn(successResponse());

        worker.processPendingNotifications();

        InOrder order = inOrder(
                transactionManager,
                provider
        );

        // Candidate lookup transaction.

        order.verify(transactionManager)
                .getTransaction(any());

        order.verify(transactionManager)
                .commit(any());

        // Reservation transaction.

        order.verify(transactionManager)
                .getTransaction(any());

        order.verify(transactionManager)
                .commit(any());

        // External provider submission.

        order.verify(provider)
                .send(any());

        // Provider result transaction.

        order.verify(transactionManager)
                .getTransaction(any());

        order.verify(transactionManager)
                .commit(any());
    }

    @Test
    void providerExceptionShouldPreserveReservation() {

        when(provider.send(any()))
                .thenThrow(
                        new IllegalStateException(
                                "Unexpected provider error"
                        )
                );

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        assertEquals(
                CLAIM,
                notification.getFailureReason()
        );

        assertNull(notification.getNextRetryAt());

        assertEquals(1L, worker.getFailedCount());
    }

    @Test
    void nullProviderResponseShouldRequireReconciliation() {

        when(provider.send(any()))
                .thenReturn(null);

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        assertEquals(
                "UNKNOWN_PROVIDER_RESPONSE",
                notification.getProviderErrorCode()
        );

        assertNull(notification.getNextRetryAt());
    }

    // =====================================================
    // CUSTOMER CONSENT TESTS
    // =====================================================

    @Test
    void notificationWithoutConsentShouldNotBeSent() {

        when(consentService.isAllowed(
                anyLong(),
                any(NotificationChannel.class),
                anyString()
        )).thenReturn(false);

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        verify(provider, never()).send(any());
    }

    @Test
    void workerShouldRecheckCustomerConsent() {

        when(provider.send(any()))
                .thenReturn(successResponse());

        worker.processPendingNotifications();

        verify(consentService).isAllowed(

                10L,

                NotificationChannel.SMS,

                "+94771234567"
        );

        verify(provider).send(any());
    }

    @Test
    void consentServiceFailureShouldPreventSubmission() {

        when(consentService.isAllowed(
                anyLong(),
                any(NotificationChannel.class),
                anyString()
        )).thenThrow(
                new IllegalStateException(
                        "Customer service unavailable"
                )
        );

        worker.processPendingNotifications();

        verify(provider, never()).send(any());

        assertEquals(
                NotificationStatus.PENDING,
                notification.getStatus()
        );
    }

    // =====================================================
    // RATE-LIMIT RETRY TESTS
    // =====================================================

    @Test
    void rateLimitShouldScheduleRetry() {

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        true
                ));

        Instant before = Instant.now();

        worker.processPendingNotifications();

        Instant after = Instant.now();

        assertEquals(
                NotificationStatus.PENDING,
                notification.getStatus()
        );

        assertEquals(
                1,
                notification.getRetryCount()
        );

        assertNotNull(
                notification.getNextRetryAt()
        );

        assertFalse(
                notification.getNextRetryAt()
                        .isBefore(before.plusMillis(1000))
        );

        assertFalse(
                notification.getNextRetryAt()
                        .isAfter(after.plusMillis(1000))
        );

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                notification.getDeliveryStatus()
        );

        assertEquals(
                "TEST_ERROR",
                notification.getProviderErrorCode()
        );

        assertEquals(
                "Rate limited; retry scheduled",
                notification.getFailureReason()
        );

        assertEquals(0L, worker.getProcessedCount());

        assertEquals(0L, worker.getFailedCount());
    }

    @Test
    void secondRetryShouldUseExponentialBackoff() {

        notification.setRetryCount(1);

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        true
                ));

        Instant before = Instant.now();

        worker.processPendingNotifications();

        Instant after = Instant.now();

        assertEquals(
                2,
                notification.getRetryCount()
        );

        assertFalse(
                notification.getNextRetryAt()
                        .isBefore(before.plusMillis(2000))
        );

        assertFalse(
                notification.getNextRetryAt()
                        .isAfter(after.plusMillis(2000))
        );
    }

    @Test
    void retryBackoffShouldNotExceedMaximumDelay() {

        notification.setRetryCount(8);

        when(provider.getMaxRetries())
                .thenReturn(10);

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        true
                ));

        Instant before = Instant.now();

        worker.processPendingNotifications();

        Instant after = Instant.now();

        assertEquals(
                9,
                notification.getRetryCount()
        );

        assertFalse(
                notification.getNextRetryAt()
                        .isBefore(before.plusSeconds(60))
        );

        assertFalse(
                notification.getNextRetryAt()
                        .isAfter(after.plusSeconds(60))
        );
    }

    @Test
    void providerRetryPolicyShouldBeRespected() {

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        true
                ));

        when(provider.isRetryableFailure(any()))
                .thenReturn(false);

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        assertNull(notification.getNextRetryAt());

        assertEquals(0, notification.getRetryCount());
    }

    @Test
    void nonRetryableRateLimitShouldRemainFailed() {

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        false
                ));

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        assertNull(notification.getNextRetryAt());
    }

    @Test
    void exhaustedRetriesShouldMarkFailure() {

        notification.setRetryCount(3);

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        true
                ));

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        assertNull(notification.getNextRetryAt());

        assertEquals(
                3,
                notification.getRetryCount()
        );
    }

    @Test
    void exceededRetryLimitShouldNotSubmit() {

        notification.setRetryCount(4);

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        verify(provider, never()).send(any());
    }

    @Test
    void negativeRetryCountShouldPreventSubmission() {

        notification.setRetryCount(-1);

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        verify(provider, never()).send(any());
    }

    @Test
    void futureRetryShouldNotBeProcessed() {

        notification.setNextRetryAt(
                Instant.now().plusSeconds(3600)
        );

        worker.processPendingNotifications();

        verify(provider, never()).send(any());

        assertEquals(
                NotificationStatus.PENDING,
                notification.getStatus()
        );
    }

    @Test
    void dueRetryShouldBeProcessed() {

        notification.setNextRetryAt(
                Instant.now().minusSeconds(10)
        );

        notification.setRetryCount(1);

        when(provider.send(any()))
                .thenReturn(successResponse());

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.SENT,
                notification.getStatus()
        );

        assertEquals(1, notification.getRetryCount());

        assertNull(notification.getNextRetryAt());

        verify(provider).send(any());
    }

    // =====================================================
    // NON-RETRYABLE FAILURE TESTS
    // =====================================================

    @Test
    void uncertainNetworkFailureShouldNotRetry() {

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.NETWORK_ERROR,
                        false
                ));

        worker.processPendingNotifications();

        assertFailedWithoutRetry();
    }

    @Test
    void networkFailureWithRetryableFlagMustNotRetry() {

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.NETWORK_ERROR,
                        true
                ));

        worker.processPendingNotifications();

        assertFailedWithoutRetry();
    }

    @Test
    void temporaryProviderFailureMustNotRetry() {

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.PROVIDER_TEMPORARY_ERROR,
                        true
                ));

        worker.processPendingNotifications();

        assertFailedWithoutRetry();
    }

    @Test
    void permanentFailureShouldBeMarkedFailed() {

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.INVALID_RECIPIENT,
                        false
                ));

        worker.processPendingNotifications();

        assertFailedWithoutRetry();

        assertNotNull(notification.getFailureReason());

        assertEquals(1L, worker.getFailedCount());
    }

    @Test
    void authenticationFailureShouldNotRetry() {

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.AUTHENTICATION_FAILED,
                        false
                ));

        worker.processPendingNotifications();

        assertFailedWithoutRetry();
    }

    // =====================================================
    // PROVIDER ERROR CODE TRACKING
    // =====================================================

    @Test
    void failedSubmissionShouldStoreProviderErrorCode() {

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.PROVIDER_REJECTED,
                        false
                ));

        worker.processPendingNotifications();

        assertEquals(
                "TEST_ERROR",
                notification.getProviderErrorCode()
        );
    }

    @Test
    void unsafeProviderErrorCodeShouldBeReplaced() {

        when(provider.send(any()))
                .thenReturn(
                        ProviderSendResponse.of(
                                false,
                                null,
                                FailureDetails.of(
                                        FailureCategory.UNKNOWN,
                                        "unsafe error code!",
                                        "Mock provider failure",
                                        false
                                ),
                                System.currentTimeMillis()
                        )
                );

        worker.processPendingNotifications();

        assertEquals(
                "PROVIDER_ERROR",
                notification.getProviderErrorCode()
        );
    }

    @Test
    void successfulSubmissionShouldClearPreviousErrorCode() {

        notification.setProviderErrorCode(
                "OLD_ERROR"
        );

        when(provider.send(any()))
                .thenReturn(successResponse());

        worker.processPendingNotifications();

        assertNull(
                notification.getProviderErrorCode()
        );

        assertNull(
                notification.getFailureReason()
        );
    }

    // =====================================================
    // DUPLICATE SUBMISSION PROTECTION
    // =====================================================

    @Test
    void alreadySentNotificationShouldNotBeResent() {

        notification.setStatus(
                NotificationStatus.SENT
        );

        worker.processPendingNotifications();

        verify(provider, never()).send(any());
    }

    @Test
    void existingProviderMessageIdShouldPreventResend() {

        notification.setProviderMessageId(
                MESSAGE_SID
        );

        worker.processPendingNotifications();

        verify(provider, never()).send(any());

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );
    }

    @Test
    void existingDeliveryStatusShouldPreventResend() {

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.DELIVERED
        );

        worker.processPendingNotifications();

        verify(provider, never()).send(any());

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        assertEquals(
                NotificationDeliveryStatus.DELIVERED,
                notification.getDeliveryStatus()
        );
    }

    @Test
    void reservedNotificationShouldNotBeResent() {

        notification.setStatus(
                NotificationStatus.FAILED
        );

        notification.setFailureReason(CLAIM);

        worker.processPendingNotifications();

        verify(provider, never()).send(any());
    }

    @Test
    void repeatedWorkerExecutionShouldNotResendAcceptedNotification() {

        when(provider.send(any()))
                .thenReturn(successResponse());

        worker.processPendingNotifications();

        worker.processPendingNotifications();

        verify(provider, times(1)).send(any());

        assertEquals(
                1L,
                worker.getProcessedCount()
        );
    }

    @Test
    void idempotencyKeyShouldBeStableAcrossRetries() {

        when(provider.send(any()))

                .thenReturn(
                        failureResponse(
                                FailureCategory.PROVIDER_RATE_LIMITED,
                                true
                        )
                )

                .thenReturn(
                        successResponse()
                );

        worker.processPendingNotifications();

        // Simulate the retry becoming due.

        notification.setNextRetryAt(
                Instant.now().minusSeconds(1)
        );

        worker.processPendingNotifications();

        ArgumentCaptor<ProviderSendRequest> captor =
                ArgumentCaptor.forClass(
                        ProviderSendRequest.class
                );

        verify(provider, times(2))
                .send(captor.capture());

        List<ProviderSendRequest> requests =
                captor.getAllValues();

        assertEquals(
                "richcomes-notification-1",
                requests.get(0)
                        .idempotencyKey()
                        .orElseThrow()
        );

        assertEquals(
                requests.get(0).idempotencyKey(),
                requests.get(1).idempotencyKey()
        );

        assertEquals(
                NotificationStatus.SENT,
                notification.getStatus()
        );
    }

    // =====================================================
    // NOTIFICATION ELIGIBILITY
    // =====================================================

    @Test
    void unsupportedNotificationTypeShouldNotBeSent() {

        when(provider.supportsType(any()))
                .thenReturn(false);

        worker.processPendingNotifications();

        verify(provider, never()).send(any());

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );
    }

    @Test
    void missingNotificationShouldBeSkipped() {

        when(repository.findByIdForUpdate(
                NOTIFICATION_ID
        )).thenReturn(Optional.empty());

        worker.processPendingNotifications();

        verify(provider, never()).send(any());

        assertEquals(
                1L,
                worker.getSkippedCount()
        );
    }

    // =====================================================
    // CALLBACK URL TESTS
    // =====================================================

    @Test
    void callbackShouldUseConfiguredHttpsUrl() {

        configureCallback(
                "https://example.com"
        );

        when(provider.send(any()))
                .thenAnswer(invocation -> {

                    ProviderSendRequest request =
                            invocation.getArgument(0);

                    assertEquals(

                            "https://example.com/api/v1/notifications/callback/1",

                            request.callbackUrl().orElseThrow()
                    );

                    return successResponse();
                });

        worker.processPendingNotifications();

        verify(provider).send(any());
    }

    @Test
    void callbackShouldRemoveTrailingSlash() {

        configureCallback(
                "https://example.com/"
        );

        when(provider.send(any()))
                .thenAnswer(invocation -> {

                    ProviderSendRequest request =
                            invocation.getArgument(0);

                    assertEquals(

                            "https://example.com/api/v1/notifications/callback/1",

                            request.callbackUrl().orElseThrow()
                    );

                    return successResponse();
                });

        worker.processPendingNotifications();

        verify(provider).send(any());
    }

    @Test
    void disabledCallbackShouldNotBeIncluded() {

        when(provider.send(any()))
                .thenAnswer(invocation -> {

                    ProviderSendRequest request =
                            invocation.getArgument(0);

                    assertTrue(
                            request.callbackUrl().isEmpty()
                    );

                    return successResponse();
                });

        worker.processPendingNotifications();

        verify(provider).send(any());
    }

    @Test
    void missingEnabledCallbackUrlShouldPreventSubmission() {

        configureCallback("");

        worker.processPendingNotifications();

        verify(provider, never()).send(any());

        assertEquals(
                NotificationStatus.PENDING,
                notification.getStatus()
        );
    }

    @Test
    void nonHttpsCallbackShouldPreventSubmission() {

        assertInvalidCallback(
                "http://example.com"
        );
    }

    @Test
    void callbackWithQueryShouldPreventSubmission() {

        assertInvalidCallback(
                "https://example.com?x=1"
        );
    }

    @Test
    void callbackWithFragmentShouldPreventSubmission() {

        assertInvalidCallback(
                "https://example.com#section"
        );
    }

    @Test
    void callbackWithUserInfoShouldPreventSubmission() {

        assertInvalidCallback(
                "https://user@example.com"
        );
    }

    // =====================================================
    // EMAIL NOTIFICATION TESTS
    // =====================================================

    @Test
    void emailNotificationShouldUseEmailProvider() {

        configureEmailNotification();

        when(provider.send(any()))
                .thenReturn(emailSuccessResponse());

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.SENT,
                notification.getStatus()
        );

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                notification.getDeliveryStatus()
        );

        assertNull(
                notification.getProviderMessageId()
        );

        assertNull(notification.getDeliveredAt());

        verify(provider).send(any());
    }

    @Test
    void emailShouldNotIncludeSmsCallback() {

        configureEmailNotification();

        configureCallback(
                "https://example.com"
        );

        when(provider.send(any()))
                .thenAnswer(invocation -> {

                    ProviderSendRequest request =
                            invocation.getArgument(0);

                    assertTrue(
                            request.callbackUrl().isEmpty()
                    );

                    return emailSuccessResponse();
                });

        worker.processPendingNotifications();

        assertEquals(
                NotificationStatus.SENT,
                notification.getStatus()
        );

        verify(provider).send(any());
    }

    @Test
    void failedEmailShouldNotAutomaticallyRetry() {

        configureEmailNotification();

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.UNKNOWN,
                        false
                ));

        worker.processPendingNotifications();

        assertFailedWithoutRetry();

        assertEquals(0, notification.getRetryCount());
    }

    // =====================================================
    // METRICS TESTS
    // =====================================================

    @Test
    void initialMetricsShouldBeZero() {

        assertEquals(
                0L,
                worker.getProcessedCount()
        );

        assertEquals(
                0L,
                worker.getFailedCount()
        );

        assertEquals(
                0L,
                worker.getSkippedCount()
        );
    }

    @Test
    void successfulSubmissionShouldIncrementProcessedCount() {

        when(provider.send(any()))
                .thenReturn(successResponse());

        worker.processPendingNotifications();

        assertEquals(
                1L,
                worker.getProcessedCount()
        );

        assertEquals(
                0L,
                worker.getFailedCount()
        );
    }

    @Test
    void failedSubmissionShouldIncrementFailedCount() {

        when(provider.send(any()))
                .thenReturn(failureResponse(
                        FailureCategory.UNKNOWN,
                        false
                ));

        worker.processPendingNotifications();

        assertEquals(
                1L,
                worker.getFailedCount()
        );

        assertEquals(
                0L,
                worker.getProcessedCount()
        );
    }

    @Test
    void skippedNotificationShouldIncrementSkippedCount() {

        notification.setStatus(
                NotificationStatus.SENT
        );

        worker.processPendingNotifications();

        assertEquals(
                1L,
                worker.getSkippedCount()
        );

        assertEquals(
                0L,
                worker.getProcessedCount()
        );
    }

    // =====================================================
    // TEST HELPERS
    // =====================================================

    private ProviderSendResponse successResponse() {

        return ProviderSendResponse.of(

                true,

                MESSAGE_SID,

                null,

                System.currentTimeMillis()
        );
    }

    private ProviderSendResponse emailSuccessResponse() {

        return ProviderSendResponse.of(

                true,

                null,

                null,

                System.currentTimeMillis()
        );
    }

    private ProviderSendResponse failureResponse(

            FailureCategory category,

            boolean retryable) {

        return ProviderSendResponse.of(

                false,

                null,

                FailureDetails.of(

                        category,

                        "TEST_ERROR",

                        "Test provider failure",

                        retryable
                ),

                System.currentTimeMillis()
        );
    }

    private void configureCallback(String baseUrl) {

        ReflectionTestUtils.setField(
                worker,
                "callbackEnabled",
                true
        );

        ReflectionTestUtils.setField(
                worker,
                "baseUrl",
                baseUrl
        );
    }

    private void assertInvalidCallback(
            String baseUrl) {

        configureCallback(baseUrl);

        worker.processPendingNotifications();

        verify(provider, never()).send(any());

        assertEquals(
                NotificationStatus.PENDING,
                notification.getStatus()
        );
    }

    private void configureEmailNotification() {

        notification.setChannel(
                NotificationChannel.EMAIL
        );

        notification.setRecipient(
                "customer@example.com"
        );

        when(provider.getChannel())
                .thenReturn(NotificationChannel.EMAIL);

        when(provider.getMaxRetries())
                .thenReturn(0);

        when(provider.isRetryableFailure(any()))
                .thenReturn(false);
    }

    private void assertFailedWithoutRetry() {

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                notification.getDeliveryStatus()
        );

        assertNull(
                notification.getNextRetryAt()
        );

        assertNull(
                notification.getDeliveredAt()
        );
    }

    @Test
    void consentRevokedAfterRateLimitShouldBlockRetry() {
        when(provider.send(any())).thenReturn(failureResponse(
                FailureCategory.PROVIDER_RATE_LIMITED, true));
        worker.processPendingNotifications();
        assertEquals(NotificationStatus.PENDING, notification.getStatus());
        assertEquals(1, notification.getRetryCount());
        notification.setNextRetryAt(Instant.now().minusSeconds(1));
        when(consentService.isAllowed(10L, NotificationChannel.SMS,
                "+94771234567")).thenReturn(false);
        worker.processPendingNotifications();
        verify(consentService, times(2)).isAllowed(10L, NotificationChannel.SMS,
                "+94771234567");
        verify(provider, times(1)).send(any());
        assertEquals(NotificationStatus.FAILED, notification.getStatus());
        assertNull(notification.getNextRetryAt());
        assertEquals(1, notification.getRetryCount());
    }

    @Test
    void ineligibleEmailShouldNotBeSubmitted() {
        configureEmailNotification();
        when(consentService.isAllowed(10L, NotificationChannel.EMAIL,
                "customer@example.com")).thenReturn(false);
        worker.processPendingNotifications();
        verify(consentService).isAllowed(10L, NotificationChannel.EMAIL,
                "customer@example.com");
        verify(provider, never()).send(any());
        assertEquals(NotificationStatus.FAILED, notification.getStatus());
        assertNull(notification.getNextRetryAt());
    }

    @Test
    void eligibleRetryShouldRevalidateBeforeEachProviderCall() {
        when(provider.send(any())).thenReturn(failureResponse(
                FailureCategory.PROVIDER_RATE_LIMITED, true)).thenReturn(successResponse());
        worker.processPendingNotifications();
        notification.setNextRetryAt(Instant.now().minusSeconds(1));
        worker.processPendingNotifications();
        InOrder order = inOrder(consentService, provider);
        order.verify(consentService).isAllowed(10L, NotificationChannel.SMS,
                "+94771234567");
        order.verify(provider).send(any());
        order.verify(consentService).isAllowed(10L, NotificationChannel.SMS,
                "+94771234567");
        order.verify(provider).send(any());
        assertEquals(NotificationStatus.SENT, notification.getStatus());
    }
}
