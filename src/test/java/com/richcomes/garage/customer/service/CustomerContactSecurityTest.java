
package com.richcomes.garage.customer.service;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.CustomerContactSecurityService;
import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.customer.repository.CustomerRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerContactSecurityTest {

    private static final Long CUSTOMER_ID = 10L;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private CustomerContactSecurityService contactSecurity;

    @Mock
    private AccountPrincipal actor;

    @InjectMocks
    private CustomerService customerService;

    private Customer customer;

    @BeforeEach
    void setUp() {

        customer = new Customer();

        ReflectionTestUtils.setField(
                customer,
                "id",
                CUSTOMER_ID
        );

        customer.setCustomerType(CustomerType.PERSONAL);
        customer.setName("Test Customer");
        customer.setNic("123456789V");
        customer.setAddress("10 Main Street");
        customer.setCity("Colombo");
        customer.setStatus(CustomerStatus.ACTIVE);

        customer.setMobile("0771234567");
        customer.setMobileVerified(true);
        customer.setSmsConsent(true);

        customer.setEmail("old@example.com");
        customer.setEmailVerified(true);
        customer.setEmailConsent(true);
    }

    private void authorizeOwner() {

        when(actor.accountId()).thenReturn(1L);
        when(actor.roles()).thenReturn(Set.of("OWNER"));
        when(actor.permissions())
                .thenReturn(Set.of("customer:manage"));
    }

    private void mockCustomerLock() {

        when(customerRepository.lockById(CUSTOMER_ID))
                .thenReturn(Optional.of(customer));
    }

    private void mockCustomerSave() {

        when(customerRepository.save(customer))
                .thenReturn(customer);
    }

    private void prepareAuthorizedUpdate() {

        authorizeOwner();
        mockCustomerLock();
        mockCustomerSave();
    }

    private void updateCustomer(CustomerUpdateRequest request) {

        customerService.updateCustomer(
                CUSTOMER_ID,
                request,
                actor
        );
    }

    // Test 01 - Changed mobile number

    @Test
    void resetsMobileVerificationAndSmsConsentWhenMobileChanges() {

        prepareAuthorizedUpdate();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setMobile("0712345678");

        updateCustomer(request);

        assertEquals("0712345678", customer.getMobile());

        assertEquals(false, ReflectionTestUtils.getField(
                customer, "mobileVerified"));

        assertEquals(false, ReflectionTestUtils.getField(
                customer, "smsConsent"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "emailVerified"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "emailConsent"));

        verifyNoInteractions(contactSecurity);
    }

    // Test 02 - Unchanged mobile number

    @Test
    void preservesMobileVerificationAndConsentWhenMobileIsUnchanged() {

        prepareAuthorizedUpdate();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setMobile("0771234567");

        updateCustomer(request);

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "mobileVerified"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "smsConsent"));

        verifyNoInteractions(contactSecurity);
    }

    // Test 03 - Changed email address

    @Test
    void resetsEmailVerificationAndConsentWhenEmailChanges() {

        prepareAuthorizedUpdate();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setEmail("new@example.com");

        updateCustomer(request);

        assertEquals("new@example.com", customer.getEmail());

        assertEquals(false, ReflectionTestUtils.getField(
                customer, "emailVerified"));

        assertEquals(false, ReflectionTestUtils.getField(
                customer, "emailConsent"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "mobileVerified"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "smsConsent"));

        verify(contactSecurity).invalidateBeforeEmailChange(
                customer,
                "new@example.com",
                actor
        );
    }

    // Test 04 - Removed email address

    @Test
    void resetsEmailVerificationAndConsentWhenEmailIsRemoved() {

        prepareAuthorizedUpdate();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setEmail("");

        updateCustomer(request);

        assertNull(customer.getEmail());

        assertEquals(false, ReflectionTestUtils.getField(
                customer, "emailVerified"));

        assertEquals(false, ReflectionTestUtils.getField(
                customer, "emailConsent"));

        verify(contactSecurity).invalidateBeforeEmailChange(
                customer,
                null,
                actor
        );
    }

    // Test 05 - Unchanged email address

    @Test
    void preservesEmailVerificationAndConsentWhenEmailIsUnchanged() {

        prepareAuthorizedUpdate();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setEmail("old@example.com");

        updateCustomer(request);

        assertEquals("old@example.com", customer.getEmail());

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "emailVerified"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "emailConsent"));

        verifyNoInteractions(contactSecurity);
    }

    // Test 06 - Case-only email change

    @Test
    void preservesSecurityStateForCaseOnlyEmailChange() {

        prepareAuthorizedUpdate();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setEmail("OLD@EXAMPLE.COM");

        updateCustomer(request);

        assertEquals("old@example.com", customer.getEmail());

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "emailVerified"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "emailConsent"));

        verifyNoInteractions(contactSecurity);
    }

    // Test 07 - Omitted email address

    @Test
    void preservesExistingEmailWhenEmailIsOmitted() {

        prepareAuthorizedUpdate();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setName("Updated Customer");

        updateCustomer(request);

        assertEquals("Updated Customer", customer.getName());
        assertEquals("old@example.com", customer.getEmail());

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "emailVerified"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "emailConsent"));

        verifyNoInteractions(contactSecurity);
    }

    // Test 08 - Customer record locking

    @Test
    void locksCustomerBeforeSavingUpdatedDetails() {

        prepareAuthorizedUpdate();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setName("Updated Customer");

        updateCustomer(request);

        var order = inOrder(customerRepository);

        order.verify(customerRepository)
                .lockById(CUSTOMER_ID);

        order.verify(customerRepository)
                .save(customer);

        verify(customerRepository, never())
                .findById(CUSTOMER_ID);
    }

    // Test 09 - Identity invalidation before email modification

    @Test
    void invalidatesIdentityBeforeChangingEmail() {

        prepareAuthorizedUpdate();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setEmail("new@example.com");

        doAnswer(invocation -> {

            assertEquals(
                    "old@example.com",
                    customer.getEmail()
            );

            assertEquals(true, ReflectionTestUtils.getField(
                    customer, "emailVerified"));

            return null;

        }).when(contactSecurity).invalidateBeforeEmailChange(
                customer,
                "new@example.com",
                actor
        );

        updateCustomer(request);

        var order = inOrder(
                customerRepository,
                contactSecurity
        );

        order.verify(customerRepository)
                .lockById(CUSTOMER_ID);

        order.verify(contactSecurity)
                .invalidateBeforeEmailChange(
                        customer,
                        "new@example.com",
                        actor
                );

        order.verify(customerRepository)
                .save(customer);

        assertEquals("new@example.com", customer.getEmail());
    }

    // Test 10 - Unauthenticated customer update

    @Test
    void rejectsCustomerUpdateWithoutAuthenticatedActor() {

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setEmail("new@example.com");

        assertThrows(
                AccessDeniedException.class,
                () -> customerService.updateCustomer(
                        CUSTOMER_ID,
                        request,
                        null
                )
        );

        verifyNoInteractions(
                customerRepository,
                contactSecurity
        );
    }

    // Test 11 - Unauthorized role

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "CASHIER", "ADMIN"})
    void rejectsCustomerUpdateByUnauthorizedRole(String role) {

        AccountPrincipal unauthorizedActor = new AccountPrincipal(
                2L, null, "synthetic.actor", Set.of(role), Set.of("customer:manage"));

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setEmail("new@example.com");

        assertThrows(
                AccessDeniedException.class,
                () -> customerService.updateCustomer(CUSTOMER_ID, request, unauthorizedActor)
        );

        verifyNoInteractions(
                customerRepository,
                contactSecurity
        );
    }

    // Test 12 - Missing customer management permission

    @Test
    void rejectsOwnerWithoutCustomerManagementPermission() {

        when(actor.accountId()).thenReturn(1L);
        when(actor.roles()).thenReturn(Set.of("OWNER"));
        when(actor.permissions()).thenReturn(Set.of());

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setEmail("new@example.com");

        assertThrows(
                AccessDeniedException.class,
                () -> updateCustomer(request)
        );

        verifyNoInteractions(
                customerRepository,
                contactSecurity
        );
    }

    // Test 13 - Identity invalidation failure

    @Test
    void stopsCustomerUpdateWhenIdentityInvalidationFails() {

        authorizeOwner();
        mockCustomerLock();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setEmail("new@example.com");
        request.setMobile("0712345678");

        doThrow(new IllegalStateException(
                "Identity invalidation failed"
        )).when(contactSecurity).invalidateBeforeEmailChange(
                customer,
                "new@example.com",
                actor
        );

        assertThrows(
                IllegalStateException.class,
                () -> updateCustomer(request)
        );

        assertEquals("old@example.com", customer.getEmail());
        assertEquals("0771234567", customer.getMobile());

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "emailVerified"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "emailConsent"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "mobileVerified"));

        assertEquals(true, ReflectionTestUtils.getField(
                customer, "smsConsent"));

        verify(customerRepository, never())
                .save(any(Customer.class));
    }

    // Test 14 - Both contact details changed

    @Test
    void resetsAllContactSecurityFlagsWhenBothContactsChange() {

        prepareAuthorizedUpdate();

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setMobile("0712345678");
        request.setEmail("new@example.com");

        updateCustomer(request);

        assertEquals("0712345678", customer.getMobile());
        assertEquals("new@example.com", customer.getEmail());

        assertEquals(false, ReflectionTestUtils.getField(
                customer, "mobileVerified"));

        assertEquals(false, ReflectionTestUtils.getField(
                customer, "smsConsent"));

        assertEquals(false, ReflectionTestUtils.getField(
                customer, "emailVerified"));

        assertEquals(false, ReflectionTestUtils.getField(
                customer, "emailConsent"));

        verify(contactSecurity).invalidateBeforeEmailChange(
                customer,
                "new@example.com",
                actor
        );
    }
}
