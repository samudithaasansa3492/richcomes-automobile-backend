package com.richcomes.garage.notification.provider;

import com.richcomes.garage.notification.enums.NotificationType;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static com.richcomes.garage.notification.provider.NotificationProvider.*;

class NotificationProviderTest {

    @Test
    void validRequestCreatesSuccessfully() {

        ProviderSendRequest request =
                new ProviderSendRequest(
                        "+94771234567",
                        "Service reminder",
                        NotificationType.SERVICE_REMINDER,
                        Optional.of("notification-1"),
                        Optional.empty()
                );

        assertEquals("+94771234567", request.recipient());
        assertEquals("Service reminder", request.message());
        assertEquals(
                NotificationType.SERVICE_REMINDER,
                request.type()
        );

        assertEquals(
                "notification-1",
                request.idempotencyKey().orElseThrow()
        );
    }

    @Test
    void nullRecipientThrowsException() {

        assertThrows(IllegalArgumentException.class, () ->
                new ProviderSendRequest(
                        null,
                        "Message",
                        NotificationType.GENERAL_ALERT,
                        Optional.empty(),
                        Optional.empty()
                )
        );
    }

    @Test
    void blankRecipientThrowsException() {

        assertThrows(IllegalArgumentException.class, () ->
                new ProviderSendRequest(
                        " ",
                        "Message",
                        NotificationType.GENERAL_ALERT,
                        Optional.empty(),
                        Optional.empty()
                )
        );
    }

    @Test
    void nullMessageThrowsException() {

        assertThrows(IllegalArgumentException.class, () ->
                new ProviderSendRequest(
                        "customer@example.com",
                        null,
                        NotificationType.GENERAL_ALERT,
                        Optional.empty(),
                        Optional.empty()
                )
        );
    }

    @Test
    void blankMessageThrowsException() {

        assertThrows(IllegalArgumentException.class, () ->
                new ProviderSendRequest(
                        "customer@example.com",
                        " ",
                        NotificationType.GENERAL_ALERT,
                        Optional.empty(),
                        Optional.empty()
                )
        );
    }

    @Test
    void nullTypeThrowsException() {

        assertThrows(IllegalArgumentException.class, () ->
                new ProviderSendRequest(
                        "customer@example.com",
                        "Message",
                        null,
                        Optional.empty(),
                        Optional.empty()
                )
        );
    }

    @Test
    void acceptedResponseCreatesSuccessfully() {

        ProviderSendResponse response =
                ProviderSendResponse.of(
                        true,
                        "provider-123",
                        null,
                        System.currentTimeMillis()
                );

        assertTrue(response.accepted());
        assertEquals(
                "provider-123",
                response.providerMessageId()
        );
        assertNull(response.failureDetails());
    }

    @Test
    void acceptedEmailMayHaveNoProviderId() {

        ProviderSendResponse response =
                ProviderSendResponse.of(
                        true,
                        null,
                        null,
                        System.currentTimeMillis()
                );

        assertTrue(response.accepted());
        assertNull(response.providerMessageId());
    }

    @Test
    void rejectedResponseRequiresFailureDetails() {

        assertThrows(IllegalArgumentException.class, () ->
                ProviderSendResponse.of(
                        false,
                        null,
                        null,
                        System.currentTimeMillis()
                )
        );
    }

    @Test
    void retryableFailureContainsCorrectDetails() {

        FailureDetails failure =
                FailureDetails.of(
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        "429",
                        "Rate limit exceeded",
                        true
                );

        ProviderSendResponse response =
                ProviderSendResponse.of(
                        false,
                        null,
                        failure,
                        System.currentTimeMillis()
                );

        assertFalse(response.accepted());
        assertTrue(response.failureDetails().retryable());

        assertEquals(
                FailureCategory.PROVIDER_RATE_LIMITED,
                response.failureDetails().category()
        );
    }

    @Test
    void permanentFailureIsNotRetryable() {

        FailureDetails failure =
                FailureDetails.of(
                        FailureCategory.INVALID_RECIPIENT,
                        "INVALID",
                        "Invalid recipient",
                        false
                );

        assertFalse(failure.retryable());
        assertEquals("INVALID", failure.providerErrorCode());
    }

    @Test
    void failureCategoryCannotBeNull() {

        assertThrows(IllegalArgumentException.class, () ->
                FailureDetails.of(
                        null,
                        "ERROR",
                        "Message",
                        false
                )
        );
    }

    @Test
    void providerExceptionPreservesDetails() {

        NotificationProviderException exception =
                new NotificationProviderException(
                        "Rate limited",
                        FailureCategory.PROVIDER_RATE_LIMITED,
                        true
                );

        assertTrue(exception.isRetryable());

        assertEquals(
                FailureCategory.PROVIDER_RATE_LIMITED,
                exception.getCategory()
        );

        assertEquals(
                "Rate limited",
                exception.getMessage()
        );
    }

    @Test
    void providerExceptionPreservesCause() {

        RuntimeException cause =
                new RuntimeException("Network failure");

        NotificationProviderException exception =
                new NotificationProviderException(
                        "Provider error",
                        cause,
                        FailureCategory.NETWORK_ERROR,
                        false
                );

        assertSame(cause, exception.getCause());
        assertFalse(exception.isRetryable());
    }
}
