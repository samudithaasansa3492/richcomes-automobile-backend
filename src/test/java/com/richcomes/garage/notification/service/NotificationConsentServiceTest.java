package com.richcomes.garage.notification.service;

import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.notification.enums.NotificationChannel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationConsentServiceTest {

    @Mock
    private CustomerService customerService;

    @Mock
    private Customer customer;

    private NotificationConsentService consentService;

    @BeforeEach
    void setUp() {

        consentService =
                new NotificationConsentService(
                        customerService
                );

        when(customerService.getCustomerEntityById(1L))
                .thenReturn(customer);

        when(customer.getStatus())
                .thenReturn(CustomerStatus.ACTIVE);

        when(customer.getMobile())
                .thenReturn("0771234567");

        when(customer.isMobileVerified())
                .thenReturn(true);

        when(customer.isSmsConsent())
                .thenReturn(true);

        when(customer.getEmail())
                .thenReturn("customer@example.com");

        when(customer.isEmailVerified())
                .thenReturn(true);

        when(customer.isEmailConsent())
                .thenReturn(true);
    }

    @Test
    void verifiedMobileWithConsentShouldBeAllowed() {

        assertTrue(consentService.isAllowed(
                1L,
                NotificationChannel.SMS,
                "0771234567"
        ));
    }

    @Test
    void internationalMobileShouldMatchLocalNumber() {

        assertTrue(consentService.isAllowed(
                1L,
                NotificationChannel.SMS,
                "+94771234567"
        ));
    }

    @Test
    void smsWithoutConsentShouldBeRejected() {

        when(customer.isSmsConsent()).thenReturn(false);

        assertFalse(consentService.isAllowed(
                1L,
                NotificationChannel.SMS,
                "0771234567"
        ));
    }

    @Test
    void unverifiedMobileShouldBeRejected() {

        when(customer.isMobileVerified())
                .thenReturn(false);

        assertFalse(consentService.isAllowed(
                1L,
                NotificationChannel.SMS,
                "0771234567"
        ));
    }

    @Test
    void differentMobileShouldBeRejected() {

        assertFalse(consentService.isAllowed(
                1L,
                NotificationChannel.SMS,
                "0779876543"
        ));
    }

    @Test
    void invalidMobileFormatShouldBeRejected() {

        assertFalse(consentService.isAllowed(
                1L,
                NotificationChannel.SMS,
                "invalid"
        ));
    }

    @Test
    void verifiedEmailWithConsentShouldBeAllowed() {

        assertTrue(consentService.isAllowed(
                1L,
                NotificationChannel.EMAIL,
                "customer@example.com"
        ));
    }

    @Test
    void emailMatchingShouldIgnoreCase() {

        assertTrue(consentService.isAllowed(
                1L,
                NotificationChannel.EMAIL,
                "CUSTOMER@example.com"
        ));
    }

    @Test
    void emailWithoutConsentShouldBeRejected() {

        when(customer.isEmailConsent())
                .thenReturn(false);

        assertFalse(consentService.isAllowed(
                1L,
                NotificationChannel.EMAIL,
                "customer@example.com"
        ));
    }

    @Test
    void unverifiedEmailShouldBeRejected() {

        when(customer.isEmailVerified())
                .thenReturn(false);

        assertFalse(consentService.isAllowed(
                1L,
                NotificationChannel.EMAIL,
                "customer@example.com"
        ));
    }

    @Test
    void differentEmailShouldBeRejected() {

        assertFalse(consentService.isAllowed(
                1L,
                NotificationChannel.EMAIL,
                "other@example.com"
        ));
    }

    @Test
    void missingCustomerShouldBeRejected() {

        when(customerService.getCustomerEntityById(1L))
                .thenReturn(null);

        assertFalse(consentService.isAllowed(
                1L,
                NotificationChannel.SMS,
                "0771234567"
        ));
    }

    @Test
    void customerNotFoundShouldBeRejected() {

        when(customerService.getCustomerEntityById(1L))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND
                        )
                );

        assertFalse(consentService.isAllowed(
                1L,
                NotificationChannel.SMS,
                "0771234567"
        ));
    }

    @Test
    void nonActiveCustomerShouldBeRejected() {

        when(customer.getStatus()).thenReturn(null);

        assertFalse(consentService.isAllowed(
                1L,
                NotificationChannel.SMS,
                "0771234567"
        ));
    }

    @Test
    void nullCustomerIdShouldBeRejected() {

        assertFalse(consentService.isAllowed(
                null,
                NotificationChannel.EMAIL,
                "customer@example.com"
        ));
    }

    @Test
    void invalidCustomerIdShouldBeRejected() {

        assertFalse(consentService.isAllowed(
                0L,
                NotificationChannel.EMAIL,
                "customer@example.com"
        ));
    }

    @Test
    void systemChannelShouldNotRequireContactConsent() {

        assertTrue(consentService.isAllowed(
                null,
                NotificationChannel.SYSTEM,
                "SYSTEM"
        ));

        verifyNoInteractions(customerService);
    }

    @Test
    void changedMobileShouldRejectPreviouslyEligibleDestination() {
        assertTrue(consentService.isAllowed(1L, NotificationChannel.SMS, "0771234567"));
        when(customer.getMobile()).thenReturn("0779876543");
        assertFalse(consentService.isAllowed(1L, NotificationChannel.SMS, "0771234567"));
        verify(customerService, times(2)).getCustomerEntityById(1L);
    }

    @Test
    void changedEmailShouldRejectPreviouslyEligibleDestination() {
        assertTrue(consentService.isAllowed(1L, NotificationChannel.EMAIL, "customer@example.com"));
        when(customer.getEmail()).thenReturn("new@example.com");
        assertFalse(consentService.isAllowed(1L, NotificationChannel.EMAIL, "customer@example.com"));
        verify(customerService, times(2)).getCustomerEntityById(1L);
    }

    @Test
    void revokedSmsConsentShouldRejectPreviouslyEligibleDestination() {
        assertTrue(consentService.isAllowed(1L, NotificationChannel.SMS, "0771234567"));
        when(customer.isSmsConsent()).thenReturn(false);
        assertFalse(consentService.isAllowed(1L, NotificationChannel.SMS, "0771234567"));
    }

    @Test
    void revokedEmailVerificationShouldRejectPreviouslyEligibleDestination() {
        assertTrue(consentService.isAllowed(1L, NotificationChannel.EMAIL, "customer@example.com"));
        when(customer.isEmailVerified()).thenReturn(false);
        assertFalse(consentService.isAllowed(1L, NotificationChannel.EMAIL, "customer@example.com"));
    }
}
