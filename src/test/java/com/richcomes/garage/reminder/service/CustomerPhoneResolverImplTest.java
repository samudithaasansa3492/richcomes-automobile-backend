package com.richcomes.garage.reminder.service;

import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.service.CustomerService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerPhoneResolverImplTest {

    @Mock
    private CustomerService customerService;

    @Mock
    private Customer customer;

    @InjectMocks
    private CustomerPhoneResolverImpl resolver;

    private static final Long CUSTOMER_ID = 1L;

    private static final String LOCAL_PHONE =
            "0771234567";

    private static final String INTERNATIONAL_PHONE =
            "+94771234567";

    private static final String EMAIL =
            "customer@example.com";

    // =====================================================
    // PHONE RESOLUTION - SUCCESSFUL REQUESTS
    // =====================================================

    @Test
    void phoneForCustomer_withValidActiveCustomer_returnsPhone() {

        mockEligibleSmsCustomer(LOCAL_PHONE);

        String result =
                resolver.phoneForCustomer(CUSTOMER_ID);

        assertEquals(LOCAL_PHONE, result);

        verify(customerService)
                .getCustomerEntityById(CUSTOMER_ID);
    }

    @Test
    void phoneForCustomer_withValidPlus94Format_returnsPhone() {

        mockEligibleSmsCustomer(INTERNATIONAL_PHONE);

        assertEquals(
                INTERNATIONAL_PHONE,
                resolver.phoneForCustomer(CUSTOMER_ID)
        );
    }

    // =====================================================
    // PHONE RESOLUTION - INVALID CUSTOMER IDS
    // =====================================================

    @Test
    void phoneForCustomer_withNullCustomerId_returnsNull() {

        assertNull(
                resolver.phoneForCustomer(null)
        );

        verifyNoInteractions(customerService);
    }

    @Test
    void phoneForCustomer_withZeroCustomerId_returnsNull() {

        assertNull(
                resolver.phoneForCustomer(0L)
        );

        verifyNoInteractions(customerService);
    }

    @Test
    void phoneForCustomer_withNegativeCustomerId_returnsNull() {

        assertNull(
                resolver.phoneForCustomer(-1L)
        );

        verifyNoInteractions(customerService);
    }

    // =====================================================
    // CUSTOMER AVAILABILITY
    // =====================================================

    @Test
    void phoneForCustomer_withCustomerNotFound_returnsNull() {

        when(customerService.getCustomerEntityById(999L))
                .thenReturn(null);

        assertNull(
                resolver.phoneForCustomer(999L)
        );
    }

    @Test
    void phoneForCustomer_withNotFoundException_returnsNull() {

        when(customerService.getCustomerEntityById(999L))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Customer not found"
                        )
                );

        assertNull(
                resolver.phoneForCustomer(999L)
        );
    }

    @Test
    void phoneForCustomer_withInactiveCustomer_returnsNull() {

        when(customerService.getCustomerEntityById(CUSTOMER_ID))
                .thenReturn(customer);

        when(customer.getStatus())
                .thenReturn(CustomerStatus.SUSPENDED);

        assertNull(
                resolver.phoneForCustomer(CUSTOMER_ID)
        );
    }

    // =====================================================
    // F2 - SMS CONSENT AND MOBILE VERIFICATION
    // =====================================================

    @Test
    void phoneForCustomer_withoutSmsConsent_returnsNull() {

        mockActiveCustomer();

        when(customer.isMobileVerified())
                .thenReturn(true);

        when(customer.isSmsConsent())
                .thenReturn(false);

        assertNull(
                resolver.phoneForCustomer(CUSTOMER_ID)
        );

        verify(customer).isSmsConsent();
    }

    @Test
    void phoneForCustomer_withUnverifiedMobile_returnsNull() {

        mockActiveCustomer();

        when(customer.isMobileVerified())
                .thenReturn(false);

        assertNull(
                resolver.phoneForCustomer(CUSTOMER_ID)
        );

        verify(customer).isMobileVerified();
        verify(customer, never()).isSmsConsent();
    }

    // =====================================================
    // MOBILE NUMBER VALIDATION
    // =====================================================

    @Test
    void phoneForCustomer_withNoMobileNumber_returnsNull() {

        mockEligibleSmsCustomer(null);

        assertNull(
                resolver.phoneForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void phoneForCustomer_withBlankMobileNumber_returnsNull() {

        mockEligibleSmsCustomer("   ");

        assertNull(
                resolver.phoneForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void phoneForCustomer_withInvalidMobileFormat_returnsNull() {

        mockEligibleSmsCustomer("1234567890");

        assertNull(
                resolver.phoneForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void phoneForCustomer_withShortMobileNumber_returnsNull() {

        mockEligibleSmsCustomer("077123");

        assertNull(
                resolver.phoneForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void phoneForCustomer_withLongMobileNumber_returnsNull() {

        mockEligibleSmsCustomer("077123456789");

        assertNull(
                resolver.phoneForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void phoneForCustomer_withAlphabeticalCharacters_returnsNull() {

        mockEligibleSmsCustomer("077ABC4567");

        assertNull(
                resolver.phoneForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void phoneForCustomer_withUnsupportedCountryCode_returnsNull() {

        mockEligibleSmsCustomer("+447712345678");

        assertNull(
                resolver.phoneForCustomer(CUSTOMER_ID)
        );
    }

    // =====================================================
    // PHONE RESOLUTION - EXCEPTION HANDLING
    // =====================================================

    @Test
    void phoneForCustomer_withServiceException_propagatesException() {

        RuntimeException expected =
                new RuntimeException("Database error");

        when(customerService.getCustomerEntityById(CUSTOMER_ID))
                .thenThrow(expected);

        RuntimeException actual = assertThrows(
                RuntimeException.class,
                () -> resolver.phoneForCustomer(CUSTOMER_ID)
        );

        assertSame(expected, actual);
    }

    @Test
    void phoneForCustomer_withInternalServerError_propagatesException() {

        when(customerService.getCustomerEntityById(CUSTOMER_ID))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.INTERNAL_SERVER_ERROR,
                                "Customer lookup failed"
                        )
                );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> resolver.phoneForCustomer(CUSTOMER_ID)
        );

        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR,
                exception.getStatusCode()
        );
    }

    // =====================================================
    // EMAIL RESOLUTION - SUCCESSFUL REQUEST
    // =====================================================

    @Test
    void emailForCustomer_withValidActiveCustomer_returnsEmail() {

        mockEligibleEmailCustomer(EMAIL);

        String result =
                resolver.emailForCustomer(CUSTOMER_ID);

        assertEquals(EMAIL, result);

        verify(customerService)
                .getCustomerEntityById(CUSTOMER_ID);
    }

    // =====================================================
    // EMAIL RESOLUTION - INVALID CUSTOMER IDS
    // =====================================================

    @Test
    void emailForCustomer_withNullCustomerId_returnsNull() {

        assertNull(
                resolver.emailForCustomer(null)
        );

        verifyNoInteractions(customerService);
    }

    @Test
    void emailForCustomer_withZeroCustomerId_returnsNull() {

        assertNull(
                resolver.emailForCustomer(0L)
        );

        verifyNoInteractions(customerService);
    }

    @Test
    void emailForCustomer_withNegativeCustomerId_returnsNull() {

        assertNull(
                resolver.emailForCustomer(-1L)
        );

        verifyNoInteractions(customerService);
    }

    // =====================================================
    // EMAIL - CUSTOMER AVAILABILITY
    // =====================================================

    @Test
    void emailForCustomer_withCustomerNotFound_returnsNull() {

        when(customerService.getCustomerEntityById(999L))
                .thenReturn(null);

        assertNull(
                resolver.emailForCustomer(999L)
        );
    }

    @Test
    void emailForCustomer_withNotFoundException_returnsNull() {

        when(customerService.getCustomerEntityById(999L))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Customer not found"
                        )
                );

        assertNull(
                resolver.emailForCustomer(999L)
        );
    }

    @Test
    void emailForCustomer_withInactiveCustomer_returnsNull() {

        when(customerService.getCustomerEntityById(CUSTOMER_ID))
                .thenReturn(customer);

        when(customer.getStatus())
                .thenReturn(CustomerStatus.SUSPENDED);

        assertNull(
                resolver.emailForCustomer(CUSTOMER_ID)
        );
    }

    // =====================================================
    // F2 - EMAIL CONSENT AND VERIFICATION
    // =====================================================

    @Test
    void emailForCustomer_withoutEmailConsent_returnsNull() {

        mockActiveCustomer();

        when(customer.isEmailVerified())
                .thenReturn(true);

        when(customer.isEmailConsent())
                .thenReturn(false);

        assertNull(
                resolver.emailForCustomer(CUSTOMER_ID)
        );

        verify(customer).isEmailConsent();
    }

    @Test
    void emailForCustomer_withUnverifiedEmail_returnsNull() {

        mockActiveCustomer();

        when(customer.isEmailVerified())
                .thenReturn(false);

        assertNull(
                resolver.emailForCustomer(CUSTOMER_ID)
        );

        verify(customer).isEmailVerified();
        verify(customer, never()).isEmailConsent();
    }

    // =====================================================
    // EMAIL FORMAT VALIDATION
    // =====================================================

    @Test
    void emailForCustomer_withNoEmail_returnsNull() {

        mockEligibleEmailCustomer(null);

        assertNull(
                resolver.emailForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void emailForCustomer_withBlankEmail_returnsNull() {

        mockEligibleEmailCustomer("   ");

        assertNull(
                resolver.emailForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void emailForCustomer_withInvalidEmailFormat_returnsNull() {

        mockEligibleEmailCustomer("not-an-email");

        assertNull(
                resolver.emailForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void emailForCustomer_withoutDomain_returnsNull() {

        mockEligibleEmailCustomer("customer@");

        assertNull(
                resolver.emailForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void emailForCustomer_withoutLocalPart_returnsNull() {

        mockEligibleEmailCustomer("@example.com");

        assertNull(
                resolver.emailForCustomer(CUSTOMER_ID)
        );
    }

    @Test
    void emailForCustomer_withWhitespaceInsideEmail_returnsNull() {

        mockEligibleEmailCustomer(
                "customer name@example.com"
        );

        assertNull(
                resolver.emailForCustomer(CUSTOMER_ID)
        );
    }

    // =====================================================
    // EMAIL RESOLUTION - EXCEPTION HANDLING
    // =====================================================

    @Test
    void emailForCustomer_withServiceException_propagatesException() {

        RuntimeException expected =
                new RuntimeException("Database error");

        when(customerService.getCustomerEntityById(CUSTOMER_ID))
                .thenThrow(expected);

        RuntimeException actual = assertThrows(
                RuntimeException.class,
                () -> resolver.emailForCustomer(CUSTOMER_ID)
        );

        assertSame(expected, actual);
    }

    @Test
    void emailForCustomer_withInternalServerError_propagatesException() {

        when(customerService.getCustomerEntityById(CUSTOMER_ID))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.INTERNAL_SERVER_ERROR,
                                "Customer lookup failed"
                        )
                );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> resolver.emailForCustomer(CUSTOMER_ID)
        );

        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR,
                exception.getStatusCode()
        );
    }

    // =====================================================
    // SHARED TEST HELPERS
    // =====================================================

    private void mockActiveCustomer() {

        when(customerService.getCustomerEntityById(CUSTOMER_ID))
                .thenReturn(customer);

        when(customer.getStatus())
                .thenReturn(CustomerStatus.ACTIVE);
    }

    private void mockEligibleSmsCustomer(String phone) {

        mockActiveCustomer();

        when(customer.isSmsConsent())
                .thenReturn(true);

        when(customer.isMobileVerified())
                .thenReturn(true);

        when(customer.getMobile())
                .thenReturn(phone);
    }

    private void mockEligibleEmailCustomer(String email) {

        mockActiveCustomer();

        when(customer.isEmailConsent())
                .thenReturn(true);

        when(customer.isEmailVerified())
                .thenReturn(true);

        when(customer.getEmail())
                .thenReturn(email);
    }
}
