
package com.richcomes.garage.customer.service;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.CustomerContactSecurityService;
import com.richcomes.garage.customer.dto.CustomerCreateRequest;
import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.customer.repository.CustomerRepository;
import com.richcomes.garage.auth.service.CustomerSuspensionSecurityService;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import com.richcomes.garage.audit.service.AuditLogService;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import java.util.UUID;
import java.math.BigDecimal;
import org.springframework.security.access.AccessDeniedException;
import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerValidationTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private CustomerContactSecurityService contactSecurity;

    @Mock
    private CustomerSuspensionSecurityService suspensionSecurity;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private CustomerService customerService;

    @BeforeAll
    static void setUpValidation() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidation() {
        validatorFactory.close();
    }

    @Test
    void acceptsValidPersonalCustomerDetails() {

        CustomerCreateRequest request = validPersonalRequest();
        request.setOfficeNumber("0112345678");
        request.setCreditLimit(new BigDecimal("10000.50"));

        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void rejectsInvalidMobileNumber() {

        CustomerCreateRequest request = validPersonalRequest();
        request.setMobile("0112345678");

        assertViolation(request, "mobile");
    }

    @Test
    void rejectsInvalidNicFormat() {

        CustomerCreateRequest request = validPersonalRequest();
        request.setNic("12345");

        assertViolation(request, "nic");
    }

    @Test
    void rejectsInvalidOfficeNumber() {

        CustomerCreateRequest request = validPersonalRequest();
        request.setOfficeNumber("1234567890");

        assertViolation(request, "officeNumber");
    }

    @Test
    void acceptsMobileOrLandlineAsOfficeNumber() {

        CustomerCreateRequest request = validPersonalRequest();

        request.setOfficeNumber("0771234567");
        assertTrue(validator.validate(request).isEmpty());

        request.setOfficeNumber("0112345678");
        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void rejectsInvalidEmail() {

        CustomerCreateRequest request = validPersonalRequest();
        request.setEmail("not-an-email");

        assertViolation(request, "email");
    }

    @Test
    void rejectsNegativeCreditLimit() {

        CustomerCreateRequest request = validPersonalRequest();
        request.setCreditLimit(new BigDecimal("-1.00"));

        assertViolation(request, "creditLimit");
    }

    @Test
    void rejectsCreditLimitWithMoreThanTwoDecimalPlaces() {

        CustomerCreateRequest request = validPersonalRequest();
        request.setCreditLimit(new BigDecimal("100.123"));

        assertViolation(request, "creditLimit");
    }

    @Test
    void rejectsMissingRequiredFields() {

        CustomerCreateRequest request = validPersonalRequest();

        request.setName(" ");
        request.setAddress(null);
        request.setCity("");

        assertViolation(request, "name");
        assertViolation(request, "address");
        assertViolation(request, "city");
    }

    @Test
    void customerLinkedOwnerCannotSuspendCustomer() {

        AccountPrincipal actor = new AccountPrincipal(
                52L,                      // Account ID
                null,                     // Employee ID (UUID)
                "customer.owner",         // Username
                Set.of("OWNER"),          // Roles
                Set.of("customer:manage"),// Permissions
                15L                       // Customer ID (Long)
        );

        assertThrows(
                AccessDeniedException.class,
                () -> customerService.suspendCustomer(10L, actor)
        );

        verifyNoInteractions(customerRepository);
        verifyNoInteractions(suspensionSecurity);
        verifyNoInteractions(auditLogService);
    }

    @Test
    void rejectsInvalidUpdateRequestFields() {

        CustomerUpdateRequest request = new CustomerUpdateRequest();

        request.setMobile("0112345678");
        request.setEmail("invalid-email");
        request.setCreditLimit(new BigDecimal("-10.00"));

        assertViolation(request, "mobile");
        assertViolation(request, "email");
        assertViolation(request, "creditLimit");
    }

    @Test
    void rejectsDuplicateNic() {

        CustomerCreateRequest request = validPersonalRequest();

        when(customerRepository.existsByNic("123456789V"))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> customerService.createCustomer(request)
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(customerRepository, never())
                .save(any(Customer.class));

        verify(customerRepository, never())
                .saveAndFlush(any(Customer.class));
    }

    @Test
    void requiresNicForPersonalCustomer() {

        CustomerCreateRequest request = validPersonalRequest();
        request.setNic(null);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> customerService.createCustomer(request)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());

        verify(customerRepository, never())
                .save(any(Customer.class));

        verify(customerRepository, never())
                .saveAndFlush(any(Customer.class));
    }

    @Test
    void normalizesNicAndOptionalFieldsWhenCreatingCustomer() {

        CustomerCreateRequest request = validPersonalRequest();

        request.setNic("123456789v");
        request.setName("  Nimal Perera  ");
        request.setOfficeNumber("");
        request.setEmail("");

        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = customerService.createCustomer(request);

        assertEquals("123456789V", response.getNic());
        assertEquals("Nimal Perera", response.getName());
        assertNull(response.getOfficeNumber());
        assertNull(response.getEmail());
        assertEquals(CustomerStatus.ACTIVE, response.getStatus());

        verify(customerRepository)
                .existsByNic("123456789V");
    }

    @Test
    void companyCustomerDoesNotStoreNic() {

        CustomerCreateRequest request = validPersonalRequest();
        request.setCustomerType(CustomerType.COMPANY);

        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = customerService.createCustomer(request);

        assertEquals(
                CustomerType.COMPANY,
                response.getCustomerType()
        );

        assertNull(response.getNic());

        verify(customerRepository, never())
                .existsByNic(any());
    }

    @Test
    void companyCustomerCanBeCreatedWithoutNic() {

        CustomerCreateRequest request = validPersonalRequest();

        request.setCustomerType(CustomerType.COMPANY);
        request.setNic(null);

        assertTrue(validator.validate(request).isEmpty());

        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = customerService.createCustomer(request);

        assertEquals(
                CustomerType.COMPANY,
                response.getCustomerType()
        );

        assertNull(response.getNic());
        assertEquals(CustomerStatus.ACTIVE, response.getStatus());

        verify(customerRepository, never())
                .existsByNic(any());

        verify(customerRepository)
                .saveAndFlush(any(Customer.class));
    }

    @Test
    void returnsConflictWhenDatabaseRejectsDuplicateNic() {

        CustomerCreateRequest request = validPersonalRequest();

        when(customerRepository.existsByNic("123456789V"))
                .thenReturn(false);

        ConstraintViolationException cause =
                new ConstraintViolationException(
                        "Duplicate NIC",
                        new SQLException(
                                "Unique violation",
                                "23505"
                        ),
                        "customers_nic_key"
                );

        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenThrow(
                        new DataIntegrityViolationException(
                                "Database constraint violation",
                                cause
                        )
                );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> customerService.createCustomer(request)
        );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(customerRepository)
                .existsByNic("123456789V");

        verify(customerRepository)
                .saveAndFlush(any(Customer.class));
    }

    @Test
    void propagatesUnrelatedDatabaseConstraintViolation() {

        CustomerCreateRequest request = validPersonalRequest();

        when(customerRepository.existsByNic("123456789V"))
                .thenReturn(false);

        ConstraintViolationException cause =
                new ConstraintViolationException(
                        "Check constraint violation",
                        new SQLException(
                                "Check violation",
                                "23514"
                        ),
                        "chk_customer_mobile_format"
                );

        DataIntegrityViolationException databaseException =
                new DataIntegrityViolationException(
                        "Database constraint violation",
                        cause
                );

        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenThrow(databaseException);

        DataIntegrityViolationException exception = assertThrows(
                DataIntegrityViolationException.class,
                () -> customerService.createCustomer(request)
        );

        assertSame(databaseException, exception);
    }
    @Test
    void alreadySuspendedCustomerDoesNotRevokeOrAuditAgain() {

        // 1. Customer is already suspended
        Customer customer = existingCustomer(CustomerStatus.SUSPENDED);

        // 2. Authenticated OWNER
        AccountPrincipal actor = new AccountPrincipal(
                51L,
                null,
                "owner.one",
                Set.of("OWNER"),
                Set.of("customer:manage")
        );

        // 3. Mock customer lock
        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        // 4. Call suspend method again
        var response = customerService.suspendCustomer(10L, actor);

        // 5. Status remains suspended
        assertEquals(
                CustomerStatus.SUSPENDED,
                response.getStatus()
        );

        // 6. No additional JWT revocation
        verifyNoInteractions(suspensionSecurity);

        // 7. No duplicate audit
        verifyNoInteractions(auditLogService);

        // 8. No unnecessary database save
        verify(customerRepository, never())
                .save(any(Customer.class));

        // 9. Customer lock happens only once
        verify(customerRepository, times(1))
                .lockById(10L);
    }

    @Test
    void unauthorizedActorCannotSuspendCustomer() {

        // 1. Actor does not have OWNER role
        AccountPrincipal actor = new AccountPrincipal(
                52L,
                null,
                "staff.one",
                Set.of("STAFF"),
                Set.of("customer:manage")
        );

        // 2. Attempt customer suspension
        assertThrows(
                AccessDeniedException.class,
                () -> customerService.suspendCustomer(10L, actor)
        );

        // 3. Customer repository must not be accessed
        verifyNoInteractions(customerRepository);

        // 4. JWT revocation must not happen
        verifyNoInteractions(suspensionSecurity);

        // 5. Business audit must not happen
        verifyNoInteractions(auditLogService);
    }

    @Test
    void suspendsCustomer() {

        Customer customer = existingCustomer(CustomerStatus.ACTIVE);

        AccountPrincipal actor = new AccountPrincipal(
                51L,
                null,
                "owner.one",
                Set.of("OWNER"),
                Set.of("customer:manage")
        );

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.save(customer))
                .thenReturn(customer);

        var response = customerService.suspendCustomer(10L, actor);

        assertEquals(
                CustomerStatus.SUSPENDED,
                response.getStatus()
        );

        var order = inOrder(
                customerRepository,
                suspensionSecurity,
                auditLogService
        );

        order.verify(customerRepository).lockById(10L);

        order.verify(suspensionSecurity)
                .revokeForCustomerSuspension(customer, actor);

        order.verify(customerRepository).save(customer);

        order.verify(auditLogService).logEvent(
                eq(51L),
                eq("CUSTOMER_SUSPENDED"),
                eq("CUSTOMER"),
                eq(10L),
                eq("ACTIVE"),
                eq("SUSPENDED"),
                anyString(),
                isNull()
        );

        verify(auditLogService, times(1)).logEvent(
                eq(51L),
                eq("CUSTOMER_SUSPENDED"),
                eq("CUSTOMER"),
                eq(10L),
                eq("ACTIVE"),
                eq("SUSPENDED"),
                anyString(),
                isNull()
        );
    }

    @Test
    void suspensionStopsWhenJwtRevocationFails() {

        // 1. Existing ACTIVE customer
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);

        // 2. Authorized OWNER
        AccountPrincipal actor = new AccountPrincipal(
                51L,
                null,
                "owner.one",
                Set.of("OWNER"),
                Set.of("customer:manage")
        );

        // 3. Mock customer lock
        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        // 4. Simulate JWT revocation failure
        doThrow(new IllegalStateException("JWT revocation failed"))
                .when(suspensionSecurity)
                .revokeForCustomerSuspension(customer, actor);

        // 5. Verify failure propagates
        assertThrows(
                IllegalStateException.class,
                () -> customerService.suspendCustomer(10L, actor)
        );

        // 6. Customer status must remain ACTIVE
        assertEquals(
                CustomerStatus.ACTIVE,
                customer.getStatus()
        );

        // 7. Customer must not be saved
        verify(customerRepository, never())
                .save(any(Customer.class));

        // 8. Business audit must not be created
        verifyNoInteractions(auditLogService);
    }

    @Test
    void suspendsCustomerWithoutLoginAccount() {

        // 1. ACTIVE customer
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);

        // 2. Authorized OWNER
        AccountPrincipal actor = new AccountPrincipal(
                51L,
                null,
                "owner.one",
                Set.of("OWNER"),
                Set.of("customer:manage")
        );

        // 3. Mock locked customer
        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        // 4. Mock customer save
        when(customerRepository.save(customer))
                .thenReturn(customer);

        // 5. Execute suspension
        var response = customerService.suspendCustomer(10L, actor);

        // 6. Verify customer status
        assertEquals(
                CustomerStatus.SUSPENDED,
                response.getStatus()
        );

        // 7. Verify operation order
        var order = inOrder(
                customerRepository,
                suspensionSecurity,
                auditLogService
        );

        order.verify(customerRepository).lockById(10L);

        order.verify(suspensionSecurity)
                .revokeForCustomerSuspension(customer, actor);

        order.verify(customerRepository).save(customer);

        order.verify(auditLogService).logEvent(
                eq(51L),
                eq("CUSTOMER_SUSPENDED"),
                eq("CUSTOMER"),
                eq(10L),
                eq("ACTIVE"),
                eq("SUSPENDED"),
                anyString(),
                isNull()
        );
    }

    @Test
    void reactivatesCustomer() {

        Customer customer = existingCustomer(CustomerStatus.SUSPENDED);

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.save(customer))
                .thenReturn(customer);

        var response = customerService.activateCustomer(10L);

        assertEquals(
                CustomerStatus.ACTIVE,
                response.getStatus()
        );

        var repositoryOrder = inOrder(customerRepository);
        repositoryOrder.verify(customerRepository).lockById(10L);
        repositoryOrder.verify(customerRepository).save(customer);
    }

    @Test
    void trimsUpdatedNameAndClearsBlankOptionalOfficeNumber() {

        Customer customer = existingCustomer(CustomerStatus.ACTIVE);

        CustomerUpdateRequest request = new CustomerUpdateRequest();
        request.setName("  Updated Name  ");
        request.setOfficeNumber("");

        // Mock authenticated OWNER.
        AccountPrincipal actor = mock(AccountPrincipal.class);

        when(actor.accountId()).thenReturn(1L);
        when(actor.roles()).thenReturn(Set.of("OWNER"));
        when(actor.permissions())
                .thenReturn(Set.of("customer:manage"));

        // Retrieve the locked customer.
        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.save(customer))
                .thenReturn(customer);

        // Updated method signature with authenticated actor.
        var response = customerService.updateCustomer(
                10L,
                request,
                actor
        );

        assertEquals("Updated Name", response.getName());
        assertNull(response.getOfficeNumber());

        verify(customerRepository).lockById(10L);
        verify(customerRepository).save(customer);

        // No email change, so identity invalidation is not required.
        verifyNoInteractions(contactSecurity);
    }

    private static void assertViolation(
            Object request,
            String property) {

        assertTrue(
                validator.validate(request)
                        .stream()
                        .anyMatch(v ->
                                property.equals(
                                        v.getPropertyPath().toString()
                                )
                        ),
                "Expected validation error for: " + property
        );
    }

    private static CustomerCreateRequest validPersonalRequest() {

        CustomerCreateRequest request = new CustomerCreateRequest();

        request.setCustomerType(CustomerType.PERSONAL);
        request.setName("Nimal Perera");
        request.setNic("123456789V");
        request.setAddress("10 Main Street");
        request.setMobile("0771234567");
        request.setCity("Colombo");
        request.setEmail("nimal@example.com");

        return request;
    }

    private static Customer existingCustomer(
            CustomerStatus status) {

        Customer customer = new Customer();

        ReflectionTestUtils.setField(
                customer,
                "id",
                10L
        );

        customer.setCustomerType(CustomerType.PERSONAL);
        customer.setName("Nimal Perera");
        customer.setNic("123456789V");
        customer.setAddress("10 Main Street");
        customer.setMobile("0771234567");
        customer.setCity("Colombo");
        customer.setStatus(status);

        return customer;
    }
}
