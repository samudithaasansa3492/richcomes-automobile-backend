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
import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.employee.entity.EmployeePosition;
import com.richcomes.garage.service.controller.ServiceJobController;
import com.richcomes.garage.service.controller.ServiceJobPartController;
import com.richcomes.garage.service.dto.ServiceJobPartDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.service.ServiceJobPartService;
import com.richcomes.garage.service.service.ServiceJobService;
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
 * Characterizes the current route/authority boundary using signed JWTs and
 * real job and part controllers. All service/repository dependencies are mocks.
 * Passing tests do NOT approve stock mutations, pricing or lifecycle rules.
 * No Boot auto-configuration, database, provider, or external connection.
 */
@SpringJUnitWebConfig(JobStockAuthorizationTest.Config.class)
class JobStockAuthorizationTest {
    @Autowired WebApplicationContext context;
    @Autowired UserAccountRepository accounts;
    @Autowired AccessTokenService tokens;
    @Autowired ServiceJobPartService parts;
    @Autowired ServiceJobService jobs;
    MockMvc mvc;
    UserAccount account;
    Role cashierRole;
    String token;

    @BeforeEach
    void setup() {
        reset(accounts, parts, jobs);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var employee = new Employee();
        employee.setPosition(EmployeePosition.CASHIER);
        ReflectionTestUtils.setField(employee, "id", UUID.fromString("00000000-0000-0000-0000-000000000007"));
        cashierRole = new Role("CASHIER", "Synthetic cashier");
        account = new UserAccount(employee, "test.cashier", "unused-synthetic-hash");
        ReflectionTestUtils.setField(account, "id", 42L);
        account.assignRole(cashierRole);
        account.enable();
        when(accounts.findOneById(42L)).thenReturn(Optional.of(account));
        token = tokens.issue(42L, account.getCredentialVersion()).accessToken();
    }

    private MockHttpServletRequestBuilder issuePart() {
        return post("/api/service-job-parts").contentType(MediaType.APPLICATION_JSON)
                .content("{\"serviceJobId\":7,\"partId\":8,\"storeLocationId\":9,\"quantity\":1}");
    }

    private MockHttpServletRequestBuilder completeJob() {
        return patch("/api/service-jobs/7/status").param("status", "COMPLETED");
    }

    private MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + token);
    }

    private Permission grant(String code) {
        var permission = new Permission(code, "Synthetic direct permission");
        account.grantDirectPermission(permission);
        return permission;
    }

    @Test
    void anonymousCannotReachStockOrCompletionServices() throws Exception {
        mvc.perform(issuePart()).andExpect(status().isUnauthorized());
        mvc.perform(completeJob()).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/service-job-parts/8")).andExpect(status().isUnauthorized());
        verifyNoInteractions(parts, jobs);
    }

    @Test
    void cashierWithoutDirectGrantCannotUseJobMutationsEvenWithRoleGrant() throws Exception {
        for (String code : List.of("service:create", "service:update", "service:delete")) {
            cashierRole.grantPermission(new Permission(code, "Accidental role grant"));
        }
        mvc.perform(bearer(issuePart())).andExpect(status().isForbidden());
        mvc.perform(bearer(completeJob())).andExpect(status().isForbidden());
        mvc.perform(bearer(delete("/api/service-job-parts/8"))).andExpect(status().isForbidden());
        verifyNoInteractions(parts, jobs);
    }

    @Test
    void readGrantCannotMutateStockOrCompleteJob() throws Exception {
        grant("service:read");
        when(parts.getPartsByJobId(7L)).thenReturn(List.of());
        mvc.perform(bearer(get("/api/service-job-parts/job/7"))).andExpect(status().isOk());
        mvc.perform(bearer(issuePart())).andExpect(status().isForbidden());
        mvc.perform(bearer(completeJob())).andExpect(status().isForbidden());
        verify(parts).getPartsByJobId(7L);
        verifyNoMoreInteractions(parts);
        verifyNoInteractions(jobs);
    }

    @Test
    void currentCreateGrantReachesPartControllerWithoutStockAdjustAuthority() throws Exception {
        // Characterization of existing policy, not an approval of this boundary.
        // Member01/03/04 must decide whether stock issuing needs a distinct authority.
        var permission = grant("service:create");
        when(parts.addJobPart(any(ServiceJobPartDTO.class))).thenReturn(new ServiceJobPartDTO());
        mvc.perform(bearer(issuePart())).andExpect(status().isOk());
        verify(parts).addJobPart(argThat(dto -> Long.valueOf(7L).equals(dto.getServiceJobId())
                && Long.valueOf(8L).equals(dto.getPartId())));
        mvc.perform(bearer(post("/api/inventory/stock-transactions")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))).andExpect(status().isForbidden());
        mvc.perform(bearer(completeJob())).andExpect(status().isForbidden());
        account.revokeDirectPermission(permission);
        mvc.perform(bearer(issuePart())).andExpect(status().isForbidden());
        verifyNoMoreInteractions(parts);
        verifyNoInteractions(jobs);
    }

    @Test
    void currentUpdateGrantReachesCompletionControllerButNotPartCreation() throws Exception {
        // A controller call is not successful workshop completion.
        var permission = grant("service:update");
        mvc.perform(bearer(completeJob())).andExpect(status().isOk());
        verify(jobs).updateJobStatus(7L, ServiceJob.JobStatus.COMPLETED);
        mvc.perform(bearer(issuePart())).andExpect(status().isForbidden());
        account.revokeDirectPermission(permission);
        mvc.perform(bearer(completeJob())).andExpect(status().isForbidden());
        verifyNoMoreInteractions(jobs);
        verifyNoInteractions(parts);
    }

    @Test
    void cashierCannotRemovePartsOrDeleteJobsWithLegacyDeleteGrant() throws Exception {
        grant("service:create");
        grant("service:update");
        grant("service:delete");
        mvc.perform(bearer(delete("/api/service-job-parts/8"))).andExpect(status().isForbidden());
        mvc.perform(bearer(delete("/api/service-jobs/7"))).andExpect(status().isForbidden());
        verifyNoInteractions(parts, jobs);
    }

    @Test
    void technicalAdminCannotUseJobStockRoutesDespiteAccidentalRoleGrants() throws Exception {
        var role = new Role("ADMIN", "Synthetic technical identity");
        for (String code : List.of("service:read", "service:create", "service:update", "service:delete")) {
            role.grantPermission(new Permission(code, "Accidental grant"));
        }
        var technical = UserAccount.technical("test.technical", "unused-synthetic-hash", role);
        ReflectionTestUtils.setField(technical, "id", 42L);
        technical.enable();
        when(accounts.findOneById(42L)).thenReturn(Optional.of(technical));
        token = tokens.issue(42L, technical.getCredentialVersion()).accessToken();
        mvc.perform(bearer(get("/api/service-job-parts/job/7"))).andExpect(status().isForbidden());
        mvc.perform(bearer(issuePart())).andExpect(status().isForbidden());
        mvc.perform(bearer(completeJob())).andExpect(status().isForbidden());
        mvc.perform(bearer(delete("/api/service-job-parts/8"))).andExpect(status().isForbidden());
        verifyNoInteractions(parts, jobs);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorHandlers.class, AccountJwtAuthenticationConverter.class,
            AccessTokenService.class, ServiceJobController.class, ServiceJobPartController.class})
    static class Config {
        @Bean UserAccountRepository accounts() { return mock(UserAccountRepository.class); }
        @Bean ServiceJobPartService parts() { return mock(ServiceJobPartService.class); }
        @Bean ServiceJobService jobs() { return mock(ServiceJobService.class); }
        @Bean Clock authClock() { return Clock.fixed(JwtTokenTest.NOW, ZoneOffset.UTC); }
        @Bean JwtSettings jwtSettings() { return new JwtSettings("https://test.invalid", "richcomes-api", null, null); }
        @Bean KeyPair jwtSigningKeys() throws Exception { return JwtTokenTest.newKeys(); }
        @Bean JwtEncoder jwtEncoder(KeyPair keys) { return new JwtConfig().jwtEncoder(keys); }
        @Bean JwtDecoder jwtDecoder(KeyPair keys, JwtSettings settings, Clock clock) {
            return new JwtConfig().jwtDecoder(keys, settings, clock);
        }
    }
}
