package com.richcomes.garage.auth;

import com.richcomes.garage.auth.config.JwtConfig;
import com.richcomes.garage.auth.config.JwtSettings;
import com.richcomes.garage.auth.config.SecurityConfig;
import com.richcomes.garage.auth.entity.Permission;
import com.richcomes.garage.auth.entity.Role;
import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.repository.UserAccountRepository;
import com.richcomes.garage.auth.security.AccountJwtAuthenticationConverter;
import com.richcomes.garage.auth.security.SecurityErrorHandlers;
import com.richcomes.garage.auth.service.AccessTokenService;
import com.richcomes.garage.billing.controller.*;
import com.richcomes.garage.billing.dto.InvoiceResponse;
import com.richcomes.garage.billing.service.*;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.employee.entity.EmployeePosition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.math.BigDecimal;
import java.security.KeyPair;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Validation-only characterization of the unchanged production security filter.
 * Real signed tokens and real controllers; service and account repository mocks.
 * Does not authorize new billing routes or certify financial persistence.
 */
@SpringJUnitWebConfig(BillingAuthorizationBoundaryTest.Config.class)
class BillingAuthorizationBoundaryTest {
    static final String BASE="/api/v1/billing";
    static final List<String> CODES=List.of("billing:calculate","billing:read",
            "billing:create","billing:issue","billing:cancel","payment:create","payment:read");
    @Autowired WebApplicationContext context;
    @Autowired UserAccountRepository accounts;
    @Autowired AccessTokenService tokens;
    @Autowired InvoiceCalculationService calculation;
    @Autowired InvoiceService invoices;
    @Autowired PaymentService payments;
    MockMvc mvc;
    UserAccount account;
    String token;

    @BeforeEach
    void setup() {
        reset(accounts, calculation, invoices, payments);
        mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private Role role(String code) {
        var role=new Role(code,"Synthetic role");
        CODES.forEach(p -> role.grantPermission(new Permission(p,"Synthetic role grant")));
        return role;
    }

    private void sign(UserAccount a) {
        account=a;
        ReflectionTestUtils.setField(a,"id",42L);
        a.enable();
        when(accounts.findOneById(42L)).thenReturn(Optional.of(a));
        token=tokens.issue(42L,a.getCredentialVersion()).accessToken();
    }

    private void staff(String roleCode) {
        var employee=new Employee();
        employee.setPosition(EmployeePosition.CASHIER);
        ReflectionTestUtils.setField(employee,"id",UUID.fromString("00000000-0000-0000-0000-000000000007"));
        var a=new UserAccount(employee,"test.billing","synthetic-hash");
        a.assignRole(role(roleCode));
        sign(a);
    }

    private MockHttpServletRequestBuilder calculate() {
        return post(BASE+"/calculate").contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"itemType\":\"LABOUR\",\"description\":\"Synthetic\",\"quantity\":1,\"unitPrice\":100}]}");
    }

    private MockHttpServletRequestBuilder detail() { return get(BASE+"/invoices/7"); }

    private List<MockHttpServletRequestBuilder> gated() {
        return List.of(get(BASE+"/invoices"),
                post(BASE+"/invoices/drafts").contentType(MediaType.APPLICATION_JSON).content("{\"serviceJobId\":7}"),
                post(BASE+"/invoices/7/issue"),
                post(BASE+"/invoices/7/cancel"),
                post(BASE+"/invoices/7/payments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100,\"paymentMethod\":\"CASH\"}"),
                get(BASE+"/invoices/7/payments"),
                get(BASE+"/invoices/7/payments/summary"),
                post(BASE+"/invoices/7/refund"),delete(BASE+"/invoices/7"));
    }

    private MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder r) {
        return r.header("Authorization","Bearer "+token);
    }

    private void denyGated() throws Exception {
        for (var request:gated()) mvc.perform(bearer(request)).andExpect(status().isForbidden());
    }

    private void denyAll() throws Exception {
        mvc.perform(bearer(calculate())).andExpect(status().isForbidden());
        mvc.perform(bearer(detail())).andExpect(status().isForbidden());
        denyGated();
        verifyNoInteractions(calculation,invoices,payments);
    }

    @Test void anonymousCannotReachBilling() throws Exception {
        mvc.perform(calculate()).andExpect(status().isUnauthorized());
        mvc.perform(detail()).andExpect(status().isUnauthorized());
        for(var request:gated()) mvc.perform(request).andExpect(status().isUnauthorized());
        verifyNoInteractions(calculation,invoices,payments);
    }

    @Test void ownerCanOnlyReachExistingCalculationAndDetailRoutes() throws Exception {
        staff("OWNER");
        when(calculation.calculateSubtotal(anyList())).thenReturn(new BigDecimal("100.00"));
        when(invoices.getById(7L)).thenReturn(new InvoiceResponse());
        mvc.perform(bearer(calculate())).andExpect(status().isOk());
        mvc.perform(bearer(detail())).andExpect(status().isOk());
        denyGated();
        verify(calculation).calculateSubtotal(anyList());
        verify(invoices).getById(7L);
        verifyNoMoreInteractions(calculation,invoices,payments);
    }

    @Test void cashierRoleGrantsAloneDoNotAuthorizeBilling() throws Exception {
        staff("CASHIER");
        denyAll();
    }

    @Test void cashierDirectCalculationOnlyAndImmediateRevocation() throws Exception {
        staff("CASHIER");
        CODES.forEach(p -> account.grantDirectPermission(new Permission(p,"Synthetic direct grant")));
        when(calculation.calculateSubtotal(anyList())).thenReturn(new BigDecimal("100.00"));
        mvc.perform(bearer(calculate())).andExpect(status().isOk());
        mvc.perform(bearer(detail())).andExpect(status().isForbidden());
        denyGated();
        account.revokeDirectPermission(new Permission("billing:calculate","Revoke"));
        mvc.perform(bearer(calculate())).andExpect(status().isForbidden());
        verify(calculation).calculateSubtotal(anyList());
        verifyNoMoreInteractions(calculation,invoices,payments);
    }

    @Test void technicalAdminCannotReachBillingWithAccidentalGrants() throws Exception {
        sign(UserAccount.technical("test.technical","synthetic-hash",role("ADMIN")));
        denyAll();
    }

    @Test void mixedOwnerAdminFailsClosed() throws Exception {
        staff("OWNER");
        account.assignRole(role("ADMIN"));
        denyAll();
    }

    @Test void staleOwnerTokenCannotReachBilling() throws Exception {
        staff("OWNER");
        account.revokeTokens();
        mvc.perform(bearer(calculate())).andExpect(status().isUnauthorized());
        mvc.perform(bearer(detail())).andExpect(status().isUnauthorized());
        for(var request:gated()) mvc.perform(bearer(request)).andExpect(status().isUnauthorized());
        verifyNoInteractions(calculation,invoices,payments);
    }

    @Test void verifiedCustomerCannotReachBillingEvenWithAccidentalGrants() throws Exception {
        var customer=mock(Customer.class);
        when(customer.getStatus()).thenReturn(CustomerStatus.ACTIVE);
        when(customer.getEmail()).thenReturn("synthetic@example.invalid");
        when(customer.getId()).thenReturn(99L);
        var a=UserAccount.customer(customer,"test.customer","synthetic-hash",role("CUSTOMER"));
        a.recordCustomerIdentityProof(1L,"TEST_1234","synthetic@example.invalid",JwtTokenTest.NOW);
        a.setCustomerInitialPassword("synthetic-chosen-hash",JwtTokenTest.NOW);
        sign(a);
        denyAll();
    }

    @Configuration(proxyBeanMethods=false)
    @EnableWebMvc
    @Import({SecurityConfig.class,SecurityErrorHandlers.class,AccountJwtAuthenticationConverter.class,
            AccessTokenService.class,InvoiceCalculationController.class,InvoiceController.class,PaymentController.class})
    static class Config {
        @Bean UserAccountRepository accounts(){return mock(UserAccountRepository.class);}
        @Bean InvoiceCalculationService calculation(){return mock(InvoiceCalculationService.class);}
        @Bean InvoiceService invoices(){return mock(InvoiceService.class);}
        @Bean PaymentService payments(){return mock(PaymentService.class);}
        @Bean Clock authClock(){return Clock.fixed(JwtTokenTest.NOW,ZoneOffset.UTC);}
        @Bean JwtSettings jwtSettings(){return new JwtSettings("https://test.invalid","richcomes-api",null,null);}
        @Bean KeyPair jwtSigningKeys() throws Exception {return JwtTokenTest.newKeys();}
        @Bean JwtEncoder jwtEncoder(KeyPair keys){return new JwtConfig().jwtEncoder(keys);}
        @Bean JwtDecoder jwtDecoder(KeyPair keys,JwtSettings settings,Clock clock){
            return new JwtConfig().jwtDecoder(keys,settings,clock);
        }
    }
}
