package com.richcomes.garage.notification.provider;

import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationType;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.test.util.ReflectionTestUtils;

import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static com.richcomes.garage.notification.provider.NotificationProvider.*;

@ExtendWith(MockitoExtension.class)
class SmsNotificationProviderTest {

    private static final String MESSAGE_SID =
            "SM0123456789abcdef0123456789abcdef";

    private static final String ACCOUNT_SID =
            "AC" + "0".repeat(32);

    @Mock
    private HttpClient httpClient;

    @Mock
    private HttpResponse<String> httpResponse;

    private SmsNotificationProvider provider;

    // =====================================================
    // TEST SETUP
    // =====================================================

    @BeforeEach
    void setUp() {

        // Never create a real HTTP client in these tests.

        provider = new SmsNotificationProvider(
                httpClient,
                new ObjectMapper()
        );

        ReflectionTestUtils.setField(
                provider, "enabled", false
        );

        ReflectionTestUtils.setField(
                provider, "providerType", "disabled"
        );

        ReflectionTestUtils.setField(
                provider, "maxRetries", 3
        );

        ReflectionTestUtils.setField(
                provider, "baseBackoffMs", 1000L
        );
    }

    // =====================================================
    // FAKE TWILIO CONFIGURATION
    // =====================================================

    private void configureFakeTwilio() {

        ReflectionTestUtils.setField(
                provider, "enabled", true
        );

        ReflectionTestUtils.setField(
                provider, "providerType", "twilio"
        );

        ReflectionTestUtils.setField(
                provider,
                "twilioAccountSid",
                ACCOUNT_SID
        );

        ReflectionTestUtils.setField(
                provider,
                "twilioAuthToken",
                "fake-test-token"
        );

        ReflectionTestUtils.setField(
                provider,
                "twilioFromNumber",
                "+15005550006"
        );
    }

    // =====================================================
    // CHANNEL TEST
    // =====================================================

    @Test
    void shouldReturnSmsChannel() {

        assertEquals(
                NotificationChannel.SMS,
                provider.getChannel()
        );
    }

    // =====================================================
    // CONFIGURATION TESTS
    // =====================================================

    @Test
    void shouldBeDisabledByDefault() {

        assertFalse(provider.isEnabled());
    }

    @Test
    void shouldRejectDisabledProviderType() {

        ReflectionTestUtils.setField(
                provider, "enabled", true
        );

        assertFalse(provider.isEnabled());
    }

    @Test
    void shouldRejectGenericHttpProvider() {

        ReflectionTestUtils.setField(
                provider, "enabled", true
        );

        ReflectionTestUtils.setField(
                provider, "providerType", "http"
        );

        assertFalse(provider.isEnabled());
    }

    @Test
    void shouldRecognizeValidTwilioConfiguration() {

        configureFakeTwilio();

        assertTrue(provider.isEnabled());
    }

    @Test
    void shouldRejectMissingAccountSid() {

        configureFakeTwilio();

        ReflectionTestUtils.setField(
                provider, "twilioAccountSid", ""
        );

        assertFalse(provider.isEnabled());
    }

    @Test
    void shouldRejectInvalidAccountSid() {

        configureFakeTwilio();

        ReflectionTestUtils.setField(
                provider,
                "twilioAccountSid",
                "invalid"
        );

        assertFalse(provider.isEnabled());
    }

    @Test
    void shouldRejectMissingAuthToken() {

        configureFakeTwilio();

        ReflectionTestUtils.setField(
                provider, "twilioAuthToken", ""
        );

        assertFalse(provider.isEnabled());
    }

    @Test
    void shouldRejectMissingSender() {

        configureFakeTwilio();

        ReflectionTestUtils.setField(
                provider, "twilioFromNumber", ""
        );

        assertFalse(provider.isEnabled());
    }

    // =====================================================
    // REQUEST VALIDATION TESTS
    // =====================================================

    @Test
    void disabledProviderShouldRejectRequest() {

        ProviderSendResponse response =
                provider.send(request(
                        "+94771234567",
                        "Test notification"
                ));

        assertFalse(response.accepted());

        assertEquals(
                FailureCategory.PROVIDER_UNAVAILABLE,
                response.failureDetails().category()
        );

        assertFalse(
                response.failureDetails().retryable()
        );

        verifyNoInteractions(httpClient);
    }

    @Test
    void shouldRejectNullRequest() {

        configureFakeTwilio();

        ProviderSendResponse response =
                provider.send(null);

        assertFailure(
                response,
                FailureCategory.INVALID_MESSAGE,
                false
        );

        verifyNoInteractions(httpClient);
    }

    @Test
    void shouldRejectInvalidPhoneNumber() {

        configureFakeTwilio();

        ProviderSendResponse response =
                provider.send(request(
                        "invalid-number",
                        "Test reminder"
                ));

        assertFailure(
                response,
                FailureCategory.INVALID_RECIPIENT,
                false
        );

        verifyNoInteractions(httpClient);
    }

    @Test
    void shouldRejectMessageTooLong() {

        configureFakeTwilio();

        ProviderSendResponse response =
                provider.send(request(
                        "+94771234567",
                        "A".repeat(1601)
                ));

        assertFailure(
                response,
                FailureCategory.INVALID_MESSAGE,
                false
        );

        verifyNoInteractions(httpClient);
    }

    // =====================================================
    // CALLBACK URL VALIDATION
    // =====================================================

    @Test
    void shouldRejectNonHttpsCallback() {

        assertInvalidCallback(
                "http://example.com/callback"
        );
    }

    @Test
    void shouldRejectCallbackWithQueryString() {

        assertInvalidCallback(
                "https://example.com/callback?x=1"
        );
    }

    @Test
    void shouldRejectCallbackWithFragment() {

        assertInvalidCallback(
                "https://example.com/callback#section"
        );
    }

    @Test
    void shouldRejectCallbackWithUserInfo() {

        assertInvalidCallback(
                "https://user@example.com/callback"
        );
    }

    @Test
    void shouldRejectMalformedCallbackUrl() {

        assertInvalidCallback(
                "not-a-valid-url"
        );
    }

    // =====================================================
    // SUCCESSFUL SMS SUBMISSION
    // =====================================================

    @Test
    void shouldSubmitSmsSuccessfully()
            throws Exception {

        configureFakeTwilio();

        mockSuccessResponse();

        ProviderSendResponse response =
                provider.send(request(
                        "+94771234567",
                        "Service reminder"
                ));

        assertTrue(response.accepted());

        assertEquals(
                MESSAGE_SID,
                response.providerMessageId()
        );

        assertNull(response.failureDetails());

        verify(httpClient, times(1)).send(
                any(HttpRequest.class),
                anyBodyHandler()
        );
    }

    @Test
    void shouldAcceptLocalSriLankanNumber()
            throws Exception {

        configureFakeTwilio();

        mockSuccessResponse();

        ProviderSendResponse response =
                provider.send(request(
                        "0771234567",
                        "Service reminder"
                ));

        assertTrue(response.accepted());

        assertEquals(
                MESSAGE_SID,
                response.providerMessageId()
        );

        verify(httpClient, times(1)).send(
                any(HttpRequest.class),
                anyBodyHandler()
        );
    }

    @Test
    void shouldAcceptMaximumMessageLength()
            throws Exception {

        configureFakeTwilio();

        mockSuccessResponse();

        ProviderSendResponse response =
                provider.send(request(
                        "+94771234567",
                        "A".repeat(1600)
                ));

        assertTrue(response.accepted());

        verify(httpClient, times(1)).send(
                any(HttpRequest.class),
                anyBodyHandler()
        );
    }

    @Test
    void shouldSubmitWithValidHttpsCallback()
            throws Exception {

        configureFakeTwilio();

        mockSuccessResponse();

        ProviderSendRequest request =
                new ProviderSendRequest(
                        "+94771234567",
                        "Service reminder",
                        NotificationType.SERVICE_REMINDER,
                        Optional.of("notification-1"),
                        Optional.of(
                            "https://example.com/api/v1/notifications/callback/1"
                        )
                );

        ProviderSendResponse response =
                provider.send(request);

        assertTrue(response.accepted());

        verify(httpClient, times(1)).send(
                any(HttpRequest.class),
                anyBodyHandler()
        );
    }

    @Test
    void shouldUseCorrectTwilioEndpoint()
            throws Exception {

        configureFakeTwilio();

        mockSuccessResponse();

        provider.send(request(
                "+94771234567",
                "Service reminder"
        ));

        ArgumentCaptor<HttpRequest> captor =
                ArgumentCaptor.forClass(
                        HttpRequest.class
                );

        verify(httpClient).send(
                captor.capture(),
                anyBodyHandler()
        );

        HttpRequest sentRequest =
                captor.getValue();

        assertEquals(
                "POST",
                sentRequest.method()
        );

        assertEquals(
                "https://api.twilio.com/2010-04-01/Accounts/"
                        + ACCOUNT_SID
                        + "/Messages.json",
                sentRequest.uri().toString()
        );

        assertEquals(
                "application/x-www-form-urlencoded",
                sentRequest.headers()
                        .firstValue("Content-Type")
                        .orElseThrow()
        );

        assertTrue(
                sentRequest.headers()
                        .firstValue("Authorization")
                        .orElseThrow()
                        .startsWith("Basic ")
        );

        assertEquals(
                15L,
                sentRequest.timeout()
                        .orElseThrow()
                        .toSeconds()
        );
    }

    // =====================================================
    // RATE-LIMIT FAILURE
    // =====================================================

    @Test
    void shouldHandleHttp429AsRetryable()
            throws Exception {

        configureFakeTwilio();

        mockHttpStatus(429);

        ProviderSendResponse response =
                provider.send(request(
                        "+94771234567",
                        "Service reminder"
                ));

        assertFailure(
                response,
                FailureCategory.PROVIDER_RATE_LIMITED,
                true
        );

        assertTrue(
                provider.isRetryableFailure(response)
        );

        verify(httpClient, times(1)).send(
                any(HttpRequest.class),
                anyBodyHandler()
        );
    }

    // =====================================================
    // AUTHENTICATION FAILURES
    // =====================================================

    @Test
    void shouldHandleHttp401WithoutRetry()
            throws Exception {

        configureFakeTwilio();

        mockHttpStatus(401);

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.AUTHENTICATION_FAILED,
                false
        );
    }

    @Test
    void shouldHandleHttp403WithoutRetry()
            throws Exception {

        configureFakeTwilio();

        mockHttpStatus(403);

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.AUTHENTICATION_FAILED,
                false
        );
    }

    // =====================================================
    // PROVIDER REJECTION
    // =====================================================

    @Test
    void shouldHandleHttp400WithoutRetry()
            throws Exception {

        configureFakeTwilio();

        mockHttpStatus(400);

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.PROVIDER_REJECTED,
                false
        );
    }

    // =====================================================
    // UNCERTAIN SUBMISSION OUTCOMES
    // =====================================================

    @Test
    void shouldHandleHttp408WithoutRetry()
            throws Exception {

        configureFakeTwilio();

        mockHttpStatus(408);

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.PROVIDER_TEMPORARY_ERROR,
                false
        );
    }

    @Test
    void shouldHandleHttp500WithoutRetry()
            throws Exception {

        configureFakeTwilio();

        mockHttpStatus(500);

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.PROVIDER_TEMPORARY_ERROR,
                false
        );
    }

    @Test
    void shouldHandleHttp503WithoutRetry()
            throws Exception {

        configureFakeTwilio();

        mockHttpStatus(503);

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.PROVIDER_TEMPORARY_ERROR,
                false
        );
    }

    @Test
    void shouldHandleNetworkFailureWithoutRetry()
            throws Exception {

        configureFakeTwilio();

        when(httpClient.send(
                any(HttpRequest.class),
                anyBodyHandler()
        )).thenThrow(
                new IOException("Mock network failure")
        );

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.NETWORK_ERROR,
                false
        );
    }

    @Test
    void shouldHandleTimeoutWithoutRetry()
            throws Exception {

        configureFakeTwilio();

        when(httpClient.send(
                any(HttpRequest.class),
                anyBodyHandler()
        )).thenThrow(
                new HttpTimeoutException(
                        "Mock timeout"
                )
        );

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.NETWORK_ERROR,
                false
        );
    }

    @Test
    void shouldRestoreThreadInterruptFlag()
            throws Exception {

        configureFakeTwilio();

        when(httpClient.send(
                any(HttpRequest.class),
                anyBodyHandler()
        )).thenThrow(
                new InterruptedException(
                        "Mock interruption"
                )
        );

        try {

            assertFailure(
                    provider.send(validRequest()),
                    FailureCategory.NETWORK_ERROR,
                    false
            );

            assertTrue(
                    Thread.currentThread()
                            .isInterrupted()
            );

        } finally {

            // Clear the interrupt flag so that other
            // tests are not affected.

            Thread.interrupted();
        }
    }

    // =====================================================
    // PROVIDER RESPONSE VALIDATION
    // =====================================================

    @Test
    void shouldRejectMissingProviderMessageSid()
            throws Exception {

        configureFakeTwilio();

        mockResponseBody(
                201,
                "{}"
        );

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.UNKNOWN,
                false
        );
    }

    @Test
    void shouldRejectInvalidProviderMessageSid()
            throws Exception {

        configureFakeTwilio();

        mockResponseBody(
                201,
                "{\"sid\":\"invalid-sid\"}"
        );

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.UNKNOWN,
                false
        );
    }

    @Test
    void shouldRejectNonStringProviderMessageSid()
            throws Exception {

        configureFakeTwilio();

        mockResponseBody(
                201,
                "{\"sid\":12345}"
        );

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.UNKNOWN,
                false
        );
    }

    @Test
    void shouldRejectMalformedJsonResponse()
            throws Exception {

        configureFakeTwilio();

        mockResponseBody(
                201,
                "invalid-json"
        );

        assertFailure(
                provider.send(validRequest()),
                FailureCategory.UNKNOWN,
                false
        );
    }

    // =====================================================
    // RETRY CONFIGURATION
    // =====================================================

    @Test
    void shouldReturnConfiguredRetryCount() {

        assertEquals(
                3,
                provider.getMaxRetries()
        );
    }

    @Test
    void shouldPreventNegativeRetryCount() {

        ReflectionTestUtils.setField(
                provider, "maxRetries", -1
        );

        assertEquals(
                0,
                provider.getMaxRetries()
        );
    }

    @Test
    void shouldReturnConfiguredBackoff() {

        assertEquals(
                1000L,
                provider.getBaseBackoffMs()
        );
    }

    @Test
    void shouldEnforceMinimumBackoff() {

        ReflectionTestUtils.setField(
                provider, "baseBackoffMs", 100L
        );

        assertEquals(
                1000L,
                provider.getBaseBackoffMs()
        );
    }

    // =====================================================
    // RETRY CLASSIFICATION
    // =====================================================

    @Test
    void shouldRecognizeRetryableFailure() {

        ProviderSendResponse response =
                failureResponse(
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        true
                );

        assertTrue(
                provider.isRetryableFailure(response)
        );
    }

    @Test
    void shouldRecognizePermanentFailure() {

        ProviderSendResponse response =
                failureResponse(
                        FailureCategory.INVALID_RECIPIENT,
                        false
                );

        assertFalse(
                provider.isRetryableFailure(response)
        );
    }

    @Test
    void shouldNotRetryNetworkFailureEvenWithRetryableFlag() {

        ProviderSendResponse response =
                failureResponse(
                        FailureCategory.NETWORK_ERROR,
                        true
                );

        assertFalse(
                provider.isRetryableFailure(response)
        );
    }

    @Test
    void shouldNotRetryTemporaryProviderFailure() {

        ProviderSendResponse response =
                failureResponse(
                        FailureCategory.PROVIDER_TEMPORARY_ERROR,
                        true
                );

        assertFalse(
                provider.isRetryableFailure(response)
        );
    }

    @Test
    void shouldRespectNonRetryableRateLimitFailure() {

        ProviderSendResponse response =
                failureResponse(
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        false
                );

        assertFalse(
                provider.isRetryableFailure(response)
        );
    }

    @Test
    void shouldNotRetryNullResponse() {

        assertFalse(
                provider.isRetryableFailure(null)
        );
    }

    @Test
    void shouldNotRetryAcceptedResponse() {

        ProviderSendResponse response =
                ProviderSendResponse.of(
                        true,
                        MESSAGE_SID,
                        null,
                        System.currentTimeMillis()
                );

        assertFalse(
                provider.isRetryableFailure(response)
        );
    }

    // =====================================================
    // SUPPORTED NOTIFICATION TYPES
    // =====================================================

    @Test
    void shouldSupportAllNotificationTypes() {

        for (NotificationType type :
                NotificationType.values()) {

            assertTrue(
                    provider.supportsType(type)
            );
        }
    }

    @Test
    void shouldRejectNullNotificationType() {

        assertFalse(
                provider.supportsType(null)
        );
    }

    // =====================================================
    // TEST HELPERS
    // =====================================================

    private ProviderSendRequest request(
            String recipient,
            String message) {

        return new ProviderSendRequest(
                recipient,
                message,
                NotificationType.SERVICE_REMINDER,
                Optional.of("test-notification"),
                Optional.empty()
        );
    }

    private ProviderSendRequest validRequest() {

        return request(
                "+94771234567",
                "Service reminder"
        );
    }

    private void mockSuccessResponse()
            throws Exception {

        mockResponseBody(
                201,
                "{\"sid\":\"" + MESSAGE_SID + "\"}"
        );
    }

    private void mockHttpStatus(int status)
            throws Exception {

        when(httpClient.send(
                any(HttpRequest.class),
                anyBodyHandler()
        )).thenReturn(httpResponse);

        when(httpResponse.statusCode())
                .thenReturn(status);
    }

    private void mockResponseBody(
            int status,
            String body)
            throws Exception {

        mockHttpStatus(status);

        when(httpResponse.body())
                .thenReturn(body);
    }

    private void assertInvalidCallback(
            String callbackUrl) {

        configureFakeTwilio();

        ProviderSendRequest request =
                new ProviderSendRequest(
                        "+94771234567",
                        "Service reminder",
                        NotificationType.SERVICE_REMINDER,
                        Optional.empty(),
                        Optional.of(callbackUrl)
                );

        assertFailure(
                provider.send(request),
                FailureCategory.INVALID_MESSAGE,
                false
        );

        verifyNoInteractions(httpClient);
    }

    private void assertFailure(
            ProviderSendResponse response,
            FailureCategory expectedCategory,
            boolean retryable) {

        assertNotNull(response);

        assertFalse(response.accepted());

        assertNotNull(
                response.failureDetails()
        );

        assertNull(
                response.providerMessageId()
        );

        assertEquals(
                expectedCategory,
                response.failureDetails().category()
        );

        assertEquals(
                retryable,
                response.failureDetails().retryable()
        );

        assertEquals(
                retryable,
                provider.isRetryableFailure(response)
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
                        "Mock provider failure",
                        retryable
                ),
                System.currentTimeMillis()
        );
    }

    private HttpResponse.BodyHandler<String>
    anyBodyHandler() {

        return org.mockito.ArgumentMatchers
                .<HttpResponse.BodyHandler<String>>any();
    }
}
