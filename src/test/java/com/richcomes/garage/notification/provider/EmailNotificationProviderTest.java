package com.richcomes.garage.notification.provider;

import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationType;

import com.richcomes.garage.notification.provider.NotificationProvider.ProviderSendRequest;
import com.richcomes.garage.notification.provider.NotificationProvider.ProviderSendResponse;
import com.richcomes.garage.notification.provider.NotificationProvider.FailureCategory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailNotificationProviderTest {

    @Mock
    private JavaMailSender mailSender;

    private EmailNotificationProvider provider;

    @BeforeEach
    void setUp() {

        provider = new EmailNotificationProvider(
                mailSender
        );

        ReflectionTestUtils.setField(
                provider,
                "enabled",
                true
        );

        ReflectionTestUtils.setField(
                provider,
                "from",
                "garage@example.com"
        );
    }

    // =====================================================
    // CHANNEL TEST
    // =====================================================

    @Test
    void shouldReturnEmailChannel() {

        assertEquals(
                NotificationChannel.EMAIL,
                provider.getChannel()
        );
    }

    // =====================================================
    // CONFIGURATION TESTS
    // =====================================================

    @Test
    void shouldBeEnabledWithValidConfiguration() {

        assertTrue(provider.isEnabled());
    }

    @Test
    void shouldBeDisabledWhenFlagIsFalse() {

        ReflectionTestUtils.setField(
                provider,
                "enabled",
                false
        );

        assertFalse(provider.isEnabled());
    }

    @Test
    void shouldBeDisabledWhenSenderIsMissing() {

        ReflectionTestUtils.setField(
                provider,
                "from",
                ""
        );

        assertFalse(provider.isEnabled());
    }

    @Test
    void shouldBeDisabledWhenSenderIsInvalid() {

        ReflectionTestUtils.setField(
                provider,
                "from",
                "invalid-email"
        );

        assertFalse(provider.isEnabled());
    }

    // =====================================================
    // SUCCESSFUL EMAIL SUBMISSION
    // =====================================================

    @Test
    void shouldSendEmailSuccessfully() {

        ProviderSendRequest request =
                createRequest(
                        "customer@example.com",
                        "Your vehicle is due for service.",
                        NotificationType.SERVICE_REMINDER
                );

        ProviderSendResponse response =
                provider.send(request);

        assertTrue(response.accepted());

        assertNull(response.failureDetails());

        verify(mailSender, times(1))
                .send(any(SimpleMailMessage.class));
    }

    // =====================================================
    // VERIFY EMAIL CONTENT
    // =====================================================

    @Test
    void shouldSendCorrectEmailContent() {

        ProviderSendRequest request =
                createRequest(
                        "customer@example.com",
                        "Your appointment is confirmed.",
                        NotificationType.APPOINTMENT_CONFIRMATION
                );

        provider.send(request);

        ArgumentCaptor<SimpleMailMessage> captor =
                ArgumentCaptor.forClass(
                        SimpleMailMessage.class
                );

        verify(mailSender).send(captor.capture());

        SimpleMailMessage email = captor.getValue();

        assertEquals(
                "garage@example.com",
                email.getFrom()
        );

        assertArrayEquals(
                new String[]{"customer@example.com"},
                email.getTo()
        );

        assertEquals(
                "Richcomes - Appointment Confirmation",
                email.getSubject()
        );

        assertEquals(
                "Your appointment is confirmed.",
                email.getText()
        );
    }

    // =====================================================
    // INVALID RECIPIENT
    // =====================================================

    @Test
    void shouldRejectInvalidRecipient() {

        ProviderSendRequest request =
                createRequest(
                        "invalid-email",
                        "Service reminder",
                        NotificationType.SERVICE_REMINDER
                );

        ProviderSendResponse response =
                provider.send(request);

        assertFalse(response.accepted());

        assertNotNull(response.failureDetails());

        assertEquals(
                FailureCategory.INVALID_RECIPIENT,
                response.failureDetails().category()
        );

        verifyNoInteractions(mailSender);
    }

    // =====================================================
    // DISABLED PROVIDER
    // =====================================================

    @Test
    void shouldNotSendWhenProviderDisabled() {

        ReflectionTestUtils.setField(
                provider,
                "enabled",
                false
        );

        ProviderSendRequest request =
                createRequest(
                        "customer@example.com",
                        "Service reminder",
                        NotificationType.SERVICE_REMINDER
                );

        ProviderSendResponse response =
                provider.send(request);

        assertFalse(response.accepted());

        assertEquals(
                FailureCategory.PROVIDER_UNAVAILABLE,
                response.failureDetails().category()
        );

        verifyNoInteractions(mailSender);
    }

    // =====================================================
    // NULL REQUEST
    // =====================================================

    @Test
    void shouldRejectNullRequest() {

        ProviderSendResponse response =
                provider.send(null);

        assertFalse(response.accepted());

        assertEquals(
                FailureCategory.INVALID_MESSAGE,
                response.failureDetails().category()
        );

        verifyNoInteractions(mailSender);
    }

    // =====================================================
    // MESSAGE LENGTH VALIDATION
    // =====================================================

    @Test
    void shouldRejectMessageExceedingMaximumLength() {

        String longMessage = "A".repeat(5001);

        ProviderSendRequest request =
                createRequest(
                        "customer@example.com",
                        longMessage,
                        NotificationType.GENERAL_ALERT
                );

        ProviderSendResponse response =
                provider.send(request);

        assertFalse(response.accepted());

        assertEquals(
                FailureCategory.INVALID_MESSAGE,
                response.failureDetails().category()
        );

        verifyNoInteractions(mailSender);
    }

    // =====================================================
    // SMTP FAILURE
    // =====================================================

    @Test
    void shouldHandleSmtpFailure() {

        doThrow(new MailSendException("SMTP failure"))
                .when(mailSender)
                .send(any(SimpleMailMessage.class));

        ProviderSendRequest request =
                createRequest(
                        "customer@example.com",
                        "Payment receipt",
                        NotificationType.PAYMENT_RECEIPT
                );

        ProviderSendResponse response =
                provider.send(request);

        assertFalse(response.accepted());

        assertNotNull(response.failureDetails());

        assertEquals(
                FailureCategory.UNKNOWN,
                response.failureDetails().category()
        );

        assertFalse(
                response.failureDetails().retryable()
        );

        verify(mailSender, times(1))
                .send(any(SimpleMailMessage.class));
    }

    // =====================================================
    // UNEXPECTED FAILURE
    // =====================================================

    @Test
    void shouldHandleUnexpectedRuntimeException() {

        doThrow(new IllegalStateException("Unexpected error"))
                .when(mailSender)
                .send(any(SimpleMailMessage.class));

        ProviderSendRequest request =
                createRequest(
                        "customer@example.com",
                        "Invoice notification",
                        NotificationType.INVOICE_READY
                );

        ProviderSendResponse response =
                provider.send(request);

        assertFalse(response.accepted());

        assertFalse(
                response.failureDetails().retryable()
        );
    }

    // =====================================================
    // RETRY POLICY
    // =====================================================

    @Test
    void shouldDisableAutomaticEmailRetries() {

        assertEquals(
                0,
                provider.getMaxRetries()
        );
    }

    @Test
    void shouldReturnDefaultBackoff() {

        assertEquals(
                1000L,
                provider.getBaseBackoffMs()
        );
    }

    @Test
    void shouldNotRetryNullResponse() {

        assertFalse(
                provider.isRetryableFailure(null)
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
                    provider.supportsType(type),
                    "Unsupported type: " + type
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
    // TEST HELPER
    // =====================================================

    private ProviderSendRequest createRequest(
            String recipient,
            String message,
            NotificationType type) {

        return new ProviderSendRequest(
                recipient,
                message,
                type,
                Optional.of("test-notification-001"),
                Optional.empty()
        );
    }
}
