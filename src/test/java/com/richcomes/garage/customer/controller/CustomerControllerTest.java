package com.richcomes.garage.customer.controller;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.customer.dto.CustomerResponse;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.service.CustomerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import com.richcomes.garage.auth.config.SecurityConfig;
import com.richcomes.garage.auth.security.AccountJwtAuthenticationConverter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Controller-only tests: security policies are tested separately in SecurityFlowTest.
// Exclude the production JWT filter, which requires a full JPA account repository.
@WebMvcTest(value = CustomerController.class,
    excludeFilters = @ComponentScan.Filter(
        type = FilterType.ASSIGNABLE_TYPE,
        classes = {SecurityConfig.class, AccountJwtAuthenticationConverter.class}))
@AutoConfigureMockMvc(addFilters = false)
class CustomerControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerService customerService;

    @Test
    void createCustomerWithOnlyRequiredFieldsReturnsCreatedCustomer() throws Exception {
        when(customerService.createCustomer(org.mockito.ArgumentMatchers.any()))
                .thenReturn(customer(1L, CustomerStatus.ACTIVE));

        mockMvc.perform(post("/api/v1/customers")
                        .contentType("application/json")
                        .content("""
                                {
                                  "name": "Alex Customer",
                                  "address": "10 Main Street",
                                  "mobile": "0771234567"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.customerCode").value("CUS-001"))
                .andExpect(jsonPath("$.name").value("Alex Customer"))
                .andExpect(jsonPath("$.customerType").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.city").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void createCustomerRejectsInvalidRequest() throws Exception {
        mockMvc.perform(post("/api/v1/customers")
                        .contentType("application/json")
                        .content("""
                                {
                                  "name": "",
                                  "nic": "invalid",
                                  "address": "",
                                  "mobile": "",
                                  "email": "not-an-email"
                                }
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(customerService);
    }

    @Test
    void getAllCustomersReturnsCustomerList() throws Exception {
        when(customerService.getAllCustomers())
                .thenReturn(List.of(customer(1L, CustomerStatus.ACTIVE)));

        mockMvc.perform(get("/api/v1/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("Alex Customer"));
    }

    @Test
    void getCustomerByIdReturnsCustomer() throws Exception {
        when(customerService.getCustomerById(1L))
                .thenReturn(customer(1L, CustomerStatus.ACTIVE));

        mockMvc.perform(get("/api/v1/customers/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void getCustomerByNicReturnsCustomer() throws Exception {
        CustomerResponse response = customer(1L, CustomerStatus.ACTIVE);
        response.setNic("123456789V");
        when(customerService.getCustomerByNic("123456789V"))
                .thenReturn(response);

        mockMvc.perform(get("/api/v1/customers/nic/123456789V"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nic").value("123456789V"));
    }

    @Test
    void searchCustomersByNameReturnsMatches() throws Exception {
        when(customerService.searchCustomersByName("Alex"))
                .thenReturn(List.of(customer(1L, CustomerStatus.ACTIVE)));

        mockMvc.perform(get("/api/v1/customers/search").param("name", "Alex"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Alex Customer"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Alex", "0771234567", "CUS-001"})
    void searchCustomersByQueryReturnsMatches(String query) throws Exception {
        when(customerService.searchCustomers(query))
                .thenReturn(List.of(customer(1L, CustomerStatus.ACTIVE)));

        mockMvc.perform(get("/api/v1/customers/search").param("query", query))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].customerCode").value("CUS-001"));
    }

    @Test
    void searchCustomersWithoutMatchesReturnsEmptyArray() throws Exception {
        when(customerService.searchCustomers("CUS-999")).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/customers/search").param("query", "CUS-999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void searchCustomersWithoutParametersReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/customers/search"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(customerService);
    }

    @Test
    void updateCustomerReturnsUpdatedCustomer() throws Exception {
        when(customerService.updateCustomer(
                org.mockito.ArgumentMatchers.eq(1L),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()))
                .thenReturn(customer(1L, CustomerStatus.ACTIVE));

        mockMvc.perform(put("/api/v1/customers/1")
                        .contentType("application/json")
                        .content("""
                                {
                                  "name": "Alex Customer",
                                  "email": "alex@example.com"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void updateCustomerRejectsInvalidRequest() throws Exception {
        mockMvc.perform(put("/api/v1/customers/1")
                        .contentType("application/json")
                        .content("""
                                {
                                  "email": "not-an-email"
                                }
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(customerService);
    }

    @Test
    void paginatedCustomerSearchReturnsPageMetadata() throws Exception {
        PageImpl<CustomerResponse> page =
                new PageImpl<>(List.of(customer(1L, CustomerStatus.ACTIVE)));
        when(customerService.searchCustomers("Alex", "ACTIVE", 0, 25))
                .thenReturn(page);

        mockMvc.perform(get("/api/v1/customers/search/page")
                        .param("query", "Alex")
                        .param("status", "ACTIVE")
                        .param("page", "0")
                        .param("size", "25"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].customerCode").value("CUS-001"))
                .andExpect(jsonPath("$.pageable").exists())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void updateCustomerAcceptsNicAndOptionalNullClearing() throws Exception {
        when(customerService.updateCustomer(
                org.mockito.ArgumentMatchers.eq(1L),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any()))
                .thenReturn(customer(1L, CustomerStatus.ACTIVE));

        mockMvc.perform(put("/api/v1/customers/1")
                        .contentType("application/json")
                        .content("""
                                {
                                  "nic": null,
                                  "officeNumber": null,
                                  "email": null,
                                  "vatNumber": null,
                                  "creditLimit": null
                                }
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void suspendCustomerReturnsSuspendedCustomer() throws Exception {
        AccountPrincipal actor = authenticateOwner();
        when(customerService.suspendCustomer(1L, actor))
                .thenReturn(customer(1L, CustomerStatus.SUSPENDED));

        mockMvc.perform(patch("/api/v1/customers/1/suspend"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        verify(customerService).suspendCustomer(1L, actor);
    }

    @Test
    void activateCustomerReturnsActiveCustomer() throws Exception {
        AccountPrincipal actor = authenticateOwner();
        when(customerService.activateCustomer(1L, actor))
                .thenReturn(customer(1L, CustomerStatus.ACTIVE));

        mockMvc.perform(patch("/api/v1/customers/1/activate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        verify(customerService).activateCustomer(1L, actor);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private static AccountPrincipal authenticateOwner() {
        var actor = new AccountPrincipal(7L, null, "test-owner", Set.of("OWNER"), Set.of("customer:manage"));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                actor, null, List.of(new SimpleGrantedAuthority("customer:manage"))));
        return actor;
    }

    private CustomerResponse customer(Long id, CustomerStatus status) {
        CustomerResponse response = new CustomerResponse();
        response.setId(id);
        response.setCustomerCode("CUS-001");
        response.setName("Alex Customer");
        response.setStatus(status);
        return response;
    }
}
