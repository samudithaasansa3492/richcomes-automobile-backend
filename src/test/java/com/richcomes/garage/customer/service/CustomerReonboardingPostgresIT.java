package com.richcomes.garage.customer.service;

import com.richcomes.garage.auth.dto.LoginRequest;
import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.recovery.RecoveryDelivery;
import com.richcomes.garage.auth.repository.RoleRepository;
import com.richcomes.garage.auth.service.AccessTokenService;
import com.richcomes.garage.auth.service.AuthenticationService;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.employee.entity.EmployeePosition;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import javax.sql.DataSource;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"CUSTOMER_ONBOARDING_ENABLED=true", "app.recovery.enabled=false"})
@ActiveProfiles("isolated-pg")
@EnabledIfEnvironmentVariable(named = "RICHCOMES_LOCAL_PG_TESTS", matches = "YES")
class CustomerReonboardingPostgresIT {
    private static final String OLD_EMAIL = "reonboarding.old@example.invalid";
    private static final String NEW_EMAIL = "reonboarding.new@example.invalid";
    private static final String OLD_PASSWORD = "synthetic prior customer password";
    private static final String NEW_PASSWORD = "synthetic replacement customer password";

    @Autowired private DataSource dataSource;
    @Autowired private WebApplicationContext context;
    @Autowired private EntityManager entityManager;
    @Autowired private RoleRepository roles;
    @Autowired private PasswordEncoder passwords;
    @Autowired private AuthenticationService authentication;
    @Autowired private AccessTokenService tokens;
    @MockitoBean(enforceOverride = true) private RecoveryDelivery delivery;

    @Test
    @Transactional
    void changedEmailRequiresFreshOwnerProofNewPasswordAndSeparateActivation() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertTrue(connection.getMetaData().getURL()
                    .matches("^jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/richcomes_context\\?sslmode=disable$"),
                    "Re-onboarding fixtures require disposable loopback PostgreSQL");
        }
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        UserAccount owner = createOwner(suffix);
        UserAccount customer = createCustomer(suffix, owner.getId());
        Long customerId = customer.getCustomer().getId();
        Long accountId = customer.getId();
        String ownerBearer = "Bearer " + tokens.issue(owner.getId(), owner.getCredentialVersion()).accessToken();
        String oldBearer = "Bearer " + authentication.login(new LoginRequest(customer.getUsername(), OLD_PASSWORD))
                .accessToken();
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

        mvc.perform(get("/api/customer/me").header("Authorization", oldBearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(OLD_EMAIL));
        mvc.perform(put("/api/v1/customers/{id}", customerId).header("Authorization", ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + NEW_EMAIL + "\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/customer/me").header("Authorization", oldBearer))
                .andExpect(status().isUnauthorized());
        mvc.perform(login(customer.getUsername(), OLD_PASSWORD)).andExpect(status().isUnauthorized());

        entityManager.flush();
        entityManager.clear();
        var revoked = entityManager.find(UserAccount.class, accountId);
        assertFalse(revoked.isEnabled());
        assertFalse(revoked.hasCustomerVerifiedIdentity());
        assertFalse(revoked.hasCustomerChosenPassword());
        assertFalse(revoked.getCustomer().isEmailVerified());
        assertFalse(revoked.getCustomer().isEmailConsent());

        when(delivery.available()).thenReturn(true);
        mvc.perform(post("/api/customer-accounts/{id}/verify-and-invite", accountId)
                        .header("Authorization", ownerBearer).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"caseReference\":\"REONBOARD-EMAIL\"}"))
                .andExpect(status().isAccepted());
        var token = ArgumentCaptor.forClass(String.class);
        verify(delivery).send(eq(NEW_EMAIL), eq("INITIAL_PASSWORD"), token.capture());

        mvc.perform(post("/api/auth/recovery/initial-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(token.getValue(), NEW_PASSWORD)))
                .andExpect(status().isAccepted());
        mvc.perform(login(customer.getUsername(), NEW_PASSWORD)).andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/customer-accounts/{id}/activate", accountId).header("Authorization", ownerBearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(true));

        String freshBearer = "Bearer " + authentication.login(new LoginRequest(customer.getUsername(), NEW_PASSWORD))
                .accessToken();
        mvc.perform(get("/api/customer/me").header("Authorization", freshBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(customerId))
                .andExpect(jsonPath("$.email").value(NEW_EMAIL));
        mvc.perform(get("/api/customer/me").header("Authorization", oldBearer))
                .andExpect(status().isUnauthorized());
        mvc.perform(login(customer.getUsername(), OLD_PASSWORD)).andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder login(String username, String password) {
        return post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password));
    }

    private UserAccount createOwner(String suffix) {
        var employee = new Employee();
        employee.setEmployeeCode("RE-O-" + suffix);
        employee.setNic("RE" + suffix);
        employee.setFirstName("Synthetic");
        employee.setLastName("Owner");
        employee.setPhone("0770000000");
        employee.setPosition(EmployeePosition.OWNER);
        entityManager.persist(employee);

        var owner = new UserAccount(employee, "reonboarding.owner." + suffix, "synthetic-hash");
        owner.assignRole(roles.findByCode("OWNER").orElseThrow());
        owner.enable();
        entityManager.persist(owner);
        return owner;
    }

    private UserAccount createCustomer(String suffix, Long ownerId) {
        var customer = new Customer();
        customer.setCustomerType(CustomerType.COMPANY);
        customer.setName("Synthetic Re-onboarding Customer");
        customer.setAddress("Synthetic Address");
        customer.setCity("Synthetic City");
        customer.setMobile("0770000000");
        customer.setEmail(OLD_EMAIL);
        customer.setEmailVerified(true);
        customer.setEmailConsent(true);
        entityManager.persist(customer);

        var account = UserAccount.customer(customer, "reonboarding.customer." + suffix, "synthetic-placeholder",
                roles.findByCode("CUSTOMER").orElseThrow());
        Instant now = Instant.now();
        account.recordCustomerIdentityProof(ownerId, "PREVIOUS-PROOF", OLD_EMAIL, now);
        account.setCustomerInitialPassword(passwords.encode(OLD_PASSWORD), now);
        account.enable();
        entityManager.persist(account);
        entityManager.flush();
        return account;
    }
}
