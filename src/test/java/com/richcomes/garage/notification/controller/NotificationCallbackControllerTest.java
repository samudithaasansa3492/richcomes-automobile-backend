package com.richcomes.garage.notification.controller;

import com.richcomes.garage.notification.provider.CallbackSignatureVerifier;
import com.richcomes.garage.notification.service.NotificationCallbackService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationCallbackControllerTest {

    private static final String MESSAGE_SID =
            "SM0123456789abcdef0123456789abcdef";

    private static final String CALLBACK_URL =
            "https://example.com/api/v1/notifications/callback/1";

    @Mock
    private CallbackSignatureVerifier verifier;

    @Mock
    private NotificationCallbackService service;

    private NotificationCallbackController controller;

    private MultiValueMap<String, String> parameters;

    // =====================================================
    // TEST SETUP
    // =====================================================

    @BeforeEach
    void setUp() {

        controller =
                new NotificationCallbackController(
                        verifier,
                        service
                );

        ReflectionTestUtils.setField(
                controller,
                "enabled",
                true
        );

        ReflectionTestUtils.setField(
                controller,
                "baseUrl",
                "https://example.com"
        );

        parameters = new LinkedMultiValueMap<>();

        parameters.add(
                "MessageSid",
                MESSAGE_SID
        );

        parameters.add(
                "MessageStatus",
                "delivered"
        );
    }

    // =====================================================
    // CONFIGURATION TESTS
    // =====================================================

    @Test
    void disabledCallbackShouldReturn404() {

        ReflectionTestUtils.setField(
                controller,
                "enabled",
                false
        );

        assertEquals(
                404,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    @Test
    void missingBaseUrlShouldReturn404() {

        ReflectionTestUtils.setField(
                controller,
                "baseUrl",
                ""
        );

        assertEquals(
                404,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    @Test
    void invalidBaseUrlShouldReturn503() {

        ReflectionTestUtils.setField(
                controller,
                "baseUrl",
                "http://example.com"
        );

        assertEquals(
                503,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    @Test
    void callbackUrlContainingQueryShouldReturn503() {

        ReflectionTestUtils.setField(
                controller,
                "baseUrl",
                "https://example.com?token=test"
        );

        assertEquals(
                503,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    // =====================================================
    // NOTIFICATION ID TESTS
    // =====================================================

    @Test
    void invalidIdShouldReturn400() {

        assertEquals(
                400,
                controller.callback(
                        0L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    @Test
    void negativeIdShouldReturn400() {

        assertEquals(
                400,
                controller.callback(
                        -1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    @Test
    void nullIdShouldReturn400() {

        assertEquals(
                400,
                controller.callback(
                        null,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    // =====================================================
    // SIGNATURE VALIDATION TESTS
    // =====================================================

    @Test
    void missingSignatureShouldReturn403() {

        assertEquals(
                403,
                controller.callback(
                        1L,
                        null,
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    @Test
    void blankSignatureShouldReturn403() {

        assertEquals(
                403,
                controller.callback(
                        1L,
                        "   ",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    @Test
    void invalidSignatureShouldReturn403() {

        when(verifier.verify(
                anyString(),
                anyMap(),
                anyString()
        )).thenReturn(false);

        assertEquals(
                403,
                controller.callback(
                        1L,
                        "invalid",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(service);
    }

    // =====================================================
    // CALLBACK PARAMETER TESTS
    // =====================================================

    @Test
    void duplicateFormParameterShouldReturn400() {

        parameters.add(
                "MessageStatus",
                "failed"
        );

        assertEquals(
                400,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    @Test
    void emptyParametersShouldReturn400() {

        parameters.clear();

        assertEquals(
                400,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    @Test
    void nullParametersShouldReturn400() {

        assertEquals(
                400,
                controller.callback(
                        1L,
                        "signature",
                        null
                ).getStatusCode().value()
        );

        verifyNoInteractions(verifier, service);
    }

    @Test
    void missingProviderStatusShouldReturn400() {

        parameters.remove("MessageStatus");

        mockValidSignature();

        assertEquals(
                400,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(service);
    }

    @Test
    void missingMessageSidShouldReturn400() {

        parameters.remove("MessageSid");

        mockValidSignature();

        assertEquals(
                400,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(service);
    }

    @Test
    void blankMessageSidShouldReturn400() {

        parameters.set(
                "MessageSid",
                "   "
        );

        mockValidSignature();

        assertEquals(
                400,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(service);
    }

    @Test
    void oversizedProviderStatusShouldReturn400() {

        parameters.set(
                "MessageStatus",
                "A".repeat(31)
        );

        mockValidSignature();

        assertEquals(
                400,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(service);
    }

    @Test
    void oversizedErrorCodeShouldReturn400() {

        parameters.add(
                "ErrorCode",
                "A".repeat(101)
        );

        mockValidSignature();

        assertEquals(
                400,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verifyNoInteractions(service);
    }

    // =====================================================
    // SUCCESSFUL CALLBACK TESTS
    // =====================================================

    @Test
    void validCallbackShouldInvokeService() {

        when(verifier.verify(
                eq(CALLBACK_URL),
                eq(parameters.toSingleValueMap()),
                eq("valid-signature")
        )).thenReturn(true);

        ResponseEntity<Void> response =
                controller.callback(
                        1L,
                        "valid-signature",
                        parameters
                );

        assertEquals(
                204,
                response.getStatusCode().value()
        );

        verify(service).updateDeliveryStatus(
                1L,
                MESSAGE_SID,
                "delivered",
                null
        );

        verifyNoMoreInteractions(service);
    }

    @Test
    void failedCallbackShouldForwardErrorCode() {

        parameters.set(
                "MessageStatus",
                "failed"
        );

        parameters.add(
                "ErrorCode",
                "30003"
        );

        mockValidSignature();

        assertEquals(
                204,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verify(service).updateDeliveryStatus(
                1L,
                MESSAGE_SID,
                "failed",
                "30003"
        );
    }

    @Test
    void undeliveredCallbackShouldForwardErrorCode() {

        parameters.set(
                "MessageStatus",
                "undelivered"
        );

        parameters.add(
                "ErrorCode",
                "30007"
        );

        mockValidSignature();

        assertEquals(
                204,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verify(service).updateDeliveryStatus(
                1L,
                MESSAGE_SID,
                "undelivered",
                "30007"
        );
    }

    @Test
    void trailingSlashShouldBeRemovedFromBaseUrl() {

        ReflectionTestUtils.setField(
                controller,
                "baseUrl",
                "https://example.com/"
        );

        when(verifier.verify(
                eq(CALLBACK_URL),
                eq(parameters.toSingleValueMap()),
                eq("signature")
        )).thenReturn(true);

        assertEquals(
                204,
                controller.callback(
                        1L,
                        "signature",
                        parameters
                ).getStatusCode().value()
        );

        verify(verifier).verify(
                CALLBACK_URL,
                parameters.toSingleValueMap(),
                "signature"
        );

        verify(service).updateDeliveryStatus(
                1L,
                MESSAGE_SID,
                "delivered",
                null
        );
    }

    // =====================================================
    // SERVICE EXCEPTION TESTS
    // =====================================================

    @Test
    void serviceConflictShouldPropagate() {

        mockValidSignature();

        doThrow(
                new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Provider message ID mismatch"
                )
        ).when(service).updateDeliveryStatus(
                1L,
                MESSAGE_SID,
                "delivered",
                null
        );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> controller.callback(
                                1L,
                                "signature",
                                parameters
                        )
                );

        assertEquals(
                409,
                exception.getStatusCode().value()
        );
    }

    @Test
    void notificationNotFoundShouldPropagate() {

        mockValidSignature();

        doThrow(
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Notification not found"
                )
        ).when(service).updateDeliveryStatus(
                1L,
                MESSAGE_SID,
                "delivered",
                null
        );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> controller.callback(
                                1L,
                                "signature",
                                parameters
                        )
                );

        assertEquals(
                404,
                exception.getStatusCode().value()
        );
    }

    // =====================================================
    // TEST HELPER
    // =====================================================

    private void mockValidSignature() {

        when(verifier.verify(
                anyString(),
                anyMap(),
                anyString()
        )).thenReturn(true);
    }
}
