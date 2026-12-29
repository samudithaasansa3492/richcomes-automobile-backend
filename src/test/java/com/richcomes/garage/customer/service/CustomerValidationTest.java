
package com.richcomes.garage.customer.service;

import com.richcomes.garage.customer.dto.CustomerCreateRequest;
import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.repository.CustomerRepository;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.CustomerContactSecurityService;
import java.util.Set;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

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

        when(customerRepository.save(any(Customer.class)))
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

        when(customerRepository.save(any(Customer.class)))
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

        when(customerRepository.findById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.save(customer))
                .thenReturn(customer);

        var response = customerService.suspendCustomer(10L);

        assertEquals(
                CustomerStatus.SUSPENDED,
                response.getStatus()
        );

        verify(customerRepository).save(customer);
    }

    @Test
    void reactivatesCustomer() {

        Customer customer = existingCustomer(CustomerStatus.SUSPENDED);

        when(customerRepository.findById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.save(customer))
                .thenReturn(customer);

        var response = customerService.activateCustomer(10L);

        assertEquals(
                CustomerStatus.ACTIVE,
                response.getStatus()
        );

        verify(customerRepository).save(customer);
    }

    @Test
    void trimsUpdatedNameAndClearsBlankOptionalOfficeNumber() {

        Customer customer = existingCustomer(CustomerStatus.ACTIVE);

        CustomerUpdateRequest request = new CustomerUpdateRequest();
        request.setName("  Updated Name  ");
        request.setOfficeNumber("");

        when(customerRepository.lockById(10L))
                .thenReturn(Optional.of(customer));

        when(customerRepository.save(customer))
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

        verify(customerRepository).save(customer);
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
