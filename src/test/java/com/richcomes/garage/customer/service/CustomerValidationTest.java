
package com.richcomes.garage.customer.service;

import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.CustomerContactSecurityService;
import com.richcomes.garage.auth.service.CustomerSuspensionSecurityService;
import com.richcomes.garage.customer.dto.CustomerCreateRequest;
import com.richcomes.garage.customer.dto.CustomerResponse;
import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.repository.CustomerRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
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
    private CustomerContactSecurityService customerContactSecurityService;
    @Mock
    private CustomerRepository customerRepository;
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
    void acceptsValidCustomerDetails() {

        CustomerCreateRequest request = validCreateRequest();
        request.setNic("123456789V");
        request.setOfficeNumber("0112345678");
        request.setCreditLimit(new BigDecimal("10000.50"));

        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void rejectsInvalidMobileNumber() {

        CustomerCreateRequest request = validCreateRequest();
        request.setMobile("0112345678");

        assertViolation(request, "mobile");
    }

    @Test
    void rejectsInvalidNicFormat() {

        CustomerCreateRequest request = validCreateRequest();
        request.setNic("12345");

        assertViolation(request, "nic");
    }

    @Test
    void rejectsInvalidOfficeNumber() {

        CustomerCreateRequest request = validCreateRequest();
        request.setOfficeNumber("1234567890");

        assertViolation(request, "officeNumber");
    }

    @Test
    void acceptsMobileOrLandlineAsOfficeNumber() {

        CustomerCreateRequest request = validCreateRequest();

        request.setOfficeNumber("0771234567");
        assertTrue(validator.validate(request).isEmpty());

        request.setOfficeNumber("0112345678");
        assertTrue(validator.validate(request).isEmpty());
    }

    @Test
    void rejectsInvalidEmail() {

        CustomerCreateRequest request = validCreateRequest();
        request.setEmail("not-an-email");

        assertViolation(request, "email");
    }

    @Test
    void rejectsNegativeCreditLimit() {

        CustomerCreateRequest request = validCreateRequest();
        request.setCreditLimit(new BigDecimal("-1.00"));

        assertViolation(request, "creditLimit");
    }

    @Test
    void rejectsCreditLimitWithMoreThanTwoDecimalPlaces() {

        CustomerCreateRequest request = validCreateRequest();
        request.setCreditLimit(new BigDecimal("100.123"));

        assertViolation(request, "creditLimit");
    }

    @Test
    void rejectsMissingRequiredFields() {

        CustomerCreateRequest request = validCreateRequest();

        request.setName(" ");
        request.setAddress(null);
        request.setMobile(null);

        assertViolation(request, "name");
        assertViolation(request, "address");
        assertViolation(request, "mobile");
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

        CustomerCreateRequest request = validCreateRequest();
        request.setNic("123456789v");

        when(customerRepository.existsByNic("123456789V"))
                .thenReturn(true);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> customerService.createCustomer(request)
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());

        verify(customerRepository, never())
                .save(any(Customer.class));
    }

    @Test
    void normalizesNicAndOptionalFieldsWhenCreatingCustomer() {

        CustomerCreateRequest request = validCreateRequest();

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

    @ParameterizedTest
    @CsvSource({"1, CUS-001", "10, CUS-010", "100, CUS-100", "1000, CUS-1000"})
    void createsCustomerWithOnlyRequiredFieldsAndDerivesCode(long id, String expectedCode) {

        CustomerCreateRequest request = validCreateRequest();

        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenAnswer(invocation -> {
                    Customer customer = invocation.getArgument(0);
                    assertTrue(validator.validate(customer).isEmpty());
                    assertNull(customer.getCustomerCode());
                    ReflectionTestUtils.setField(customer, "id", id);
                    return customer;
                });

        var response = customerService.createCustomer(request);

        assertEquals(id, response.getId());
        assertEquals(expectedCode, response.getCustomerCode());
        assertEquals(CustomerStatus.ACTIVE, response.getStatus());
        assertNull(response.getNic());

        verify(customerRepository, never())
                .existsByNic(any());
    }

    @Test
    void searchesByNameIgnoringCaseThroughExistingSearch() {
        when(customerRepository.findByNameContainingIgnoreCase("niMAL"))
                .thenReturn(List.of(existingCustomer(CustomerStatus.ACTIVE)));

        var matches = customerService.searchCustomers("  niMAL  ");

        assertEquals(1, matches.size());
        assertEquals("Nimal Perera", matches.getFirst().getName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0771234567", "1234"})
    void searchesByFullOrPartialMobile(String query) {
        when(customerRepository.findByNameContainingIgnoreCaseOrMobileContaining(query, query))
                .thenReturn(List.of(existingCustomer(CustomerStatus.ACTIVE)));

        var matches = customerService.searchCustomers(query);

        assertEquals(1, matches.size());
        assertEquals("0771234567", matches.getFirst().getMobile());
    }

    @Test
    void searchesByExactCustomerCodeIgnoringCase() {
        when(customerRepository.findById(10L))
                .thenReturn(Optional.of(existingCustomer(CustomerStatus.ACTIVE)));

        var matches = customerService.searchCustomers(" cus-010 ");

        assertEquals(1, matches.size());
        assertEquals("CUS-010", matches.getFirst().getCustomerCode());
    }

    @Test
    void rejectsCustomerCodeWithExtraLeadingZeroes() {
        when(customerRepository.findById(10L))
                .thenReturn(Optional.of(existingCustomer(CustomerStatus.ACTIVE)));

        assertTrue(customerService.searchCustomers("CUS-0010").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUS-", "CUS-01", "CUS-ABC", "CUS-000", "CUS-9223372036854775808"})
    void invalidCustomerCodeReturnsEmptyWithoutQueryingRepository(String query) {
        assertTrue(customerService.searchCustomers(query).isEmpty());

        verifyNoInteractions(customerRepository);
    }

    @Test
    void blankSearchQueryReturnsBadRequest() {
        var error = assertThrows(ResponseStatusException.class, () -> customerService.searchCustomers("  "));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(customerRepository);
    }

    @Test
    void suspendsCustomer() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        AccountPrincipal actor = ownerActor();
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));
        when(customerRepository.save(customer)).thenReturn(customer);
        doAnswer(invocation -> {
            assertEquals(CustomerStatus.ACTIVE, customer.getStatus());
            return null;
        }).when(suspensionSecurity).revokeForCustomerSuspension(customer, actor);

        var response = customerService.suspendCustomer(10L, actor);

        assertEquals(CustomerStatus.SUSPENDED, response.getStatus());
        var order = inOrder(customerRepository, suspensionSecurity, auditLogService);
        order.verify(customerRepository).lockById(10L);
        order.verify(suspensionSecurity).revokeForCustomerSuspension(customer, actor);
        order.verify(customerRepository).save(customer);
        order.verify(auditLogService).logEvent(actor.accountId(), "CUSTOMER_SUSPENDED", "CUSTOMER",
                10L, "ACTIVE", "SUSPENDED", "Customer suspended by authorized OWNER", null);
        verifyNoMoreInteractions(customerRepository, suspensionSecurity, auditLogService);
    }

    @Test
    void reactivatesCustomer() {
        Customer customer = existingCustomer(CustomerStatus.SUSPENDED);
        AccountPrincipal actor = ownerActor();
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));
        when(customerRepository.save(customer)).thenReturn(customer);
        doAnswer(invocation -> {
            assertEquals(CustomerStatus.SUSPENDED, customer.getStatus());
            return null;
        }).when(suspensionSecurity).revokeForCustomerReactivation(customer, actor);

        var response = customerService.activateCustomer(10L, actor);

        assertEquals(CustomerStatus.ACTIVE, response.getStatus());
        var order = inOrder(customerRepository, suspensionSecurity, auditLogService);
        order.verify(customerRepository).lockById(10L);
        order.verify(suspensionSecurity).revokeForCustomerReactivation(customer, actor);
        order.verify(customerRepository).save(customer);
        order.verify(auditLogService).logEvent(actor.accountId(), "CUSTOMER_ACTIVATED", "CUSTOMER",
                10L, "SUSPENDED", "ACTIVE", "Customer reactivated by authorized OWNER", null);
        verifyNoMoreInteractions(customerRepository, suspensionSecurity, auditLogService);
    }

    @ParameterizedTest
    @EnumSource(CustomerStatus.class)
    void repeatedStatusRequestOnlyLocksCustomer(CustomerStatus status) {
        Customer customer = existingCustomer(status);
        AccountPrincipal actor = ownerActor();
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));

        var response = status == CustomerStatus.SUSPENDED
                ? customerService.suspendCustomer(10L, actor)
                : customerService.activateCustomer(10L, actor);

        assertEquals(status, response.getStatus());
        verify(customerRepository).lockById(10L);
        verifyNoMoreInteractions(customerRepository, suspensionSecurity, auditLogService);
    }

    @Test
    void rejectsStatusRequestsFromCashierEvenWithManagePermission() {
        var cashier = new AccountPrincipal(2L, null, "test-cashier",
                Set.of("CASHIER"), Set.of("customer:manage"));

        assertThrows(AccessDeniedException.class, () -> customerService.suspendCustomer(10L, cashier));
        assertThrows(AccessDeniedException.class, () -> customerService.activateCustomer(10L, cashier));

        verifyNoInteractions(customerRepository, suspensionSecurity, auditLogService);
    }

    @Test
    void propagatesRevocationFailureBeforeChangingStatusOrWritingBusinessAudit() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        AccountPrincipal actor = ownerActor();
        var failure = new IllegalStateException("Security audit failed");
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));
        doThrow(failure).when(suspensionSecurity).revokeForCustomerSuspension(customer, actor);

        assertSame(failure,
                assertThrows(IllegalStateException.class, () -> customerService.suspendCustomer(10L, actor)));

        assertEquals(CustomerStatus.ACTIVE, customer.getStatus());
        verify(customerRepository).lockById(10L);
        verifyNoMoreInteractions(customerRepository);
        verifyNoInteractions(auditLogService);
    }

    @Test
    void trimsUpdatedNameAndClearsBlankOptionalOfficeNumber() {

        Customer customer = existingCustomer(CustomerStatus.ACTIVE);

        CustomerUpdateRequest request = new CustomerUpdateRequest();
        request.setName("  Updated Name  ");
        request.setOfficeNumber("");

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.saveAndFlush(customer))
                .thenReturn(customer);

        AccountPrincipal actor = new AccountPrincipal(
                1L,
                null,
                "test-owner",
                Set.of("OWNER"),
                Set.of("customer:manage")
        );

        var response = customerService.updateCustomer(10L, request, actor);

        assertEquals("Updated Name", response.getName());
        assertNull(response.getOfficeNumber());

        verify(customerRepository).saveAndFlush(customer);
    }

    @Test
    void addsUpdatesAndRemovesNic() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        customer.setNic(null);
        AccountPrincipal actor = ownerActor();
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));
        when(customerRepository.existsByNicAndIdNot("200000000V", 10L)).thenReturn(false);
        when(customerRepository.saveAndFlush(customer)).thenReturn(customer);

        CustomerUpdateRequest add = new CustomerUpdateRequest();
        add.setNic(" 200000000v ");
        customerService.updateCustomer(10L, add, actor);
        assertEquals("200000000V", customer.getNic());

        CustomerUpdateRequest remove = new CustomerUpdateRequest();
        remove.setNic(" ");
        customerService.updateCustomer(10L, remove, actor);
        assertNull(customer.getNic());
    }

    @Test
    void rejectsDuplicateNicOnUpdate() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        AccountPrincipal actor = ownerActor();
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));
        when(customerRepository.existsByNicAndIdNot("200000000V", 10L)).thenReturn(true);

        CustomerUpdateRequest request = new CustomerUpdateRequest();
        request.setNic("200000000V");
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> customerService.updateCustomer(10L, request, actor));
        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(customerRepository, never()).saveAndFlush(any(Customer.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"uk_customers_nic", "customers_nic_key", "uk_customer_nic",
            "customers_nic_unique", "customer_nic_unique"})
    void translatesConfirmedDuplicateNicOnCreate(String constraintName) {
        CustomerCreateRequest request = validCreateRequest();
        request.setNic("200000000V");
        var sqlError = new SQLException("Database detail with customer data", "23505");
        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenThrow(integrityViolation(sqlError, ConstraintKind.UNIQUE, constraintName));

        var error = assertThrows(ResponseStatusException.class, () -> customerService.createCustomer(request));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals("Customer with this NIC already exists", error.getReason());
        assertNull(error.getCause());
    }

    @Test
    void translatesConfirmedDuplicateNicOnUpdateWithChainedSqlState() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        CustomerUpdateRequest request = new CustomerUpdateRequest();
        request.setNic("200000000V");
        var sqlError = new SQLException("Batch failed");
        sqlError.setNextException(new SQLException("Unique violation", "23505"));
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));
        when(customerRepository.saveAndFlush(customer))
                .thenThrow(integrityViolation(sqlError, ConstraintKind.OTHER, "customers_nic_key"));

        var error = assertThrows(ResponseStatusException.class,
                () -> customerService.updateCustomer(10L, request, ownerActor()));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void acceptsExplicitUniqueConstraintKindWhenSqlStateIsUnavailable() {
        CustomerCreateRequest request = validCreateRequest();
        request.setNic("200000000V");
        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenThrow(integrityViolation(new SQLException("No SQLSTATE"),
                        ConstraintKind.UNIQUE, "uk_customers_nic"));

        var error = assertThrows(ResponseStatusException.class, () -> customerService.createCustomer(request));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @ParameterizedTest
    @CsvSource({
            "23505, UNIQUE, uk_customers_email",
            "23505, UNIQUE, archived_customers_nic_unique",
            "23505, UNIQUE, uk-customers-nic",
            "23505, UNIQUE, 'uk_customers_nic '",
            "23505, UNIQUE, ",
            "23503, FOREIGN_KEY, uk_customers_nic",
            "23514, CHECK, uk_customers_nic",
            "23502, NOT_NULL, uk_customers_nic",
            ", OTHER, uk_customers_nic"
    })
    void preservesUnrelatedOrUnconfirmedIntegrityViolation(String sqlState, ConstraintKind kind,
            String constraintName) {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        CustomerUpdateRequest request = new CustomerUpdateRequest();
        request.setNic("200000000V");
        var sqlError = new SQLException("duplicate key violates unique constraint uk_customers_nic", sqlState);
        var failure = integrityViolation(sqlError, kind, constraintName);
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));
        when(customerRepository.saveAndFlush(customer)).thenThrow(failure);

        assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                () -> customerService.updateCustomer(10L, request, ownerActor())));
    }

    @Test
    void ignoresDuplicateNicWordingWithoutConstraintMetadata() {
        CustomerCreateRequest request = validCreateRequest();
        request.setNic("200000000V");
        var failure = new DataIntegrityViolationException("duplicate key violates unique constraint uk_customers_nic",
                new SQLException("duplicate key violates unique constraint uk_customers_nic", "23505"));
        when(customerRepository.saveAndFlush(any(Customer.class))).thenThrow(failure);

        assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                () -> customerService.createCustomer(request)));
    }

    @Test
    void sameNicOnUpdateDoesNotConflict() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        AccountPrincipal actor = ownerActor();
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));
        when(customerRepository.saveAndFlush(customer)).thenReturn(customer);

        CustomerUpdateRequest request = new CustomerUpdateRequest();
        request.setNic(" 123456789v ");
        CustomerResponse response = customerService.updateCustomer(10L, request, actor);

        assertEquals("123456789V", response.getNic());
        verify(customerRepository, never()).existsByNicAndIdNot(any(), any());
    }

    @Test
    void omittedOptionalFieldsRemainUnchangedAndExplicitNullClearsThem() {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        customer.setOfficeNumber("0112345678");
        customer.setEmail("old@example.com");
        customer.setVatNumber("VAT-123");
        customer.setCreditLimit(new BigDecimal("100.00"));
        AccountPrincipal actor = ownerActor();
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));
        when(customerRepository.saveAndFlush(customer)).thenReturn(customer);

        customerService.updateCustomer(10L, new CustomerUpdateRequest(), actor);
        assertEquals("0112345678", customer.getOfficeNumber());
        assertEquals("old@example.com", customer.getEmail());
        assertEquals("VAT-123", customer.getVatNumber());
        assertEquals(new BigDecimal("100.00"), customer.getCreditLimit());

        CustomerUpdateRequest clear = new CustomerUpdateRequest();
        clear.setOfficeNumber(null);
        clear.setEmail(null);
        clear.setVatNumber(null);
        clear.setCreditLimit(null);
        customerService.updateCustomer(10L, clear, actor);

        assertNull(customer.getOfficeNumber());
        assertNull(customer.getEmail());
        assertNull(customer.getVatNumber());
        assertNull(customer.getCreditLimit());
    }

    @Test
    void normalizesMixedCaseAndWhitespaceEmailOnCreate() {
        CustomerCreateRequest request = validCreateRequest();
        request.setEmail("  Customer@Gmail.com  ");
        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CustomerResponse response = customerService.createCustomer(request);
        assertEquals("customer@gmail.com", response.getEmail());
    }

    @ParameterizedTest
    @CsvSource({"name", "address", "mobile"})
    void explicitNullAndBlankMandatoryFieldsAreRejected(String field) {
        Customer customer = existingCustomer(CustomerStatus.ACTIVE);
        CustomerUpdateRequest request = new CustomerUpdateRequest();
        if ("name".equals(field)) {
            request.setName(" ");
        } else if ("address".equals(field)) {
            request.setAddress(null);
        } else {
            request.setMobile(" ");
        }
        when(customerRepository.lockById(10L)).thenReturn(Optional.of(customer));

        assertThrows(ResponseStatusException.class,
                () -> customerService.updateCustomer(10L, request, ownerActor()));
        verify(customerRepository, never()).saveAndFlush(any(Customer.class));
    }

    @Test
    void paginatedSearchUsesDatabasePaginationStatusAndSorting() {
        PageImpl<Customer> repositoryPage =
                new PageImpl<>(List.of(existingCustomer(CustomerStatus.ACTIVE)));
        when(customerRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(repositoryPage);

        var page = customerService.searchCustomers("  Alex  ", "ACTIVE", 1, 25);

        assertEquals(1, page.getContent().size());
        verify(customerRepository).findAll(any(Specification.class), argThat(pageable ->
                pageable.getPageNumber() == 1
                        && pageable.getPageSize() == 25
                        && pageable.getSort().getOrderFor("createdAt").isDescending()
                        && pageable.getSort().getOrderFor("id").isDescending()));
    }

    @Test
    void paginatedSearchRejectsInvalidPageAndStatus() {
        assertThrows(ResponseStatusException.class,
                () -> customerService.searchCustomers("", "ALL", -1, 25));
        assertThrows(ResponseStatusException.class,
                () -> customerService.searchCustomers("", "ALL", 0, 101));
        assertThrows(ResponseStatusException.class,
                () -> customerService.searchCustomers("", "UNKNOWN", 0, 25));
        verifyNoInteractions(customerRepository);
    }

    private static DataIntegrityViolationException integrityViolation(
            SQLException sqlError, ConstraintKind kind, String constraintName) {
        return new DataIntegrityViolationException("Integrity violation",
                new ConstraintViolationException("Write failed", sqlError, kind, constraintName));
    }

    private AccountPrincipal ownerActor() {
        return new AccountPrincipal(
                1L,
                null,
                "test-owner",
                Set.of("OWNER"),
                Set.of("customer:manage")
        );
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

    private static CustomerCreateRequest validCreateRequest() {

        CustomerCreateRequest request = new CustomerCreateRequest();

        request.setName("Nimal Perera");
        request.setAddress("10 Main Street");
        request.setMobile("0771234567");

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

        customer.setName("Nimal Perera");
        customer.setNic("123456789V");
        customer.setAddress("10 Main Street");
        customer.setMobile("0771234567");
        customer.setStatus(status);

        return customer;
    }
}
