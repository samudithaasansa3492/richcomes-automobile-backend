package com.richcomes.garage.customer.controller;

import com.richcomes.garage.auth.config.JwtConfig;
import com.richcomes.garage.auth.config.SecurityConfig;
import com.richcomes.garage.auth.entity.Permission;
import com.richcomes.garage.auth.entity.Role;
import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.repository.UserAccountRepository;
import com.richcomes.garage.auth.security.AccountJwtAuthenticationConverter;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.security.SecurityErrorHandlers;
import com.richcomes.garage.auth.service.AccessTokenService;
import com.richcomes.garage.customer.dto.CustomerResponse;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.employee.entity.EmployeePosition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(value = CustomerController.class, properties = {
        "JWT_PUBLIC_KEY_PEM_BASE64=", "JWT_PRIVATE_KEY_PEM_BASE64="
})
@ActiveProfiles("test")
@Import({SecurityConfig.class, JwtConfig.class, AccountJwtAuthenticationConverter.class,
        SecurityErrorHandlers.class, AccessTokenService.class})
class CustomerControllerTest {

    private static final AccountPrincipal OWNER = new AccountPrincipal(
            51L,
            UUID.fromString("00000000-0000-0000-0000-000000000051"),
            "owner.one",
            Set.of("OWNER"),
            Set.of("customer:read", "customer:register", "customer:manage")
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccessTokenService tokens;

    @MockitoBean
    private CustomerService customerService;

    @MockitoBean
    private UserAccountRepository accounts;

    private String ownerBearer;

    @BeforeEach
    void authenticateOwner() {
        var employee = new Employee();
        ReflectionTestUtils.setField(employee, "id", OWNER.employeeId());
        employee.setPosition(EmployeePosition.OWNER);
        var account = new UserAccount(employee, OWNER.username(), "synthetic-hash");
        ReflectionTestUtils.setField(account, "id", OWNER.accountId());
        var ownerRole = new Role("OWNER", "Owner");
        OWNER.permissions().forEach(permission -> ownerRole.grantPermission(new Permission(permission, permission)));
        account.assignRole(ownerRole);
        account.enable();
        when(accounts.findOneById(OWNER.accountId())).thenReturn(Optional.of(account));
        ownerBearer = "Bearer " + tokens.issue(account.getId(), account.getCredentialVersion()).accessToken();
    }

    @Test
    void createCustomerReturnsCreatedCustomer() throws Exception {
        when(customerService.createCustomer(any()))
                .thenReturn(customer(1L, CustomerStatus.ACTIVE));

        performAsOwner(post("/api/v1/customers")
                        .contentType("application/json")
                        .content("""
                                {
                                  "customerType": "PERSONAL",
                                  "name": "Alex Customer",
                                  "nic": "123456789V",
                                  "address": "10 Main Street",
                                  "mobile": "0771234567",
                                  "email": "alex@example.com",
                                  "city": "Colombo"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Alex Customer"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void createCustomerRejectsInvalidRequest() throws Exception {
        performAsOwner(post("/api/v1/customers")
                        .contentType("application/json")
                        .content("""
                                {
                                  "customerType": "PERSONAL",
                                  "name": "",
                                  "nic": "invalid",
                                  "address": "",
                                  "mobile": "",
                                  "email": "not-an-email",
                                  "city": ""
                                }
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(customerService);
    }

    @Test
    void getAllCustomersReturnsCustomerList() throws Exception {
        when(customerService.getAllCustomers())
                .thenReturn(List.of(customer(1L, CustomerStatus.ACTIVE)));

        performAsOwner(get("/api/v1/customers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("Alex Customer"));
    }

    @Test
    void getCustomerByIdReturnsCustomer() throws Exception {
        when(customerService.getCustomerById(1L))
                .thenReturn(customer(1L, CustomerStatus.ACTIVE));

        performAsOwner(get("/api/v1/customers/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    void getCustomerByNicReturnsCustomer() throws Exception {
        when(customerService.getCustomerByNic("123456789V"))
                .thenReturn(customer(1L, CustomerStatus.ACTIVE));

        performAsOwner(get("/api/v1/customers/nic/123456789V"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nic").value("123456789V"));
    }

    @Test
    void searchCustomersByNameReturnsMatches() throws Exception {
        when(customerService.searchCustomersByName("Alex"))
                .thenReturn(List.of(customer(1L, CustomerStatus.ACTIVE)));

        performAsOwner(get("/api/v1/customers/search").param("name", "Alex"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Alex Customer"));
    }

    @Test
    void updateCustomerReturnsUpdatedCustomer() throws Exception {
        when(customerService.updateCustomer(
                eq(1L),
                any(),
                any()))
                .thenReturn(customer(1L, CustomerStatus.ACTIVE));

        performAsOwner(put("/api/v1/customers/1")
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
        performAsOwner(put("/api/v1/customers/1")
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
    void suspendCustomerReturnsSuspendedCustomer() {

        AccountPrincipal actor = new AccountPrincipal(
                51L,
                null,
                "owner.one",
                Set.of("OWNER"),
                Set.of("customer:manage")
        );

        when(customerService.suspendCustomer(1L, actor))
                .thenReturn(customer(1L, CustomerStatus.SUSPENDED));

        CustomerController controller =
                new CustomerController(customerService);

        var response = controller.suspendCustomer(1L, actor);

        assertEquals(200, response.getStatusCode().value());

        assertEquals(
                CustomerStatus.SUSPENDED,
                response.getBody().getStatus()
        );

        verify(customerService).suspendCustomer(1L, actor);
    }


    @Test
    void activateCustomerReturnsActiveCustomer() throws Exception {
        when(customerService.activateCustomer(1L, OWNER))
                .thenReturn(customer(1L, CustomerStatus.ACTIVE));

        performAsOwner(patch("/api/v1/customers/1/activate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        verify(customerService).activateCustomer(1L, OWNER);
    }

    private ResultActions performAsOwner(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, ownerBearer));
    }

    private CustomerResponse customer(Long id, CustomerStatus status) {
        CustomerResponse response = new CustomerResponse();
        response.setId(id);
        response.setCustomerType(CustomerType.PERSONAL);
        response.setName("Alex Customer");
        response.setNic("123456789V");
        response.setStatus(status);
        return response;
    }
}
