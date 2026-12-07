package com.richcomes.garage.auth;

import com.richcomes.garage.appointment.controller.AppointmentController;
import com.richcomes.garage.appointment.controller.CustomerAppointmentController;
import com.richcomes.garage.appointment.dto.AppointmentResponse;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.service.AppointmentService;
import com.richcomes.garage.auth.config.JwtConfig;
import com.richcomes.garage.auth.config.JwtSettings;
import com.richcomes.garage.auth.config.SecurityConfig;
import com.richcomes.garage.auth.controller.AuthController;
import com.richcomes.garage.auth.controller.AuthExceptionHandler;
import com.richcomes.garage.auth.entity.Permission;
import com.richcomes.garage.auth.entity.Role;
import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.repository.UserAccountRepository;
import com.richcomes.garage.auth.security.AccountJwtAuthenticationConverter;
import com.richcomes.garage.auth.security.SecurityErrorHandlers;
import com.richcomes.garage.auth.service.AccessTokenService;
import com.richcomes.garage.auth.service.AuthenticationService;
import com.richcomes.garage.customer.controller.CustomerController;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.history.service.ServiceHistoryService;
import com.richcomes.garage.vehicle.controller.CustomerVehicleController;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.repository.VehicleRepository;
import com.richcomes.garage.vehicle.service.CustomerVehicleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.security.KeyPair;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.LocalDate;
import com.richcomes.garage.vehicle.service.VehicleService;
import com.richcomes.garage.vehicle.controller.VehicleController;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real filter chain, JWT signing/verification and auth controller; repositories are mocks. */
@SpringJUnitWebConfig(SecurityFlowTest.TestConfig.class)
class SecurityFlowTest {
    @Autowired private WebApplicationContext context;
    @Autowired private UserAccountRepository accounts;
    @Autowired private PasswordEncoder passwords;
    @Autowired private AccessTokenService tokens;
    @Autowired private JwtEncoder encoder;
    @Autowired private JwtSettings settings;
    @Autowired private com.richcomes.garage.auth.service.UserAccountService accountService;
    @Autowired private com.richcomes.garage.auth.recovery.RecoveryService recovery;
    @Autowired private com.richcomes.garage.auth.service.CustomerAccountService customerAccountService;
    @Autowired private com.richcomes.garage.auth.service.CustomerRegistrationDelegationService customerDelegations;
    @Autowired private com.richcomes.garage.auth.service.CashierPermissionService cashierPermissions;
    @Autowired private com.richcomes.garage.customer.repository.CustomerRepository customerRepository;
    @Autowired private VehicleRepository vehicles;
    @Autowired private CustomerService customerService;
    @Autowired private AppointmentService appointmentService;
    private MockMvc mvc;
    private UserAccount account;
    private Employee employee;
    private Role role;
    private String token;
    private static final String NOT_COMPLETED_REASON = "Customer did not arrive";
    private static final String PASSWORD = "correct horse battery staple";
    private static final String LOGIN_JSON = "{\"username\":\"cashier.one\",\"password\":\"" + PASSWORD + "\"}";

    @BeforeEach
    void setUp() {
        reset(accounts, accountService, recovery, customerAccountService, customerDelegations,
                customerRepository, cashierPermissions, vehicles, customerService, appointmentService);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        employee = new Employee();
        ReflectionTestUtils.setField(employee, "id", UUID.fromString("00000000-0000-0000-0000-000000000001"));
        role = new Role("CASHIER", "Cashier");
        role.grantPermission(new Permission("employee:read", "Read employees"));
        account = new UserAccount(employee, "cashier.one", passwords.encode(PASSWORD));
        ReflectionTestUtils.setField(account, "id", 42L);
        account.assignRole(role);
        account.enable();
        when(accounts.findByUsername("cashier.one")).thenReturn(Optional.of(account));
        when(accounts.findOneById(42L)).thenReturn(Optional.of(account));
        token = tokens.issue(42L).accessToken();
    }

    @Test
    void recoveredCredentialsRejectOldTokensAndAcceptNewVersion() throws Exception {
        account.resetPasswordHash(passwords.encode("replacement synthetic password"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
        String fresh = tokens.issue(42L, account.getCredentialVersion()).accessToken();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + fresh)).andExpect(status().isOk());
    }

    @Test
    void independentAdminCanRequestRecoveryButCannotReadBusinessData() throws Exception {
        var admin = new Role("ADMIN", "Technical support");
        admin.grantPermission(new Permission("account:read", "Accidental grant"));
        var developer = UserAccount.technical("developer.one", passwords.encode(PASSWORD), admin);
        developer.enable();
        ReflectionTestUtils.setField(developer, "id", 42L);
        when(accounts.findOneById(42L)).thenReturn(Optional.of(developer));
        mvc.perform(post("/api/technical/recovery/request").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"client.owner\"}"))
                .andExpect(status().isAccepted()).andExpect(content().string(""))
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(recovery).request("client.owner", 42L);
        mvc.perform(get("/api/accounts").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/employees").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").isEmpty());
    }

    @Test
    void businessRoleCannotAcquireTechnicalAuthorityThroughPermissionGrant() throws Exception {
        role.grantPermission(new Permission("technical:recovery", "Accidental grant"));
        mvc.perform(post("/api/technical/recovery/request").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"client.owner\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(recovery);
    }

    @Test
    void recoveryRequestIsGenericAndEnrollmentRequiresAuthentication() throws Exception {
        mvc.perform(post("/api/auth/recovery/request").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"absent.user\"}"))
                .andExpect(status().isAccepted()).andExpect(content().string(""));
        doThrow(new com.richcomes.garage.auth.recovery.RecoveryFailure()).when(recovery).request("absent.user", null);
        mvc.perform(post("/api/auth/recovery/request").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"absent.user\"}"))
                .andExpect(status().isAccepted()).andExpect(content().string(""));
        mvc.perform(post("/api/auth/recovery/email").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void technicianCannotLoginOrUseAnExistingToken() throws Exception {
        employee.setPosition(com.richcomes.garage.employee.entity.EmployeePosition.TECHNICIAN);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_JSON))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void developerCannotInheritBusinessAccessEvenWithOwnerAndBusinessGrants() throws Exception {
        var admin = new Role("ADMIN", "Developer");
        admin.grantPermission(new Permission("account:manage", "Manage accounts"));
        account.assignRole(admin);
        account.assignRole(new Role("OWNER", "Owner"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permissions").isEmpty());
        mvc.perform(get("/api/employees").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/accounts").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/accounts/43/roles").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"roleCodes\":[\"OWNER\"]}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(accountService);
    }

    @Test
    void legacyTechnicianRoleCannotAuthenticateEvenOnCashierEmployee() throws Exception {
        account.assignRole(new Role("TECHNICIAN", "Legacy"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginIsPublicAndReturnsBearerTokenWithoutSession() throws Exception {
        var result = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isString())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        assertNull(result.getRequest().getSession(false));
    }

    @Test
    void wrongPasswordReturnsGeneric401() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"cashier.one\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void malformedLoginRequestReturnsSafe400() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"secret\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid login request"));
    }

    @Test
    void missingAndMalformedBearerTokensReturn401() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void meReturnsSafeCurrentIdentity() throws Exception {
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accountId").value(42))
                .andExpect(jsonPath("$.username").value("cashier.one"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void accidentalCashierEmployeeAndAccountGrantsRemainDeniedEvenWithOldJwt() throws Exception {
        // Old migrations do not grant these to CASHIER, but a later accidental
        // role-wide grant must NEVER create a staff-administrator bypass.
        role.grantPermission(new Permission("employee:create", "Unsafe staff grant"));
        role.grantPermission(new Permission("employee:update", "Unsafe staff grant"));
        role.grantPermission(new Permission("employee:deactivate", "Unsafe staff grant"));
        role.grantPermission(new Permission("account:read", "Unsafe account grant"));
        role.grantPermission(new Permission("account:create", "Unsafe account grant"));
        role.grantPermission(new Permission("account:manage", "Unsafe account grant"));
        // A malformed direct grant must not bypass the OWNER-only boundary either.
        account.grantDirectPermission(new Permission("account:manage", "Unapproved direct grant"));
        for (var request : java.util.List.of(
                get("/api/employees"), post("/api/employees"),
                put("/api/employees/5"), patch("/api/employees/5/deactivate"),
                get("/api/accounts"), post("/api/accounts"),
                put("/api/accounts/5/roles"), patch("/api/accounts/5/disable"),
                patch("/api/accounts/5/enable"))) {
            mvc.perform(request.header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions").isEmpty());
        verifyNoInteractions(accountService);
    }

    @Test
    void employeeReadRequiresReadPermission() throws Exception {
        // The OWNER owns administrative privileges; CASHIER never inherits them.
        account.assignRole(new Role("OWNER", "Owner"));
        mvc.perform(get("/api/employees").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        role.revokePermission(new Permission("employee:read", "Read"));
        mvc.perform(get("/api/employees").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void eachEmployeeMutationRequiresItsSpecificPermission() throws Exception {
        // The OWNER owns administrative privileges; CASHIER never inherits them.
        account.assignRole(new Role("OWNER", "Owner"));
        mvc.perform(post("/api/employees").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        role.grantPermission(new Permission("employee:create", "Create"));
        mvc.perform(post("/api/employees").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mvc.perform(put("/api/employees/42").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        role.grantPermission(new Permission("employee:update", "Update"));
        mvc.perform(put("/api/employees/42").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mvc.perform(patch("/api/employees/42/deactivate").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        role.grantPermission(new Permission("employee:deactivate", "Deactivate"));
        mvc.perform(patch("/api/employees/42/deactivate").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void unmappedEndpointsAndMethodsAreDeniedEvenForOwnerRole() throws Exception {
        account.assignRole(new Role("OWNER", "Owner"));
        for (String path : new String[]{"/api/customers", "/health", "/swagger-ui/index.html"}) {
            mvc.perform(get(path).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        }
        mvc.perform(delete("/api/employees/42").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
    }

    @Test
    void tokenPermissionClaimsCannotOverrideDatabasePermissions() throws Exception {
        var claims = org.springframework.security.oauth2.jwt.JwtClaimsSet.builder()
                .issuer(settings.issuer()).audience(java.util.List.of(settings.audience()))
                .subject("42").issuedAt(JwtTokenTest.NOW).notBefore(JwtTokenTest.NOW)
                .expiresAt(JwtTokenTest.NOW.plusSeconds(900)).id("forged-authorities")
                .claim("permissions", java.util.List.of("employee:create"))
                .claim("roles", java.util.List.of("OWNER")).build();
        String tokenWithClaims = encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(
                org.springframework.security.oauth2.jwt.JwsHeader.with(
                        org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).build(), claims))
                .getTokenValue();
        mvc.perform(post("/api/employees").header("Authorization", "Bearer " + tokenWithClaims))
                .andExpect(status().isForbidden());
    }

    @Test
    void disabledAccountInvalidatesExistingBearerAccess() throws Exception {
        account.disable();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    void inactiveEmployeeInvalidatesExistingBearerAccess() throws Exception {
        employee.setActive(false);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    void deletedAccountCannotUsePreviouslyIssuedToken() throws Exception {
        when(accounts.findOneById(42L)).thenReturn(Optional.empty());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenReturns401() throws Exception {
        mvc.perform(get("/api/auth/me").header("Authorization", expiredBearer(account)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void queryParameterTokenIsNotAccepted() throws Exception {
        mvc.perform(get("/api/auth/me").param("access_token", token)).andExpect(status().isUnauthorized());
    }

    @Test
    void basicAuthenticationIsNotAccepted() throws Exception {
        mvc.perform(get("/api/auth/me").header("Authorization", "Basic dXNlcjpwYXNz"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void accountEndpointsDenyAnonymousAndUnprivilegedAccess() throws Exception {
        mvc.perform(get("/api/accounts")).andExpect(status().isUnauthorized());
        for (var request : java.util.List.of(get("/api/accounts"), get("/api/accounts/7"),
                post("/api/accounts"), put("/api/accounts/7/roles"),
                patch("/api/accounts/7/enable"), patch("/api/accounts/7/disable"))) {
            mvc.perform(request.header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(accountService);
    }

    @Test
    void accountReadPermissionDoesNotGrantManagement() throws Exception {
        // The OWNER owns administrative privileges; CASHIER never inherits them.
        account.assignRole(new Role("OWNER", "Owner"));
        role.grantPermission(new Permission("account:read", "Read accounts"));
        when(accountService.listAccounts(0, 20)).thenReturn(new com.richcomes.garage.auth.dto.AccountPageResponse(
                java.util.List.of(), 0, 20, 0, 0));
        mvc.perform(get("/api/accounts").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(patch("/api/accounts/7/disable").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void managementUsesAuthenticatedActorAndSafeDomainErrors() throws Exception {
        // The OWNER owns administrative privileges; CASHIER never inherits them.
        account.assignRole(new Role("OWNER", "Owner"));
        role.grantPermission(new Permission("account:manage", "Manage accounts"));
        when(accountService.disableAccount(7L, 42L)).thenThrow(new com.richcomes.garage.auth.exception.AccountOperationException(
                com.richcomes.garage.auth.exception.AccountOperationException.Code.LAST_ACTIVE_OWNER,
                "At least one active administrator must remain"));
        mvc.perform(patch("/api/accounts/7/disable").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"actorId\":999}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_ACTIVE_OWNER"));
        verify(accountService).disableAccount(7L, 42L);
        mvc.perform(put("/api/accounts/7/roles").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"roleCodes\":[\"CASHIER\"]}"))
                .andExpect(status().isOk());
        verify(accountService).replaceRoles(eq(7L), any(), eq(42L));
        mvc.perform(patch("/api/accounts/7/enable").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        verify(accountService).enableAccount(7L);
        mvc.perform(delete("/api/accounts/7").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void accountCreationReturnsLocationWithoutPassword() throws Exception {
        // The OWNER owns administrative privileges; CASHIER never inherits them.
        account.assignRole(new Role("OWNER", "Owner"));
        role.grantPermission(new Permission("account:create", "Create account"));
        when(accountService.createAccount(any())).thenReturn(new com.richcomes.garage.auth.dto.AccountResponse(
                7L, employee.getId(), "new.account", false, java.util.Set.of("CASHIER"), null, null));
        mvc.perform(post("/api/accounts").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"employeeId":"00000000-0000-0000-0000-000000000001",
                         "username":"new.account","password":"correct horse battery staple","roleCodes":["CASHIER"]}
                        """))
                .andExpect(status().isCreated()).andExpect(header().string("Location", "/api/accounts/7"))
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void malformedAccountRequestsDoNotExposeInput() throws Exception {
        // The OWNER owns administrative privileges; CASHIER never inherits them.
        account.assignRole(new Role("OWNER", "Owner"));
        role.grantPermission(new Permission("account:create", "Create account"));
        mvc.perform(post("/api/accounts").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"secret\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Invalid request"));
        verifyNoInteractions(accountService);
    }

    @Test
    void unconfiguredBusinessCategoryRouteIsDeniedEvenToAuthenticatedStaff() throws Exception {
        // Category module routes require a separately approved permission mapping.
        // Do not make them public or bypass JWT authentication to fix an obsolete 200 test.
        mvc.perform(get("/api/service-categories")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerAndDelegationRoutesDenyAnonymousOrUndelegatedCashier() throws Exception {
        mvc.perform(post("/api/customer-accounts")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/customer/me"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/customer-accounts")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/customer-accounts/5/activate")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/accounts/8/permissions/customer-registration")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/customer/me")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerCanLogInAndReadOnlyOwnProfileWithExistingJwt() throws Exception {
        var customer = new com.richcomes.garage.customer.entity.Customer();
        ReflectionTestUtils.setField(customer, "id", 9L);
        customer.setStatus(com.richcomes.garage.customer.enums.CustomerStatus.ACTIVE);
        customer.setName("Test Customer");
        customer.setMobile("0770000000");
        customer.setCity("Test City");
        customer.setEmail("customer@example.invalid");
        var customerIdentity = UserAccount.customer(customer, "customer.one", passwords.encode(PASSWORD),
                new Role("CUSTOMER", "Customer identity"));
        customerIdentity.recordCustomerIdentityProof(51L, "CASE-00123",
                customer.getEmail(), java.time.Instant.now());
        customerIdentity.setCustomerInitialPassword(passwords.encode(PASSWORD), java.time.Instant.now());
        customerIdentity.enable();
        ReflectionTestUtils.setField(customerIdentity, "id", 42L);
        when(accounts.findOneById(42L)).thenReturn(Optional.of(customerIdentity));
        when(accounts.findByUsername("customer.one")).thenReturn(Optional.of(customerIdentity));
        when(customerRepository.findById(9L)).thenReturn(Optional.of(customer));
        // Initial-password setup increments credentialVersion, intentionally
        // invalidating the bearer token minted in the shared @BeforeEach.
        token = tokens.issue(42L, customerIdentity.getCredentialVersion()).accessToken();

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"customer.one\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isString());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(9))
                .andExpect(jsonPath("$.employeeId").isEmpty())
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"));
        mvc.perform(get("/api/customer/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(9))
                .andExpect(jsonPath("$.name").value("Test Customer"))
                .andExpect(jsonPath("$.nic").doesNotExist())
                .andExpect(jsonPath("$.creditLimit").doesNotExist());
        for (var forbidden : java.util.List.of("/api/v1/customers/10", "/api/accounts", "/api/employees")) {
            mvc.perform(get(forbidden).header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        for (var request : java.util.List.of(
                get("/api/v1/billing/invoices/7"), post("/api/v1/billing/calculate"),
                post("/api/v1/billing/invoices/7/payments"), get("/api/v1/billing/invoices/7/payments"),
                get("/api/customer/vehicles/7/history"), get("/api/customer/vehicles/8/history"),
                post("/api/v1/notifications/callback/7"))) {
            mvc.perform(request.header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        verify(customerRepository).findById(9L);

        customer.setStatus(com.richcomes.garage.customer.enums.CustomerStatus.SUSPENDED);
        mvc.perform(get("/api/customer/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerVehicleListUsesAuthenticatedCustomerIdAndReturnsOnlyPublicFields() throws Exception {
        var customer = vehicleListCustomer(71L, 9L);
        var vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", 22L);
        vehicle.setVehicleNumber("QA-1001");
        vehicle.setVehicleType("Car");
        vehicle.setBrand("Test Brand");
        vehicle.setModel("Test Model");
        vehicle.setColour("Blue");
        vehicle.setEngineNumber("synthetic-internal-engine");
        vehicle.setChassisNumber("synthetic-internal-chassis");
        vehicle.setTagNumber("synthetic-internal-tag");
        when(vehicles.findByCustomer_Id(9L)).thenReturn(List.of(vehicle));

        mvc.perform(get("/api/customer/vehicles").param("customerId", "99")
                        .header("X-Customer-Id", "99").header("Authorization", vehicleListBearer(customer)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("""
                        [{
                          "id": 22, "vehicleNumber": "QA-1001", "vehicleType": "Car",
                          "brand": "Test Brand", "model": "Test Model", "colour": "Blue", "status": "ACTIVE"
                        }]
                        """, JsonCompareMode.STRICT));
        verify(vehicles).findByCustomer_Id(9L);
        verifyNoMoreInteractions(vehicles);
    }

    @Test
    void customerVehicleListReturnsAnEmptyArray() throws Exception {
        var customer = vehicleListCustomer(71L, 9L);
        when(vehicles.findByCustomer_Id(9L)).thenReturn(List.of());

        mvc.perform(get("/api/customer/vehicles").header("Authorization", vehicleListBearer(customer)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
        verify(vehicles).findByCustomer_Id(9L);
    }

    @Test
    void customerVehicleListRequiresAValidBearer() throws Exception {
        mvc.perform(get("/api/customer/vehicles")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/customer/vehicles").header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(vehicles);
    }

    @Test
    void customerVehicleListDeniesCashierOwnerAndTechnicalAdmin() throws Exception {
        mvc.perform(get("/api/customer/vehicles").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        var owner = new Role("OWNER", "Owner");
        owner.grantPermission(new Permission("customer:self", "Invalid staff grant"));
        account.removeRole(role);
        account.assignRole(owner);
        mvc.perform(get("/api/customer/vehicles").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        var admin = UserAccount.technical("synthetic.technical", "synthetic-hash", new Role("ADMIN", "Technical"));
        ReflectionTestUtils.setField(admin, "id", 72L);
        admin.enable();
        when(accounts.findOneById(72L)).thenReturn(Optional.of(admin));
        mvc.perform(get("/api/customer/vehicles").header("Authorization", vehicleListBearer(admin)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(vehicles);
    }

    @Test
    void customerVehicleListRejectsSuspendedCustomerWithExistingBearer() throws Exception {
        var customer = vehicleListCustomer(71L, 9L);
        String bearer = vehicleListBearer(customer);
        customer.getCustomer().setStatus(CustomerStatus.SUSPENDED);

        mvc.perform(get("/api/customer/vehicles").header("Authorization", bearer))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(vehicles);
    }

    @Test
    void customerVehicleListRejectsDisabledAccountWithExistingBearer() throws Exception {
        var customer = vehicleListCustomer(71L, 9L);
        String bearer = vehicleListBearer(customer);
        customer.disable();

        mvc.perform(get("/api/customer/vehicles").header("Authorization", bearer))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(vehicles);
    }

    @Test
    void customerVehicleListRejectsRevokedBearer() throws Exception {
        var customer = vehicleListCustomer(71L, 9L);
        String bearer = vehicleListBearer(customer);
        customer.revokeTokens();

        mvc.perform(get("/api/customer/vehicles").header("Authorization", bearer))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(vehicles);
    }

    @Test
    void approvedCustomerReadsLeaveAdjacentRoutesAndMethodsDenied() throws Exception {
        String bearer = vehicleListBearer(vehicleListCustomer(71L, 9L));
        for (String path : List.of("/api/customer/vehicles/22/history", "/api/v1/vehicles", "/api/v1/appointments")) {
            mvc.perform(get(path).header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/customer/vehicles").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/customer/vehicles/22").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        verifyNoInteractions(vehicles);
    }

    @Test
    void customerDetailAndAppointmentReadsRequireEligibleCustomerIdentity() throws Exception {
        var customer = vehicleListCustomer(71L, 9L);
        String revokedBearer = vehicleListBearer(customer);
        customer.revokeTokens();
        var suspendedCustomer = vehicleListCustomer(74L, 10L);
        String suspendedBearer = vehicleListBearer(suspendedCustomer);
        suspendedCustomer.getCustomer().setStatus(CustomerStatus.SUSPENDED);

        var owner = new UserAccount(employee, "synthetic.owner", "synthetic-hash");
        var ownerRole = new Role("OWNER", "Owner");
        ownerRole.grantPermission(new Permission("customer:self", "Invalid staff grant"));
        owner.assignRole(ownerRole);
        String ownerBearer = registerSyntheticBearer(owner, 73L);
        String adminBearer = registerSyntheticBearer(
                UserAccount.technical("synthetic.technical", "synthetic-hash", new Role("ADMIN", "Technical")), 72L);

        for (String path : List.of("/api/customer/vehicles/22", "/api/customer/appointments")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).header("Authorization", "Bearer invalid"))
                    .andExpect(status().isUnauthorized());
            for (String ineligible : List.of(revokedBearer, suspendedBearer)) {
                mvc.perform(get(path).header("Authorization", ineligible)).andExpect(status().isUnauthorized());
            }
            for (String nonCustomer : List.of("Bearer " + token, ownerBearer, adminBearer)) {
                mvc.perform(get(path).header("Authorization", nonCustomer)).andExpect(status().isForbidden());
            }
        }
        verifyNoInteractions(vehicles);
    }

    @Test
    void customerVehicleDetailReturnsOnlyApprovedFieldsAndKeepsNotFoundUniform() throws Exception {
        String bearer = vehicleListBearer(vehicleListCustomer(71L, 9L));
        var vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", 22L);
        vehicle.setVehicleNumber("QA-1001");
        vehicle.setVehicleType("Car");
        vehicle.setBrand("Test Brand");
        vehicle.setModel("Test Model");
        vehicle.setColour("Blue");
        vehicle.setEngineNumber("synthetic-internal-engine");
        when(vehicles.findByIdAndCustomer_Id(22L, 9L)).thenReturn(Optional.of(vehicle));

        mvc.perform(get("/api/customer/vehicles/22").header("Authorization", bearer).param("customerId", "99"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("""
                        {"id": 22, "vehicleNumber": "QA-1001", "vehicleType": "Car",
                         "brand": "Test Brand", "model": "Test Model", "colour": "Blue", "status": "ACTIVE"}
                        """, JsonCompareMode.STRICT));
        String rejected = mvc.perform(get("/api/customer/vehicles/23").header("Authorization", bearer))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/customer/vehicles/24").header("Authorization", bearer))
                .andExpect(status().isNotFound()).andExpect(content().string(rejected));
        verify(vehicles).findByIdAndCustomer_Id(22L, 9L);
        verify(vehicles).findByIdAndCustomer_Id(23L, 9L);
        verify(vehicles).findByIdAndCustomer_Id(24L, 9L);
        verifyNoMoreInteractions(vehicles);
    }

    @Test
    void expiredJwtReturns401OnCustomerReadsAndStaffCustomerMutations() throws Exception {
        String expiredCustomerBearer = expiredBearer(vehicleListCustomer(71L, 9L));
        for (String path : List.of("/api/customer/vehicles", "/api/customer/vehicles/22", "/api/customer/appointments")) {
            mvc.perform(get(path).header("Authorization", expiredCustomerBearer)).andExpect(status().isUnauthorized());
        }

        assignOwnerPermission("customer:manage", "Manage customers");
        String expiredOwnerBearer = expiredBearer(account);
        for (var request : customerMutationRequests()) {
            mvc.perform(request.get().header("Authorization", expiredOwnerBearer)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(vehicles, appointmentService, customerService);
    }

    @Test
    void disabledCustomerAccountReturns401OnAppointmentListAndVehicleDetail() throws Exception {
        var customer = vehicleListCustomer(71L, 9L);
        String bearer = vehicleListBearer(customer);
        customer.disable();

        for (String path : List.of("/api/customer/appointments", "/api/customer/vehicles/22")) {
            mvc.perform(get(path).header("Authorization", bearer)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(appointmentService, vehicles);
    }

    @Test
    void customerRecordMutationsRejectUnauthorizedIdentitiesBeforeCallingService() throws Exception {
        account.grantDirectPermission(new Permission("customer:manage", "Legacy staff grant"));
        String customerBearer = vehicleListBearer(vehicleListCustomer(71L, 9L));
        String adminBearer = registerSyntheticBearer(
                UserAccount.technical("synthetic.technical", "synthetic-hash", new Role("ADMIN", "Technical")), 72L);

        for (var request : customerMutationRequests()) {
            mvc.perform(request.get()).andExpect(status().isUnauthorized());
            mvc.perform(request.get().header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
            for (String denied : List.of("Bearer " + token, customerBearer, adminBearer)) {
                mvc.perform(request.get().header("Authorization", denied)).andExpect(status().isForbidden());
            }
        }
        verifyNoInteractions(customerService);
    }

    @Test
    void ownerWithCustomerManageCanReachExistingCustomerRecordMutations() throws Exception {
        assignOwnerPermission("customer:manage", "Manage customers");

        for (var request : customerMutationRequests()) {
            mvc.perform(request.get().header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        }
        verify(customerService).updateCustomer(eq(9L), any(), argThat(actor -> actor.accountId().equals(42L)));
        verify(customerService).suspendCustomer(
                eq(9L),
                argThat(actor ->
                        actor != null &&
                                Long.valueOf(42L).equals(actor.accountId()) &&
                                actor.roles().contains("OWNER") &&
                                actor.permissions().contains("customer:manage")
                )
        );
        verify(customerService).activateCustomer(
                eq(9L),
                argThat(actor ->
                        actor != null
                                && Long.valueOf(42L).equals(actor.accountId())
                                && actor.roles().contains("OWNER")
                                && actor.permissions().contains("customer:manage")
                )
        );
    }

    @Test
    void ownerWithoutCustomerManageReturns403OnCustomerMutations() throws Exception {
        assignOwnerPermission("customer:read", "Read customers");

        for (var request : customerMutationRequests()) {
            mvc.perform(request.get().header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(customerService);
    }

    @Test
    void ownerWithAppointmentReadCanListStaffAppointments() throws Exception {
        assignOwnerPermission("appointment:read", "Read appointments");
        var appointment = new AppointmentResponse();
        appointment.setId(105L);
        when(appointmentService.getAllAppointments()).thenReturn(List.of(appointment));

        mvc.perform(get("/api/v1/appointments").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(105));
        verify(appointmentService).getAllAppointments();
    }

    @Test
    void ownerWithAppointmentReadCanAccessAllEightGetRoutes() throws Exception {
        assignOwnerPermission("appointment:read", "Read appointments");

        LocalDate date = LocalDate.of(2026, 12, 6);
        var appointment = new AppointmentResponse();
        appointment.setId(105L);

        when(appointmentService.getAllAppointments()).thenReturn(List.of(appointment));
        when(appointmentService.getAppointmentById(105L)).thenReturn(appointment);
        when(appointmentService.getTodayApprovedAppointments()).thenReturn(List.of());
        when(appointmentService.getApprovedAppointmentsByConfirmedDate(date)).thenReturn(List.of());
        when(appointmentService.getAppointmentsByStatus(AppointmentStatus.PENDING)).thenReturn(List.of());
        when(appointmentService.getAppointmentsByDate(date)).thenReturn(List.of());
        when(appointmentService.getAppointmentsByMobile("0771234567")).thenReturn(List.of());
        when(appointmentService.getAppointmentsByVehicleNumber("CAA1234")).thenReturn(List.of());

        for (String path : List.of(
                "/api/v1/appointments",
                "/api/v1/appointments/today",
                "/api/v1/appointments/schedule?date=2026-12-06",
                "/api/v1/appointments/105",
                "/api/v1/appointments/status/PENDING",
                "/api/v1/appointments/date/2026-12-06",
                "/api/v1/appointments/mobile/0771234567",
                "/api/v1/appointments/vehicle/CAA1234")) {

            mvc.perform(get(path).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
        }

        verify(appointmentService).getApprovedAppointmentsByConfirmedDate(date);
        verify(appointmentService).getAppointmentById(105L);
    }

    @Test
    void cashierAppointmentReadRequiresDirectGrant() throws Exception {

        var permission = new Permission(
                "appointment:read",
                "Read appointments"
        );

        String bearer = "Bearer " + token;

        List<String> routes = List.of(
                "/api/v1/appointments",
                "/api/v1/appointments/today",
                "/api/v1/appointments/schedule?date=2026-12-06",
                "/api/v1/appointments/105",
                "/api/v1/appointments/status/PENDING",
                "/api/v1/appointments/date/2026-12-06",
                "/api/v1/appointments/mobile/0771234567",
                "/api/v1/appointments/vehicle/CAA1234"
        );

        // 1. Shared CASHIER role permission is insufficient.
        role.grantPermission(permission);

        for (String path : routes) {
            mvc.perform(get(path)
                            .header("Authorization", bearer))
                    .andExpect(status().isForbidden());
        }

        verifyNoInteractions(appointmentService);

        // 2. Direct permission grants access.
        account.grantDirectPermission(permission);

        var appointment = new AppointmentResponse();
        appointment.setId(105L);

        when(appointmentService.getAllAppointments())
                .thenReturn(List.of(appointment));

        when(appointmentService.getAppointmentById(105L))
                .thenReturn(appointment);

        for (String path : routes) {
            mvc.perform(get(path)
                            .header("Authorization", bearer))
                    .andExpect(status().isOk());
        }

        verify(appointmentService).getAllAppointments();
        verify(appointmentService).getAppointmentById(105L);

        // 3. Revocation takes effect with the same JWT.
        account.revokeDirectPermission(permission);

        clearInvocations(appointmentService);

        for (String path : routes) {
            mvc.perform(get(path)
                            .header("Authorization", bearer))
                    .andExpect(status().isForbidden());
        }

        verifyNoInteractions(appointmentService);
    }

    @Test
    void customerCannotAccessAnyStaffAppointmentGetRoute() throws Exception {

        // Create an authenticated CUSTOMER identity.
        String bearer = vehicleListBearer(
                vehicleListCustomer(71L, 9L)
        );

        List<String> routes = List.of(
                "/api/v1/appointments",
                "/api/v1/appointments/today",
                "/api/v1/appointments/schedule?date=2026-12-06",
                "/api/v1/appointments/105",
                "/api/v1/appointments/status/PENDING",
                "/api/v1/appointments/date/2026-12-06",
                "/api/v1/appointments/mobile/0771234567",
                "/api/v1/appointments/vehicle/CAA1234"
        );

        for (String path : routes) {
            mvc.perform(get(path)
                            .header("Authorization", bearer))
                    .andExpect(status().isForbidden());
        }

        verifyNoInteractions(appointmentService);
    }

    @Test
    void technicalAdminCannotAccessStaffAppointmentGetRoutes() throws Exception {

        // Create a technical ADMIN with an accidental permission.
        var admin = new Role("ADMIN", "Technical support");

        admin.grantPermission(
                new Permission("appointment:read", "Accidental appointment grant")
        );

        var technicalUser = UserAccount.technical(
                "synthetic.appointment.admin",
                "synthetic-hash",
                admin
        );

        String bearer = registerSyntheticBearer(technicalUser, 73L);

        List<String> routes = List.of(
                "/api/v1/appointments",
                "/api/v1/appointments/today",
                "/api/v1/appointments/schedule?date=2026-12-06",
                "/api/v1/appointments/105",
                "/api/v1/appointments/status/PENDING",
                "/api/v1/appointments/date/2026-12-06",
                "/api/v1/appointments/mobile/0771234567",
                "/api/v1/appointments/vehicle/CAA1234"
        );

        for (String path : routes) {
            mvc.perform(get(path)
                            .header("Authorization", bearer))
                    .andExpect(status().isForbidden());
        }

        verifyNoInteractions(appointmentService);
    }

    @Test
    void anonymousCannotAccessStaffAppointmentGetRoutes() throws Exception {

        List<String> routes = List.of(
                "/api/v1/appointments",
                "/api/v1/appointments/today",
                "/api/v1/appointments/schedule?date=2026-12-06",
                "/api/v1/appointments/105",
                "/api/v1/appointments/status/PENDING",
                "/api/v1/appointments/date/2026-12-06",
                "/api/v1/appointments/mobile/0771234567",
                "/api/v1/appointments/vehicle/CAA1234"
        );

        for (String path : routes) {
            mvc.perform(get(path))
                    .andExpect(status().isUnauthorized());
        }

        verifyNoInteractions(appointmentService);
    }

    @Test
    void appointmentScheduleRequiresValidDate() throws Exception {

        assignOwnerPermission(
                "appointment:read",
                "Read appointments"
        );

        String bearer = "Bearer " + token;

        String endpoint = "/api/v1/appointments/schedule";

        // 1. Missing date -> 400
        mvc.perform(get(endpoint)
                        .header("Authorization", bearer))
                .andExpect(status().isBadRequest());

        // 2. Invalid date -> 400
        mvc.perform(get(endpoint)
                        .param("date", "invalid-date")
                        .header("Authorization", bearer))
                .andExpect(status().isBadRequest());

        // 3. Valid date -> 200
        LocalDate date = LocalDate.of(2026, 12, 6);

        when(appointmentService
                .getApprovedAppointmentsByConfirmedDate(date))
                .thenReturn(List.of());

        mvc.perform(get(endpoint)
                        .param("date", "2026-12-06")
                        .header("Authorization", bearer))
                .andExpect(status().isOk());

        verify(appointmentService)
                .getApprovedAppointmentsByConfirmedDate(date);

        verifyNoMoreInteractions(appointmentService);
    }

    @Test
    void appointmentGetRequiresCorrectAuthorization() throws Exception {
        assignOwnerPermission("appointment:manage", "Manage appointments");

        mvc.perform(get("/api/v1/appointments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/appointments"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(appointmentService);
    }

    @Test
    void appointmentReadPermissionDoesNotAllowUnknownGetRoutes() throws Exception {
        assignOwnerPermission("appointment:read", "Read appointments");

        for (String path : List.of(
                "/api/v1/appointments/unknown",
                "/api/v1/appointments/future",
                "/api/v1/appointments/105/internal")) {

            mvc.perform(get(path)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }

        verifyNoInteractions(appointmentService);
    }

    @Test
    void ownerWithAppointmentManageCanMarkAppointmentNotCompleted() throws Exception {
        assignOwnerPermission("appointment:manage", "Manage appointments");

        assertCanMarkAppointmentNotCompleted("Bearer " + token);
    }

    @Test
    void cashierNeedsDirectAppointmentManageGrantToMarkAppointmentNotCompleted() throws Exception {
        var permission = new Permission("appointment:manage", "Manage appointments");
        role.grantPermission(permission);
        String bearer = "Bearer " + token;

        mvc.perform(markAppointmentNotCompletedRequest().header("Authorization", bearer))
                .andExpect(status().isForbidden());
        verifyNoInteractions(appointmentService);

        account.grantDirectPermission(permission);

        assertCanMarkAppointmentNotCompleted(bearer);
    }

    @Test
    void customerCannotMarkAppointmentNotCompleted() throws Exception {
        String bearer = vehicleListBearer(vehicleListCustomer(71L, 9L));

        mvc.perform(markAppointmentNotCompletedRequest().header("Authorization", bearer))
                .andExpect(status().isForbidden());

        verifyNoInteractions(appointmentService);
    }

    @Test
    void technicalAdminCannotMarkAppointmentNotCompleted() throws Exception {
        var admin = new Role("ADMIN", "Technical support");
        admin.grantPermission(new Permission("appointment:manage", "Accidental role grant"));
        String bearer = registerSyntheticBearer(
                UserAccount.technical("synthetic.technical", "synthetic-hash", admin), 72L);

        mvc.perform(markAppointmentNotCompletedRequest().header("Authorization", bearer))
                .andExpect(status().isForbidden());

        verifyNoInteractions(appointmentService);
    }

    @Test
    void unauthenticatedUserCannotMarkAppointmentNotCompleted() throws Exception {
        mvc.perform(markAppointmentNotCompletedRequest()).andExpect(status().isUnauthorized());

        verifyNoInteractions(appointmentService);
    }

    private void assertCanMarkAppointmentNotCompleted(String bearer) throws Exception {
        var appointment = new AppointmentResponse();
        appointment.setStatus(AppointmentStatus.NOT_COMPLETED);
        when(appointmentService.markNotCompleted(105L, NOT_COMPLETED_REASON, null, 42L)).thenReturn(appointment);

        mvc.perform(markAppointmentNotCompletedRequest().header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NOT_COMPLETED"));

        verify(appointmentService).markNotCompleted(105L, NOT_COMPLETED_REASON, null, 42L);
    }

    private MockHttpServletRequestBuilder markAppointmentNotCompletedRequest() {
        return patch("/api/v1/appointments/{id}/not-completed", 105L)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"" + NOT_COMPLETED_REASON + "\"}");
    }

    private String expiredBearer(UserAccount identity) {
        var past = Clock.fixed(JwtTokenTest.NOW.minus(JwtSettings.ACCESS_TOKEN_LIFETIME).minusSeconds(1), ZoneOffset.UTC);
        var expiredTokens = new AccessTokenService(encoder, settings, past);
        return "Bearer " + expiredTokens.issue(identity.getId(), identity.getCredentialVersion()).accessToken();
    }

    private void assignOwnerPermission(String code, String description) {
        account.removeRole(role);
        var owner = new Role("OWNER", "Owner");
        owner.grantPermission(new Permission(code, description));
        account.assignRole(owner);
    }

    private List<Supplier<MockHttpServletRequestBuilder>> customerMutationRequests() {
        return List.of(this::customerUpdateRequest,
                () -> patch("/api/v1/customers/9/suspend"), () -> patch("/api/v1/customers/9/activate"));
    }

    private MockHttpServletRequestBuilder customerUpdateRequest() {
        return put("/api/v1/customers/9").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"replacement@example.invalid\"}");
    }

    private String registerSyntheticBearer(UserAccount identity, Long accountId) {
        identity.enable();
        ReflectionTestUtils.setField(identity, "id", accountId);
        when(accounts.findOneById(accountId)).thenReturn(Optional.of(identity));
        return vehicleListBearer(identity);
    }

    private UserAccount vehicleListCustomer(Long accountId, Long customerId) {
        var customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", customerId);
        customer.setStatus(CustomerStatus.ACTIVE);
        customer.setEmail("vehicle.customer@example.invalid");
        var identity = UserAccount.customer(customer, "synthetic.vehicle.customer", "synthetic-placeholder",
                new Role("CUSTOMER", "Customer identity"));
        identity.recordCustomerIdentityProof(51L, "VEHICLE-TEST", customer.getEmail(), JwtTokenTest.NOW);
        identity.setCustomerInitialPassword("synthetic-hash", JwtTokenTest.NOW);
        identity.enable();
        ReflectionTestUtils.setField(identity, "id", accountId);
        when(accounts.findOneById(accountId)).thenReturn(Optional.of(identity));
        return identity;
    }

    private String vehicleListBearer(UserAccount identity) {
        return "Bearer " + tokens.issue(identity.getId(), identity.getCredentialVersion()).accessToken();
    }

    @Test
    void delegatedCashierMayEnrollUntilOwnerRevokesPermissionDespiteOldJwt() throws Exception {
        var registration = new Permission("customer:register", "Register customer");
        mvc.perform(post("/api/customer-accounts").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        account.grantDirectPermission(registration);
        when(customerAccountService.register(any(), any())).thenReturn(
                new com.richcomes.garage.auth.dto.CustomerAccountResponse(51L, 7L, "customer.new", false));
        var validBody = "{\"customerId\":7,\"username\":\"customer.new\"}";
        mvc.perform(post("/api/customer-accounts").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(validBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(header().string("Location", "/api/customer-accounts/51"));
        verify(customerAccountService).register(any(), any());
        account.revokeDirectPermission(registration);
        mvc.perform(post("/api/customer-accounts").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(validBody))
                .andExpect(status().isForbidden());
        verifyNoMoreInteractions(customerAccountService);
    }

    @Test
    void onlyOwnerWithCurrentPermissionCanRecordCustomerVerification() throws Exception {
        account.grantDirectPermission(new Permission("customer:register", "Delegated enrollment"));
        mvc.perform(post("/api/customer-accounts/51/verify-and-invite")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"caseReference\":\"CASE-00123\"}"))
                .andExpect(status().isForbidden());
        verify(customerAccountService, never()).verifyAndInvite(any(), any(), any());

        var ownerRole = new Role("OWNER", "Business owner");
        ownerRole.grantPermission(new Permission("customer:register", "Enroll customer"));
        account.assignRole(ownerRole);
        mvc.perform(post("/api/customer-accounts/51/verify-and-invite")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"caseReference\":\"CASE-00123\"}"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(customerAccountService).verifyAndInvite(eq(51L), eq("CASE-00123"),
                argThat(actor -> actor.accountId().equals(42L) && actor.roles().contains("OWNER")));
    }

    @Test
    void initialPasswordSetupNeedsValidRequestButNotExistingJwt() throws Exception {
        mvc.perform(post("/api/auth/recovery/initial-password")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/recovery/initial-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + "A".repeat(43)
                        + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(recovery).setupInitialPassword("A".repeat(43), PASSWORD);
    }

    @Test
    void delegatedCashierCannotActivateCustomerEvenWhenAllowedToEnroll() throws Exception {
        account.grantDirectPermission(new Permission("customer:register", "Delegated enrollment"));
        mvc.perform(patch("/api/customer-accounts/51/activate")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        verify(customerAccountService, never()).activate(any(), any());
    }

    @Test
    void customerActivationRequiresCurrentOwnerRoleAndRegistrationPermission() throws Exception {
        var ownerRole = new Role("OWNER", "Business owner");
        account.assignRole(ownerRole);
        mvc.perform(patch("/api/customer-accounts/51/activate")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        verify(customerAccountService, never()).activate(any(), any());

        ownerRole.grantPermission(new Permission("customer:register", "Enroll customer"));
        when(customerAccountService.activate(eq(51L), any()))
                .thenReturn(new com.richcomes.garage.auth.dto.CustomerAccountResponse(
                        51L, 7L, "customer.new", true));
        mvc.perform(patch("/api/customer-accounts/51/activate")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(customerAccountService).activate(eq(51L),
                argThat(principal -> principal.accountId().equals(42L)
                        && principal.roles().contains("OWNER")
                        && principal.permissions().contains("customer:register")));
    }

    @Test
    void ownerDelegationEndpointRequiresOwnerAuthorityAndUsesAuthenticatedActor() throws Exception {
        role.grantPermission(new Permission("customer:delegate_register", "Delegate cashier"));
        mvc.perform(put("/api/accounts/7/permissions/customer-registration")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());
        account.assignRole(new Role("OWNER", "Garage owner"));
        when(customerDelegations.setAllowed(eq(7L), eq(true), any()))
                .thenReturn(new com.richcomes.garage.auth.dto.CustomerRegistrationDelegationResponse(7L, true));
        mvc.perform(put("/api/accounts/7/permissions/customer-registration")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true,\"actorId\":999}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.registrationPermitted").value(true));
        verify(customerDelegations).setAllowed(eq(7L), eq(true),
                argThat(actor -> actor.accountId().equals(42L) && actor.roles().contains("OWNER")));
    }

    @Test
    void cashierGetsOnlyIndividuallyDelegatedVehiclePermissionsAndRevocationIsImmediate() throws Exception {
        prepareStaffVehicleFixture();
        when(vehicles.save(any(Vehicle.class))).thenAnswer(call -> call.getArgument(0));
        var read = new Permission("vehicle:read", "Read vehicles");
        var update = new Permission("vehicle:update", "Update vehicles");
        // An accidental CASHIER-wide role grant cannot grant all cashiers access.
        role.grantPermission(read);
        mvc.perform(get("/api/v1/vehicles").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        account.grantDirectPermission(read);
        mvc.perform(get("/api/v1/vehicles").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].customerId").value(9));
        mvc.perform(updateVehicleRequest().header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        account.grantDirectPermission(update);
        mvc.perform(updateVehicleRequest().header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        account.revokeDirectPermission(read);
        mvc.perform(get("/api/v1/vehicles").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(updateVehicleRequest().header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private static final List<String> STAFF_VEHICLE_GET_PATHS = List.of(
            "/api/v1/vehicles",
            "/api/v1/vehicles/7",
            "/api/v1/vehicles/number/QA-1001",
            "/api/v1/vehicles/customer/9");

    @Test
    void staffVehicleGetRoutesRequireVehicleRead() throws Exception {
        String bearer = "Bearer " + token;
        String customerBearer = vehicleListBearer(vehicleListCustomer(71L, 9L));
        var read = new Permission("vehicle:read", "Read vehicles");
        role.grantPermission(read);

        for (String path : STAFF_VEHICLE_GET_PATHS) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        assertStaffVehicleGetStatus(customerBearer, 403);
        assertStaffVehicleGetStatus(bearer, 403);
        verifyNoInteractions(vehicles, customerService);

        prepareStaffVehicleFixture();
        account.grantDirectPermission(read);
        assertStaffVehicleGetStatus(bearer, 200);
        account.revokeDirectPermission(read);
        assertStaffVehicleGetStatus(bearer, 403);

        assignOwnerPermission("vehicle:read", "Read vehicles");
        assertStaffVehicleGetStatus(bearer, 200);
    }

    @Test
    void technicalAdminCannotAccessStaffVehicleGetRoutes() throws Exception {
        var admin = new Role("ADMIN", "Technical support");
        admin.grantPermission(new Permission("vehicle:read", "Accidental vehicle grant"));
        String bearer = registerSyntheticBearer(
                UserAccount.technical("synthetic.vehicle.admin", "synthetic-hash", admin), 72L);

        for (String path : STAFF_VEHICLE_GET_PATHS) {
            mvc.perform(get(path).header("Authorization", bearer))
                    .andExpect(status().isForbidden())
                    .andExpect(result -> assertNull(result.getHandler()));
        }
        verifyNoInteractions(vehicles, customerService);
    }

    @Test
    void cashierVehicleAndAppointmentReadPermissionsAreIndependent() throws Exception {
        var vehicleRead = new Permission("vehicle:read", "Read vehicles");
        var appointmentRead = new Permission("appointment:read", "Read appointments");
        String bearer = "Bearer " + token;

        account.grantDirectPermission(vehicleRead);
        when(vehicles.findAll()).thenReturn(List.of());
        mvc.perform(get("/api/v1/vehicles").header("Authorization", bearer))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/appointments").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        verifyNoInteractions(appointmentService);

        account.grantDirectPermission(appointmentRead);
        account.revokeDirectPermission(vehicleRead);
        when(appointmentService.getAllAppointments()).thenReturn(List.of());
        mvc.perform(get("/api/v1/appointments").header("Authorization", bearer))
                .andExpect(status().isOk());
        clearInvocations(vehicles);
        assertStaffVehicleGetStatus(bearer, 403);
        verifyNoInteractions(vehicles, customerService);
    }

    @Test
    void staffVehicleGetRejectsNonnumericIdsAndUnknownPathsButValidatesZero() throws Exception {
        account.grantDirectPermission(new Permission("vehicle:read", "Read vehicles"));
        String bearer = "Bearer " + token;
        for (String path : List.of("/api/v1/vehicles/not-a-number",
                "/api/v1/vehicles/customer/not-a-number", "/api/v1/vehicles/7/future-sensitive",
                "/api/v1/vehicles/customer/9/future-sensitive")) {
            mvc.perform(get(path).header("Authorization", bearer))
                    .andExpect(status().isForbidden())
                    .andExpect(result -> assertNull(result.getHandler()));
        }
        for (String path : List.of("/api/v1/vehicles/0", "/api/v1/vehicles/customer/0")) {
            mvc.perform(get(path).header("Authorization", bearer))
                    .andExpect(status().isBadRequest())
                    .andExpect(handler().handlerType(VehicleController.class));
        }
        verifyNoInteractions(vehicles, customerService);
    }

    private void assertStaffVehicleGetStatus(String bearer, int expected) throws Exception {
        for (String path : STAFF_VEHICLE_GET_PATHS) {
            mvc.perform(get(path).header("Authorization", bearer))
                    .andExpect(status().is(expected));
        }
    }

    private MockHttpServletRequestBuilder updateVehicleRequest() {
        return put("/api/v1/vehicles/7").contentType(MediaType.APPLICATION_JSON)
                .content("{\"colour\":\"Blue\"}");
    }

    private void prepareStaffVehicleFixture() {
        prepareStaffVehicleFixture("QA-1001", 9L);
    }

    private void prepareStaffVehicleFixture(String vehicleNumber, long customerId) {
        var customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", customerId);
        customer.setStatus(CustomerStatus.ACTIVE);
        var vehicle = new Vehicle();
        ReflectionTestUtils.setField(vehicle, "id", 7L);
        vehicle.setCustomer(customer);
        vehicle.setVehicleNumber(vehicleNumber);
        vehicle.setVehicleType("Car");
        when(customerService.getCustomerEntityById(customerId)).thenReturn(customer);
        when(vehicles.findAll()).thenReturn(List.of(vehicle));
        when(vehicles.findById(7L)).thenReturn(Optional.of(vehicle));
        when(vehicles.findByVehicleNumber(vehicleNumber)).thenReturn(Optional.of(vehicle));
        when(vehicles.findByCustomer_Id(customerId)).thenReturn(List.of(vehicle));
    }

    @Test
    void unapprovedFinancialCustomerAndDeleteAuthoritiesNeverReachCashierJwt() throws Exception {
        for (String code : java.util.Set.of(
                "customer:read", "customer:manage", "billing:read", "report:read",
                "report:export", "service:delete", "history:delete",
                "reminder:delete", "notification:delete",
                "reminder:read", "reminder:create", "reminder:manage",
                "notification:read", "notification:send")) {
            var unsafe = new Permission(code, "Legacy direct and shared grant");
            account.grantDirectPermission(unsafe);
            role.grantPermission(unsafe);
        }
        for (var forbidden : java.util.List.of(
                get("/api/v1/customers"),
                get("/api/v1/billing/invoices/7"),
                get("/api/v1/reports/financial"),
                get("/api/v1/reports/financial/pdf"),
                delete("/api/service-jobs/7"),
                delete("/api/v1/history/7"),
                delete("/api/v1/reminders/7"),
                delete("/api/v1/notifications/7"),
                get("/api/v1/reminders"),
                post("/api/v1/reminders"),
                patch("/api/v1/reminders/7/send"),
                get("/api/v1/notifications"),
                post("/api/v1/notifications/send"))) {
            mvc.perform(forbidden.header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions").isEmpty());
    }

    @Test
    void auditAndPermissionDelegationCannotBeObtainedThroughCashierRole() throws Exception {
        role.grantPermission(new Permission("permission:delegate", "Unsafe global grant"));
        role.grantPermission(new Permission("audit:read", "Unsafe global grant"));
        mvc.perform(get("/api/v1/audit-logs").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/accounts/7/permissions")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        verifyNoInteractions(cashierPermissions);
    }

    @Test
    void onlyOwnerCanCallAuditedPerCashierGrantAndReadEndpoints() throws Exception {
        var ownerRole = new Role("OWNER", "Garage owner");
        ownerRole.grantPermission(new Permission("permission:delegate", "Delegate business actions"));
        ownerRole.grantPermission(new Permission("vehicle:read", "Read vehicles"));
        account.assignRole(ownerRole);
        when(cashierPermissions.change(eq(7L), any(), any()))
                .thenReturn(new com.richcomes.garage.auth.dto.CashierPermissionsResponse(
                        7L, java.util.Set.of("vehicle:read")));
        var body = "{\"permissionCode\":\"vehicle:read\",\"enabled\":true,\"actorId\":999}";
        mvc.perform(put("/api/accounts/7/permissions")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grantedPermissions[0]").value("vehicle:read"));
        verify(cashierPermissions).change(eq(7L),
                argThat(request -> request.permissionCode().equals("vehicle:read") && request.enabled()),
                argThat(actor -> actor.accountId().equals(42L) && actor.roles().contains("OWNER")));
    }

    @Test
    void ownerBillingReadAndCalculationRequireSeparateCurrentPermissions() throws Exception {
        var ownerRole = new Role("OWNER", "Business owner");
        account.assignRole(ownerRole);
        mvc.perform(get("/api/v1/billing/invoices/7").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/billing/calculate").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        ownerRole.grantPermission(new Permission("billing:read", "Read invoices"));
        mvc.perform(get("/api/v1/billing/invoices/7").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
        mvc.perform(post("/api/v1/billing/calculate").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        ownerRole.grantPermission(new Permission("billing:calculate", "Calculate invoice"));
        mvc.perform(post("/api/v1/billing/calculate").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
        mvc.perform(post("/api/v1/billing/invoices/7").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/billing/invoices/7").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void cashierBillingCalculationRequiresIndividualGrantAndRevocationIsImmediate() throws Exception {
        var calculation = new Permission("billing:calculate", "Calculate invoice");
        var read = new Permission("billing:read", "Read invoices");
        role.grantPermission(calculation);
        role.grantPermission(read);
        account.grantDirectPermission(read);
        mvc.perform(post("/api/v1/billing/calculate").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        account.grantDirectPermission(calculation);
        mvc.perform(post("/api/v1/billing/calculate").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/billing/invoices/7").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/billing/invoices/7/payments").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        account.revokeDirectPermission(calculation);
        mvc.perform(post("/api/v1/billing/calculate").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void technicalAdminCannotUseBillingEvenWithAccidentalBillingGrants() throws Exception {
        var admin = new Role("ADMIN", "Technical support");
        for (String code : java.util.Set.of("billing:read", "billing:calculate", "billing:create",
                "billing:issue", "billing:cancel", "payment:create", "payment:read")) {
            admin.grantPermission(new Permission(code, "Accidental business grant"));
        }
        var developer = UserAccount.technical("developer.one", passwords.encode(PASSWORD), admin);
        developer.enable();
        ReflectionTestUtils.setField(developer, "id", 42L);
        when(accounts.findOneById(42L)).thenReturn(Optional.of(developer));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        for (var request : java.util.List.of(
                get("/api/v1/billing/invoices/7"), post("/api/v1/billing/calculate"),
                get("/api/v1/billing/invoices"), post("/api/v1/billing/invoices/drafts"),
                post("/api/v1/billing/invoices/7/issue"), post("/api/v1/billing/invoices/7/cancel"),
                post("/api/v1/billing/invoices/7/payments"), get("/api/v1/billing/invoices/7/payments"),
                get("/api/v1/billing/invoices/7/payments/summary"))) {
            mvc.perform(request.header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
    }

    private static final List<String> STAFF_VEHICLE_READS = List.of(
            "/api/v1/vehicles", "/api/v1/vehicles/7",
            "/api/v1/vehicles/number/ABC-1234", "/api/v1/vehicles/customer/7");
    private static final List<String> STAFF_APPOINTMENT_READS = List.of(
            "/api/v1/appointments", "/api/v1/appointments/today",
            "/api/v1/appointments/schedule?date=2030-05-10",
            "/api/v1/appointments/7", "/api/v1/appointments/status/APPROVED",
            "/api/v1/appointments/date/2030-05-10", "/api/v1/appointments/mobile/0770000000",
            "/api/v1/appointments/vehicle/ABC-1234");

    @Test
    void explicitStaffReadRoutesPreserveOwnerAndFailClosedForFutureRoutes() throws Exception {
        assignOwnerPermission("vehicle:read", "Read vehicles");
        account.getRoles().iterator().next().grantPermission(new Permission("appointment:read", "Read appointments"));
        String bearer = "Bearer " + token;
        prepareStaffVehicleFixture("ABC-1234", 7L);
        assertStaffReadStatus(STAFF_VEHICLE_READS, bearer, 200);
        assertStaffReadStatus(STAFF_APPOINTMENT_READS, bearer, 200);
        for (String module : List.of("vehicles", "appointments")) {
            for (String suffix : List.of("/future-sensitive", "/7/future-sensitive")) {
                mvc.perform(get("/api/v1/" + module + suffix).header("Authorization", bearer))
                        .andExpect(status().isForbidden());
            }
        }
        mvc.perform(get("/api/v1/vehicles/customer/future-sensitive").header("Authorization", bearer))
                .andExpect(status().isForbidden());
    }

    @Test
    void cashierReadPermissionsRemainIndependentAndRevocationImmediate() throws Exception {
        var vehicle = new Permission("vehicle:read", "Read vehicles");
        var appointment = new Permission("appointment:read", "Read appointments");
        role.grantPermission(vehicle);
        role.grantPermission(appointment);
        String bearer = "Bearer " + token;
        assertStaffReadStatus(STAFF_VEHICLE_READS, bearer, 403);
        assertStaffReadStatus(STAFF_APPOINTMENT_READS, bearer, 403);
        account.grantDirectPermission(vehicle);
        prepareStaffVehicleFixture("ABC-1234", 7L);
        assertStaffReadStatus(STAFF_VEHICLE_READS, bearer, 200);
        assertStaffReadStatus(STAFF_APPOINTMENT_READS, bearer, 403);
        account.grantDirectPermission(appointment);
        assertStaffReadStatus(STAFF_APPOINTMENT_READS, bearer, 200);
        account.revokeDirectPermission(vehicle);
        assertStaffReadStatus(STAFF_VEHICLE_READS, bearer, 403);
        account.revokeDirectPermission(appointment);
        assertStaffReadStatus(STAFF_APPOINTMENT_READS, bearer, 403);
    }

    @Test
    void appointmentManageDoesNotGrantAppointmentRead() throws Exception {
        assignOwnerPermission("appointment:manage", "Manage appointments");
        assertStaffReadStatus(STAFF_APPOINTMENT_READS, "Bearer " + token, 403);
        verifyNoInteractions(appointmentService);
    }

    @Test
    void explicitStaffReadsDenyCustomerTechnicalAdminAndAnonymous() throws Exception {
        String customer = vehicleListBearer(vehicleListCustomer(71L, 9L));
        var admin = new Role("ADMIN", "Technical support");
        admin.grantPermission(new Permission("vehicle:read", "Accidental vehicle grant"));
        admin.grantPermission(new Permission("appointment:read", "Accidental appointment grant"));
        String technical = registerSyntheticBearer(
                UserAccount.technical("synthetic.technical", "synthetic-hash", admin), 72L);
        for (var paths : List.of(STAFF_VEHICLE_READS, STAFF_APPOINTMENT_READS)) {
            assertStaffReadStatus(paths, customer, 403);
            assertStaffReadStatus(paths, technical, 403);
            for (String path : paths) {
                mvc.perform(get(path)).andExpect(status().isUnauthorized());
            }
        }
        verifyNoInteractions(appointmentService);
    }

    private void assertStaffReadStatus(List<String> paths, String bearer, int expected) throws Exception {
        for (String path : paths) {
            mvc.perform(get(path).header("Authorization", bearer))
                    .andExpect(status().is(expected));
        }
    }

    @Test
    void member06ReadRoutesAreExplicitlyAllowedButFutureRoutesFailClosed() throws Exception {
        var ownerRole = new Role("OWNER", "Business owner");
        for (String code : java.util.Set.of("history:read", "reminder:read", "notification:read", "audit:read")) {
            ownerRole.grantPermission(new Permission(code, "Reviewed read authority"));
        }
        account.assignRole(ownerRole);
        for (String path : java.util.List.of(
                "/api/v1/history", "/api/v1/history/7", "/api/v1/history/test",
                "/api/v1/history/vehicle/7", "/api/v1/history/job/7",
                "/api/v1/history/technician/00000000-0000-0000-0000-000000000001",
                "/api/v1/reminders", "/api/v1/reminders/7", "/api/v1/reminders/due",
                "/api/v1/reminders/vehicle/7", "/api/v1/reminders/customer/7",
                "/api/v1/notifications", "/api/v1/notifications/7", "/api/v1/notifications/test",
                "/api/v1/notifications/customer/7", "/api/v1/notifications/vehicle/7",
                "/api/v1/audit-logs", "/api/v1/audit-logs/7",
                "/api/v1/audit-logs/entity/VEHICLE/7", "/api/v1/audit-logs/date-range",
                "/api/v1/audit-logs/actor/7", "/api/v1/audit-logs/action/CREATE")) {
            mvc.perform(get(path).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        for (String module : java.util.List.of("history", "reminders", "notifications", "audit-logs")) {
            for (String suffix : java.util.List.of("/future-sensitive", "/7/future-sensitive")) {
                mvc.perform(get("/api/v1/" + module + suffix).header("Authorization", "Bearer " + token))
                        .andExpect(status().isForbidden());
            }
        }
        mvc.perform(get("/api/v1/history/technician/future-sensitive")
                .header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
    }

    @Test
    void delegatedHistoryReadDoesNotGrantOtherMember06ReadRoutes() throws Exception {
        for (String code : java.util.Set.of("history:read", "reminder:read", "notification:read", "audit:read")) {
            role.grantPermission(new Permission(code, "Accidental shared grant"));
            account.grantDirectPermission(new Permission(code, "Synthetic direct grant"));
        }
        mvc.perform(get("/api/v1/history/vehicle/7").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        for (String path : java.util.List.of("/api/v1/history/future-sensitive",
                "/api/v1/history/7/future-sensitive", "/api/v1/reminders/7",
                "/api/v1/notifications/7", "/api/v1/audit-logs/7")) {
            mvc.perform(get(path).header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void pendingIntegrationRoutesRemainDeniedEvenWithOwnerPermissionGrants() throws Exception {
        var ownerRole = new Role("OWNER", "Business owner");
        for (String code : java.util.Set.of(
                "billing:read", "billing:calculate", "billing:create", "billing:issue",
                "billing:cancel", "payment:create", "payment:read", "payment:reverse",
                "ledger:read", "ledger:adjust", "ledger:reverse",
                "notification:read", "notification:send", "history:read")) {
            ownerRole.grantPermission(new Permission(code, "Synthetic integration grant"));
        }
        account.assignRole(ownerRole);
        // Exercise real signed-JWT conversion and the actual security filter chain.
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        for (var request : java.util.List.of(
                get("/api/v1/billing/invoices"),
                post("/api/v1/billing/invoices/drafts"),
                post("/api/v1/billing/invoices/7/issue"),
                post("/api/v1/billing/invoices/7/cancel"),
                post("/api/v1/billing/invoices/7/payments"),
                get("/api/v1/billing/invoices/7/payments"),
                get("/api/v1/billing/invoices/7/payments/summary"),
                get("/api/customer/vehicles/7/history"),
                post("/api/v1/notifications/callback/7"))) {
            mvc.perform(request.header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        // A provider callback is not a public endpoint until its authentication
        // and replay policy are approved. No provider calls occur in this test.
        mvc.perform(post("/api/v1/notifications/callback/7")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("MessageSid", "synthetic"))
                .andExpect(status().isUnauthorized());
    }

    @RestController
    static class BusinessProbe {
        // Vehicle routes use the actual controller and service; retain unrelated probes.
        // Test-only handlers deliberately include hypothetical future routes.
        // An unexpected grant must produce 200, not be hidden by an unmapped 404.
        @GetMapping({
                "/api/v1/history", "/api/v1/history/{id}", "/api/v1/history/test",
                "/api/v1/history/vehicle/{id}", "/api/v1/history/job/{id}", "/api/v1/history/technician/{id}",
                "/api/v1/reminders", "/api/v1/reminders/{id}", "/api/v1/reminders/due",
                "/api/v1/reminders/vehicle/{id}", "/api/v1/reminders/customer/{id}",
                "/api/v1/notifications", "/api/v1/notifications/{id}", "/api/v1/notifications/test",
                "/api/v1/notifications/customer/{id}", "/api/v1/notifications/vehicle/{id}",
                "/api/v1/audit-logs", "/api/v1/audit-logs/{id}", "/api/v1/audit-logs/entity/{type}/{id}",
                "/api/v1/audit-logs/date-range", "/api/v1/audit-logs/actor/{id}", "/api/v1/audit-logs/action/{action}",
                "/api/v1/{module}/future-sensitive", "/api/v1/{module}/7/future-sensitive"
        })
        Map<String, Boolean> member06Read() { return Map.of("ok", true); }
        @GetMapping("/api/v1/billing/invoices/{id}") Map<String, Boolean> invoice() { return Map.of("ok", true); }
        @PostMapping("/api/v1/billing/calculate") Map<String, Boolean> calculate() { return Map.of("ok", true); }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({SecurityConfig.class, SecurityErrorHandlers.class, AccountJwtAuthenticationConverter.class,
            AuthController.class, AuthExceptionHandler.class, AuthenticationService.class, AccessTokenService.class,
            EmployeeProbe.class, com.richcomes.garage.auth.controller.AccountController.class,
            com.richcomes.garage.auth.controller.AccountExceptionHandler.class,
            com.richcomes.garage.auth.controller.CustomerAccountController.class,
            com.richcomes.garage.auth.controller.CustomerRegistrationDelegationController.class,
            com.richcomes.garage.auth.controller.CustomerMeController.class,
            com.richcomes.garage.auth.controller.CashierPermissionController.class,
            BusinessProbe.class, CustomerController.class, CustomerVehicleController.class, CustomerVehicleService.class,
            VehicleController.class, AppointmentController.class, CustomerAppointmentController.class})
    static class TestConfig {
        @Bean com.richcomes.garage.auth.recovery.RecoveryService recoveryService() {
            return mock(com.richcomes.garage.auth.recovery.RecoveryService.class);
        }
        @Bean com.richcomes.garage.auth.recovery.RecoveryController recoveryController(
                com.richcomes.garage.auth.recovery.RecoveryService service) {
            return new com.richcomes.garage.auth.recovery.RecoveryController(service);
        }
        @Bean com.richcomes.garage.auth.recovery.RecoveryExceptionHandler recoveryExceptionHandler() {
            return new com.richcomes.garage.auth.recovery.RecoveryExceptionHandler();
        }
        @Bean com.richcomes.garage.auth.service.UserAccountService accountService() {
            return mock(com.richcomes.garage.auth.service.UserAccountService.class);
        }
        @Bean UserAccountRepository accounts() { return mock(UserAccountRepository.class); }
        @Bean VehicleRepository vehicles() { return mock(VehicleRepository.class); }
        @Bean VehicleService vehicleService(VehicleRepository vehicles, CustomerService customers) {
            return new VehicleService(vehicles, customers);
        }
        @Bean ServiceHistoryService serviceHistoryService() { return mock(ServiceHistoryService.class); }
        @Bean CustomerService customerService() { return mock(CustomerService.class); }
        @Bean AppointmentService appointmentService() { return mock(AppointmentService.class); }
        @Bean com.richcomes.garage.customer.repository.CustomerRepository customerRepository() {
            return mock(com.richcomes.garage.customer.repository.CustomerRepository.class);
        }
        @Bean com.richcomes.garage.auth.service.CustomerAccountService customerAccountService() {
            return mock(com.richcomes.garage.auth.service.CustomerAccountService.class);
        }
        @Bean com.richcomes.garage.auth.service.CustomerRegistrationDelegationService customerDelegations() {
            return mock(com.richcomes.garage.auth.service.CustomerRegistrationDelegationService.class);
        }
        @Bean com.richcomes.garage.auth.service.CashierPermissionService cashierPermissions() {
            return mock(com.richcomes.garage.auth.service.CashierPermissionService.class);
        }
        @Bean PasswordEncoder passwordEncoder() {
            // Reduced test-only cost; production PasswordConfig remains cost 12.
            return new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(4)));
        }
        @Bean Clock authClock() { return Clock.fixed(JwtTokenTest.NOW, ZoneOffset.UTC); }
        @Bean JwtSettings jwtSettings() { return new JwtSettings("https://test.invalid", "richcomes-api", null, null); }
        @Bean KeyPair jwtSigningKeys() throws Exception { return JwtTokenTest.newKeys(); }
        @Bean JwtEncoder jwtEncoder(KeyPair keys) { return new JwtConfig().jwtEncoder(keys); }
        @Bean JwtDecoder jwtDecoder(KeyPair keys, JwtSettings settings, Clock clock) {
            return new JwtConfig().jwtDecoder(keys, settings, clock);
        }
    }

    /** Probes test route authorization only; employee CRUD itself is outside these tests. */
    @RestController
    static class EmployeeProbe {
        @GetMapping({"/api/employees", "/api/employees/{id}"}) Map<String, Boolean> read() { return Map.of("ok", true); }
        @PostMapping("/api/employees") Map<String, Boolean> create() { return Map.of("ok", true); }
        @PutMapping("/api/employees/{id}") Map<String, Boolean> update() { return Map.of("ok", true); }
        @PatchMapping("/api/employees/{id}/deactivate") Map<String, Boolean> deactivate() { return Map.of("ok", true); }
    }
}
