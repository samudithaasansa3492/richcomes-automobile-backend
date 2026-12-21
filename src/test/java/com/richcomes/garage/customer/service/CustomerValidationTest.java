
package com.richcomes.garage.customer.service;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.CustomerContactSecurityService;
import com.richcomes.garage.auth.service.CustomerSuspensionSecurityService;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.customer.dto.CustomerCreateRequest;
import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.customer.repository.CustomerRepository;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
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
                52L,
                null,
                "customer.owner",
                Set.of("OWNER"),
                Set.of("customer:manage"),
                15L
        );

        assertThrows(
                AccessDeniedException.class,
                () -> customerService.suspendCustomer(10L, actor)
        );

        verifyNoInteractions(
                customerRepository,
                suspensionSecurity,
                auditLogService
        );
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

        verify(customerRepository, never()).save(any(Customer.class));
        verify(customerRepository, never()).saveAndFlush(any(Customer.class));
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
        verify(customerRepository, never()).save(any(Customer.class));
        verify(customerRepository, never()).saveAndFlush(any(Customer.class));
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

        verify(customerRepository).existsByNic("123456789V");
    }

    @Test
    void companyCustomerDoesNotStoreNic() {
        CustomerCreateRequest request = validPersonalRequest();
        request.setCustomerType(CustomerType.COMPANY);

        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = customerService.createCustomer(request);

        assertEquals(CustomerType.COMPANY, response.getCustomerType());
        assertNull(response.getNic());
        verify(customerRepository, never()).existsByNic(any());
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

        assertEquals(CustomerType.COMPANY, response.getCustomerType());
        assertNull(response.getNic());
        assertEquals(CustomerStatus.ACTIVE, response.getStatus());

        verify(customerRepository, never()).existsByNic(any());
        verify(customerRepository).saveAndFlush(any(Customer.class));
    }

    @Test
    void returnsConflictWhenDatabaseRejectsDuplicateNic() {
        CustomerCreateRequest request = validPersonalRequest();

        when(customerRepository.existsByNic("123456789V"))
                .thenReturn(false);

        ConstraintViolationException cause =
                new ConstraintViolationException(
                        "Duplicate NIC",
                        new SQLException("Unique violation", "23505"),
                        "customers_nic_key"
                );

        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "Database constraint violation",
                        cause
                ));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> customerService.createCustomer(request)
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(customerRepository).existsByNic("123456789V");
        verify(customerRepository).saveAndFlush(any(Customer.class));
    }

    @Test
    void propagatesUnrelatedDatabaseConstraintViolation() {
        CustomerCreateRequest request = validPersonalRequest();

        when(customerRepository.existsByNic("123456789V"))
                .thenReturn(false);

        ConstraintViolationException cause =
                new ConstraintViolationException(
                        "Check constraint violation",
                        new SQLException("Check violation", "23514"),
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
        Customer customer = existingCustomer(CustomerStatus.SUSPENDED);
        AccountPrincipal actor = ownerActor();

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        var response = customerService.suspendCustomer(10L, actor);

        assertEquals(CustomerStatus.SUSPENDED, response.getStatus());

        verifyNoInteractions(suspensionSecurity, auditLogService);
        verify(customerRepository, never()).save(any(Customer.class));
        verify(customerRepository).lockById(10L);
    }

    @Test
    void unauthorizedActorCannotSuspendCustomer() {
        AccountPrincipal actor = new AccountPrincipal(
                52L,
                null,
                "staff.one",
                Set.of("STAFF"),
                Set.of("customer:manage")
        );

        assertThrows(
                AccessDeniedException.class,
                () -> customerService.suspendCustomer(10L, actor)
        );

        verifyNoInteractions(
                customerRepository,
                suspensionSecurity,
                auditLogService
        );
    }

    @Test
    void suspendsCustomer() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        AccountPrincipal actor = ownerActor();

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.save(customer))
                .thenReturn(customer);

        var response = customerService.suspendCustomer(10L, actor);

        assertEquals(CustomerStatus.SUSPENDED, response.getStatus());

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
    void suspensionStopsWhenJwtRevocationFails() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        AccountPrincipal actor = ownerActor();

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        doThrow(new IllegalStateException("JWT revocation failed"))
                .when(suspensionSecurity)
                .revokeForCustomerSuspension(customer, actor);

        assertThrows(
                IllegalStateException.class,
                () -> customerService.suspendCustomer(10L, actor)
        );

        assertEquals(CustomerStatus.ACTIVE, customer.getStatus());

        verify(customerRepository, never()).save(any(Customer.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void suspendsCustomerWithoutLoginAccount() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        AccountPrincipal actor = ownerActor();

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.save(customer))
                .thenReturn(customer);

        var response = customerService.suspendCustomer(10L, actor);

        assertEquals(CustomerStatus.SUSPENDED, response.getStatus());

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

    // C01 CUSTOMER REACTIVATION TESTS

    @Test
    void reactivatesCustomer() {
        Customer customer = existingCustomer(CustomerStatus.SUSPENDED);
        AccountPrincipal actor = ownerActor();

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.save(customer))
                .thenReturn(customer);

        var response = customerService.activateCustomer(10L, actor);

        assertEquals(CustomerStatus.ACTIVE, response.getStatus());

        var order = inOrder(
                customerRepository,
                suspensionSecurity,
                auditLogService
        );

        order.verify(customerRepository).lockById(10L);

        order.verify(suspensionSecurity)
                .revokeForCustomerReactivation(customer, actor);

        order.verify(customerRepository).save(customer);

        order.verify(auditLogService).logEvent(
                eq(51L),
                eq("CUSTOMER_ACTIVATED"),
                eq("CUSTOMER"),
                eq(10L),
                eq("SUSPENDED"),
                eq("ACTIVE"),
                anyString(),
                isNull()
        );
    }

    @Test
    void alreadyActiveCustomerDoesNotRevokeOrAuditAgain() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        AccountPrincipal actor = ownerActor();

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        var response = customerService.activateCustomer(10L, actor);

        assertEquals(CustomerStatus.ACTIVE, response.getStatus());

        verify(suspensionSecurity)
                .revokeForCustomerReactivation(customer, actor);

        verify(customerRepository, never()).save(any(Customer.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void unauthorizedActorCannotReactivateCustomer() {
        AccountPrincipal actor = new AccountPrincipal(
                52L,
                null,
                "staff.one",
                Set.of("CASHIER"),
                Set.of("customer:manage")
        );

        assertThrows(
                AccessDeniedException.class,
                () -> customerService.activateCustomer(10L, actor)
        );

        verifyNoInteractions(
                customerRepository,
                suspensionSecurity,
                auditLogService
        );
    }

    @Test
    void reactivationStopsWhenCredentialRevocationFails() {
        Customer customer = existingCustomer(CustomerStatus.SUSPENDED);
        AccountPrincipal actor = ownerActor();

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        doThrow(new IllegalStateException("Credential revocation failed"))
                .when(suspensionSecurity)
                .revokeForCustomerReactivation(customer, actor);

        assertThrows(
                IllegalStateException.class,
                () -> customerService.activateCustomer(10L, actor)
        );

        assertEquals(CustomerStatus.SUSPENDED, customer.getStatus());

        verify(customerRepository, never()).save(any(Customer.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void customerLinkedOwnerCannotReactivateCustomer() {
        AccountPrincipal actor = new AccountPrincipal(
                52L,
                null,
                "customer.owner",
                Set.of("OWNER"),
                Set.of("customer:manage"),
                15L
        );

        assertThrows(
                AccessDeniedException.class,
                () -> customerService.activateCustomer(10L, actor)
        );

        verifyNoInteractions(
                customerRepository,
                suspensionSecurity,
                auditLogService
        );
    }

    @Test
    void mixedOwnerAdminCannotReactivateCustomer() {
        AccountPrincipal actor = new AccountPrincipal(
                52L,
                null,
                "mixed.owner",
                Set.of("OWNER", "ADMIN"),
                Set.of("customer:manage")
        );

        assertThrows(
                AccessDeniedException.class,
                () -> customerService.activateCustomer(10L, actor)
        );

        verifyNoInteractions(
                customerRepository,
                suspensionSecurity,
                auditLogService
        );
    }

    @Test
    void trimsUpdatedNameAndClearsBlankOptionalOfficeNumber() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);

        CustomerUpdateRequest request = new CustomerUpdateRequest();
        request.setName("  Updated Name  ");
        request.setOfficeNumber("");

        AccountPrincipal actor = mock(AccountPrincipal.class);

        when(actor.accountId()).thenReturn(1L);
        when(actor.roles()).thenReturn(Set.of("OWNER"));
        when(actor.permissions()).thenReturn(Set.of("customer:manage"));

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.save(customer))
                .thenReturn(customer);

        var response = customerService.updateCustomer(
                10L,
                request,
                actor
        );

        assertEquals("Updated Name", response.getName());
        assertNull(response.getOfficeNumber());

        verify(customerRepository).lockById(10L);
        verify(customerRepository).save(customer);
        verifyNoInteractions(contactSecurity);
    }

    private static AccountPrincipal ownerActor() {
        return new AccountPrincipal(
                51L,
                null,
                "owner.one",
                Set.of("OWNER"),
                Set.of("customer:manage")
        );
    }

    private static void assertViolation(Object request, String property) {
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

    private static Customer existingCustomer(CustomerStatus status) {
        Customer customer = new Customer();

        ReflectionTestUtils.setField(customer, "id", 10L);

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
