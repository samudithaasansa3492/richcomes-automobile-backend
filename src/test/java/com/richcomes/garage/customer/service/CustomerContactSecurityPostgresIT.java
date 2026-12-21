package com.richcomes.garage.customer.service;

import com.richcomes.garage.auth.dto.CustomerAccountCreateRequest;
import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.exception.AccountOperationException;
import com.richcomes.garage.auth.recovery.RecoveryDelivery;
import com.richcomes.garage.auth.recovery.RecoveryFailure;
import com.richcomes.garage.auth.recovery.RecoveryService;
import com.richcomes.garage.auth.repository.RoleRepository;
import com.richcomes.garage.auth.repository.UserAccountRepository;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.AccessTokenService;
import com.richcomes.garage.auth.service.CustomerAccountService;

import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.customer.repository.CustomerRepository;

import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.employee.entity.EmployeePosition;
import com.richcomes.garage.employee.repository.EmployeeRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "CUSTOMER_ONBOARDING_ENABLED=true")
@ActiveProfiles("isolated-pg")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(
        named = "RICHCOMES_LOCAL_PG_TESTS",
        matches = "YES"
)
class CustomerContactSecurityPostgresIT {

    private static final String ACCOUNT_CREATED = "CUSTOMER_ACCOUNT_CREATED_DISABLED";
    private static final String IDENTITY_REVOKED = "CUSTOMER_EMAIL_CHANGED_IDENTITY_REVOKED";
    private static final String RECOVERY_REQUESTED = "RESET_PASSWORD_REQUESTED";
    private static final String PASSWORD_RECOVERED = "PASSWORD_RECOVERED_TOKENS_REVOKED";
    private static final String RECOVERED_PASSWORD = "synthetic recovery replacement password";
    private static final String INVITATION_REQUESTED = "INITIAL_PASSWORD_REQUESTED";
    private static final String PASSWORD_ESTABLISHED = "CUSTOMER_PASSWORD_ESTABLISHED";
    private static final String ACCOUNT_ACTIVATED = "CUSTOMER_ACCOUNT_ACTIVATED";
    private static final String CHOSEN_PASSWORD = "synthetic customer chosen password";

    private static final String OLD_EMAIL =
            "old@example.invalid";

    private static final String NEW_EMAIL =
            "new@example.invalid";

    private static final String OLD_MOBILE =
            "0700000000";

    private static final String NEW_MOBILE =
            "0710000000";

    // Track synthetic OWNER accounts created by each test.

    private final List<Long> createdOwnerIds =
            new ArrayList<>();

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate sql;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private CustomerAccountService customerAccounts;

    @Autowired
    private RecoveryService recovery;

    @Autowired
    private PasswordEncoder passwords;

    @MockitoBean(enforceOverride = true)
    private RecoveryDelivery recoveryDelivery;

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private EmployeeRepository employees;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private AccessTokenService tokenService;

    @Autowired
    private MockMvc mvc;

    // -----------------------------------------
    // Database safety check
    // -----------------------------------------

    @BeforeEach
    void assertIsolatedPostgres() throws Exception {

        try (var connection = dataSource.getConnection()) {

            String url = connection.getMetaData().getURL();

            assertTrue(
                    url.matches(
                            "^jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/richcomes_context(?:\\?.*)?$"
                    ),
                    "Refusing test outside disposable PostgreSQL"
            );
        }
    }

    // -----------------------------------------
    // Synthetic OWNER fixture cleanup
    // -----------------------------------------

    @AfterEach
    void cleanupSyntheticOwners() throws Exception {

        if (createdOwnerIds.isEmpty()) {
            return;
        }

        // Verify the database before performing cleanup.
        assertIsolatedPostgres();

        for (Long ownerId : createdOwnerIds) {

            sql.update("""
                    UPDATE garage.user_accounts
                    SET enabled = false
                    WHERE id = ?
                    """,
                    ownerId
            );
        }

        createdOwnerIds.clear();
    }

    // -----------------------------------------
    // Test 01
    // Email change and identity revocation
    // -----------------------------------------

    @Test
    void emailChangeRevokesIdentityAndResetsEmailFlags()
            throws Exception {

        Fixture fixture = createFixture(true);

        String bearer = customerBearer(fixture);

        mvc.perform(get("/api/customer/me")
                        .header("Authorization", bearer))
                .andExpect(status().isOk());

        customerService.updateCustomer(
                fixture.customerId(),
                emailRequest(NEW_EMAIL),
                fixture.actor()
        );

        Customer customer = loadCustomer(fixture);

        assertEquals(NEW_EMAIL, customer.getEmail());

        assertFalse(customer.isEmailVerified());
        assertFalse(customer.isEmailConsent());

        assertTrue(customer.isMobileVerified());
        assertTrue(customer.isSmsConsent());

        assertRevoked(fixture);

        assertEquals(0, challengeCount(fixture));
        assertEquals(1, auditCount(fixture));

        mvc.perform(get("/api/customer/me")
                        .header("Authorization", bearer))
                .andExpect(status().isUnauthorized());
    }

    // -----------------------------------------
    // Test 02
    // Mobile-only change
    // -----------------------------------------

    @Test
    void mobileOnlyChangePreservesAccountIdentity() {

        Fixture fixture = createFixture(true);

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setMobile(NEW_MOBILE);

        customerService.updateCustomer(
                fixture.customerId(),
                request,
                fixture.actor()
        );

        Customer customer = loadCustomer(fixture);

        assertEquals(NEW_MOBILE, customer.getMobile());

        assertFalse(customer.isMobileVerified());
        assertFalse(customer.isSmsConsent());

        assertTrue(customer.isEmailVerified());
        assertTrue(customer.isEmailConsent());

        assertIdentityPreserved(fixture);
    }

    // -----------------------------------------
    // Test 03
    // Normalized email no-op
    // -----------------------------------------

    @Test
    void normalizedEmailNoOpPreservesIdentity() {

        Fixture fixture = createFixture(true);

        customerService.updateCustomer(
                fixture.customerId(),
                emailRequest("  OLD@EXAMPLE.INVALID  "),
                fixture.actor()
        );

        Customer customer = loadCustomer(fixture);

        assertEquals(OLD_EMAIL, customer.getEmail());

        assertTrue(customer.isEmailVerified());
        assertTrue(customer.isEmailConsent());

        assertIdentityPreserved(fixture);
    }

    // -----------------------------------------
    // Test 04
    // Email removal
    // -----------------------------------------

    @Test
    void emailRemovalRevokesIdentity() {

        Fixture fixture = createFixture(true);

        customerService.updateCustomer(
                fixture.customerId(),
                emailRequest(""),
                fixture.actor()
        );

        Customer customer = loadCustomer(fixture);

        assertNull(customer.getEmail());

        assertFalse(customer.isEmailVerified());
        assertFalse(customer.isEmailConsent());

        assertRevoked(fixture);

        assertEquals(0, challengeCount(fixture));
        assertEquals(1, auditCount(fixture));
    }

    // -----------------------------------------
    // Test 05
    // Customer without linked account
    // -----------------------------------------

    @Test
    void emailChangeWorksWithoutLinkedAccount() {

        Fixture fixture = createFixture(false);

        customerService.updateCustomer(
                fixture.customerId(),
                emailRequest(NEW_EMAIL),
                fixture.actor()
        );

        Customer customer = loadCustomer(fixture);

        assertEquals(NEW_EMAIL, customer.getEmail());

        assertFalse(customer.isEmailVerified());
        assertFalse(customer.isEmailConsent());
    }

    // -----------------------------------------
    // Test 06
    // Both contacts changed
    // -----------------------------------------

    @Test
    void bothContactChangesResetAllSecurityFlags() {

        Fixture fixture = createFixture(true);

        CustomerUpdateRequest request =
                emailRequest(NEW_EMAIL);

        request.setMobile(NEW_MOBILE);

        customerService.updateCustomer(
                fixture.customerId(),
                request,
                fixture.actor()
        );

        Customer customer = loadCustomer(fixture);

        assertEquals(NEW_EMAIL, customer.getEmail());
        assertEquals(NEW_MOBILE, customer.getMobile());

        assertFalse(customer.isEmailVerified());
        assertFalse(customer.isEmailConsent());
        assertFalse(customer.isMobileVerified());
        assertFalse(customer.isSmsConsent());

        assertRevoked(fixture);
    }

    // -----------------------------------------
    // Test 07
    // Actual transaction rollback
    // -----------------------------------------

    @Test
    void transactionRollbackRestoresCustomerAndAccount()
            throws Exception {

        Fixture fixture = createFixture(true);

        String bearer = customerBearer(fixture);

        TransactionTemplate tx =
                new TransactionTemplate(transactions);

        tx.executeWithoutResult(status -> {

            CustomerUpdateRequest request =
                    emailRequest(NEW_EMAIL);

            request.setMobile(NEW_MOBILE);

            customerService.updateCustomer(
                    fixture.customerId(),
                    request,
                    fixture.actor()
            );

            customers.flush();

            status.setRollbackOnly();
        });

        Customer customer = loadCustomer(fixture);

        assertEquals(OLD_EMAIL, customer.getEmail());
        assertEquals(OLD_MOBILE, customer.getMobile());

        assertTrue(customer.isEmailVerified());
        assertTrue(customer.isEmailConsent());
        assertTrue(customer.isMobileVerified());
        assertTrue(customer.isSmsConsent());

        assertIdentityPreserved(fixture);

        mvc.perform(get("/api/customer/me")
                        .header("Authorization", bearer))
                .andExpect(status().isOk());
    }

    // -----------------------------------------
    // Test 08
    // A -> B -> A identity protection
    // -----------------------------------------

    @Test
    void changingEmailBackDoesNotRestoreOldIdentity()
            throws Exception {

        Fixture fixture = createFixture(true);

        String bearer = customerBearer(fixture);

        customerService.updateCustomer(
                fixture.customerId(),
                emailRequest(NEW_EMAIL),
                fixture.actor()
        );

        customerService.updateCustomer(
                fixture.customerId(),
                emailRequest(OLD_EMAIL),
                fixture.actor()
        );

        Customer customer = loadCustomer(fixture);

        assertEquals(OLD_EMAIL, customer.getEmail());

        assertFalse(customer.isEmailVerified());
        assertFalse(customer.isEmailConsent());

        UserAccount account = loadAccount(fixture);

        assertFalse(account.isEnabled());
        assertFalse(account.hasCustomerVerifiedIdentity());
        assertFalse(account.hasCustomerChosenPassword());

        assertEquals(
                fixture.version() + 2,
                account.getCredentialVersion()
        );

        assertEquals(0, challengeCount(fixture));
        assertEquals(2, auditCount(fixture));

        mvc.perform(get("/api/customer/me")
                        .header("Authorization", bearer))
                .andExpect(status().isUnauthorized());
    }

    // -----------------------------------------
    // Test 09
    // Authenticated OWNER HTTP update
    // -----------------------------------------

    @Test
    void authenticatedOwnerCanUpdateCustomerThroughHttp()
            throws Exception {

        Fixture fixture = createFixture(true);

        String ownerBearer = "Bearer "
                + tokenService.issue(
                fixture.actor().accountId()
        ).accessToken();

        mvc.perform(put(
                        "/api/v1/customers/{id}",
                        fixture.customerId()
                )
                        .header("Authorization", ownerBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "new@example.invalid",
                                  "mobile": "0710000000"
                                }
                                """))
                .andExpect(status().isOk());

        Customer customer = loadCustomer(fixture);

        assertEquals(NEW_EMAIL, customer.getEmail());
        assertEquals(NEW_MOBILE, customer.getMobile());

        assertFalse(customer.isEmailVerified());
        assertFalse(customer.isEmailConsent());
        assertFalse(customer.isMobileVerified());
        assertFalse(customer.isSmsConsent());

        assertRevoked(fixture);
    }

    // -----------------------------------------
    // Test 10
    // Unauthorized CUSTOMER HTTP update
    // -----------------------------------------

    @Test
    void customerCannotUseStaffContactUpdateEndpoint()
            throws Exception {

        Fixture fixture = createFixture(true);

        mvc.perform(put(
                        "/api/v1/customers/{id}",
                        fixture.customerId()
                )
                        .header(
                                "Authorization",
                                customerBearer(fixture)
                        )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "new@example.invalid"
                                }
                                """))
                .andExpect(status().isForbidden());

        assertEquals(
                OLD_EMAIL,
                loadCustomer(fixture).getEmail()
        );

        assertIdentityPreserved(fixture);
    }

    // -----------------------------------------
    // Test 11 - CT-01
    // Concurrent email updates
    // -----------------------------------------

    @Test
    void concurrentEmailUpdatesPreserveSecurityState()
            throws Exception {

        Fixture fixture = createFixture(true);

        String bearer = customerBearer(fixture);

        String secondEmail = "second@example.invalid";

        // Verify the original JWT is valid.

        mvc.perform(get("/api/customer/me")
                        .header("Authorization", bearer))
                .andExpect(status().isOk());

        var executor = Executors.newFixedThreadPool(2);

        var start = new CyclicBarrier(2);

        try {

            Future<?> first = executor.submit(() -> {

                start.await(10, TimeUnit.SECONDS);

                customerService.updateCustomer(
                        fixture.customerId(),
                        emailRequest(NEW_EMAIL),
                        fixture.actor()
                );

                return null;
            });

            Future<?> second = executor.submit(() -> {

                start.await(10, TimeUnit.SECONDS);

                customerService.updateCustomer(
                        fixture.customerId(),
                        emailRequest(secondEmail),
                        fixture.actor()
                );

                return null;
            });

            // Both transactions must complete successfully.

            first.get(20, TimeUnit.SECONDS);
            second.get(20, TimeUnit.SECONDS);

        } finally {

            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            10, TimeUnit.SECONDS
                    ),
                    "Concurrent test workers did not terminate"
            );
        }

        Customer customer = loadCustomer(fixture);

        // Either transaction may commit last.

        assertTrue(
                NEW_EMAIL.equals(customer.getEmail())
                        || secondEmail.equals(customer.getEmail())
        );

        assertFalse(customer.isEmailVerified());
        assertFalse(customer.isEmailConsent());

        // Mobile security must remain unchanged.

        assertEquals(OLD_MOBILE, customer.getMobile());
        assertTrue(customer.isMobileVerified());
        assertTrue(customer.isSmsConsent());

        UserAccount account = loadAccount(fixture);

        assertFalse(account.isEnabled());
        assertFalse(account.hasCustomerVerifiedIdentity());
        assertFalse(account.hasCustomerChosenPassword());

        assertNull(account.getRecoveryEmail());

        assertEquals(
                fixture.version() + 2,
                account.getCredentialVersion()
        );

        assertEquals(0, challengeCount(fixture));

        assertEquals(2, auditCount(fixture));

        // The original JWT must no longer work.

        mvc.perform(get("/api/customer/me")
                        .header("Authorization", bearer))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void secondEmailUpdateWaitsForFirstCommitAndRevokesAgain() throws Exception {
        Fixture fixture = createFixture(true);
        String secondEmail = "second@example.invalid";
        String bearer = customerBearer(fixture);
        mvc.perform(get("/api/customer/me").header("Authorization", bearer)).andExpect(status().isOk());

        assertSecondWaitsForFirst(
                () -> customerService.updateCustomer(fixture.customerId(), emailRequest(NEW_EMAIL), fixture.actor()),
                () -> customerService.updateCustomer(fixture.customerId(), emailRequest(secondEmail), fixture.actor()));

        assertUpdatedEmail(fixture, secondEmail);
        assertClearedIdentity(loadAccount(fixture), fixture.version() + 2);
        assertEquals(0, challengeCount(fixture));
        assertAuditCodes(fixture.accountId(), IDENTITY_REVOKED, IDENTITY_REVOKED);
        mvc.perform(get("/api/customer/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());
    }

    @Test
    void registrationBeforeEmailUpdateLeavesOneRevokedAccount() throws Exception {
        Fixture fixture = createFixture(false);
        var request = new CustomerAccountCreateRequest(fixture.customerId(), uniqueUsername("registration"));

        assertSecondWaitsForFirst(
                () -> assertFalse(customerAccounts.register(request, fixture.actor()).enabled()),
                () -> customerService.updateCustomer(fixture.customerId(), emailRequest(NEW_EMAIL), fixture.actor()));

        UserAccount account = assertRegistrationState(fixture, request, 1);
        assertAuditCodes(account.getId(), ACCOUNT_CREATED, IDENTITY_REVOKED);
    }

    @Test
    void emailUpdateBeforeRegistrationLeavesOneUnverifiedAccount() throws Exception {
        Fixture fixture = createFixture(false);
        var request = new CustomerAccountCreateRequest(fixture.customerId(), uniqueUsername("registration"));

        assertSecondWaitsForFirst(
                () -> customerService.updateCustomer(fixture.customerId(), emailRequest(NEW_EMAIL), fixture.actor()),
                () -> assertFalse(customerAccounts.register(request, fixture.actor()).enabled()));

        UserAccount account = assertRegistrationState(fixture, request, 0);
        assertAuditCodes(account.getId(), ACCOUNT_CREATED);
    }

    private UserAccount assertRegistrationState(Fixture fixture, CustomerAccountCreateRequest request, long version) {
        assertUpdatedEmail(fixture, NEW_EMAIL);
        UserAccount account = accounts.findByUsername(request.username()).orElseThrow();
        assertEquals(fixture.customerId(), account.getCustomer().getId());
        assertEquals(1, sql.queryForObject("SELECT count(*) FROM garage.user_accounts WHERE customer_id = ?",
                Integer.class, fixture.customerId()));
        assertClearedIdentity(account, version);
        assertEquals(0, challengeCount(account.getId()));

        var duplicate = new CustomerAccountCreateRequest(fixture.customerId(), uniqueUsername("duplicate"));
        var conflict = assertThrows(AccountOperationException.class,
                () -> customerAccounts.register(duplicate, fixture.actor()));
        assertEquals(AccountOperationException.Code.CUSTOMER_ALREADY_HAS_ACCOUNT, conflict.getCode());
        assertActivationRequiresProof(account.getId(), fixture.actor());
        return account;
    }

    private void assertActivationRequiresProof(Long accountId, AccountPrincipal actor) {
        var failure = assertThrows(AccountOperationException.class, () -> customerAccounts.activate(accountId, actor));
        assertEquals(AccountOperationException.Code.CUSTOMER_VERIFICATION_REQUIRED, failure.getCode());
    }

    @Test
    void recoveryBeforeEmailUpdateCannotPreserveRecoveredCredentials() throws Exception {
        Fixture fixture = createFixture(true);
        String bearer = customerBearer(fixture);
        mvc.perform(get("/api/customer/me").header("Authorization", bearer)).andExpect(status().isOk());
        String token = issueRecoveryToken(fixture);

        assertSecondWaitsForFirst(
                () -> {
                    recovery.reset(token, RECOVERED_PASSWORD);
                    UserAccount recovered = loadAccount(fixture);
                    assertTrue(recovered.isEnabled());
                    assertTrue(passwords.matches(RECOVERED_PASSWORD, recovered.getPasswordHash()));
                    assertEquals(fixture.version() + 1, recovered.getCredentialVersion());
                },
                () -> customerService.updateCustomer(fixture.customerId(), emailRequest(NEW_EMAIL), fixture.actor()));

        assertRecoveryRevoked(fixture, token, bearer, fixture.version() + 2);
        assertAuditCodes(fixture.accountId(), RECOVERY_REQUESTED, PASSWORD_RECOVERED, IDENTITY_REVOKED);
    }

    @Test
    void emailUpdateBeforeRecoveryRejectsInFlightRedemption() throws Exception {
        Fixture fixture = createFixture(true);
        String bearer = customerBearer(fixture);
        mvc.perform(get("/api/customer/me").header("Authorization", bearer)).andExpect(status().isOk());
        String token = issueRecoveryToken(fixture);

        var failure = assertThrows(ExecutionException.class, () -> assertSecondWaitsForFirst(
                () -> customerService.updateCustomer(fixture.customerId(), emailRequest(NEW_EMAIL), fixture.actor()),
                () -> recovery.reset(token, RECOVERED_PASSWORD)));
        assertInstanceOf(RecoveryFailure.class, failure.getCause());

        assertRecoveryRevoked(fixture, token, bearer, fixture.version() + 1);
        assertAuditCodes(fixture.accountId(), RECOVERY_REQUESTED, IDENTITY_REVOKED);
    }

    private String issueRecoveryToken(Fixture fixture) {
        when(recoveryDelivery.available()).thenReturn(true);
        recovery.request(loadAccount(fixture).getUsername(), null);
        assertEquals(1, challengeCount(fixture));
        return deliveredToken("RESET_PASSWORD");
    }

    private String deliveredToken(String purpose) {
        var token = ArgumentCaptor.forClass(String.class);
        verify(recoveryDelivery).send(eq(OLD_EMAIL), eq(purpose), token.capture());
        return token.getValue();
    }

    private void assertRecoveryRevoked(Fixture fixture, String token, String bearer, long version) throws Exception {
        assertThrows(RecoveryFailure.class, () -> recovery.reset(token, RECOVERED_PASSWORD));
        assertUpdatedEmail(fixture, NEW_EMAIL);
        UserAccount account = loadAccount(fixture);
        assertClearedIdentity(account, version);
        assertFalse(passwords.matches(RECOVERED_PASSWORD, account.getPasswordHash()));
        assertEquals(0, challengeCount(fixture));
        mvc.perform(get("/api/customer/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());
    }

    @Test
    void activationBeforeEmailUpdateIsRevoked() throws Exception {
        ActivationFixture activation = prepareActivation();
        Fixture fixture = activation.account();

        assertSecondWaitsForFirst(
                () -> assertTrue(customerAccounts.activate(fixture.accountId(), fixture.actor()).enabled()),
                () -> customerService.updateCustomer(fixture.customerId(), emailRequest(NEW_EMAIL), fixture.actor()));

        assertActivationRevoked(activation);
        assertAuditCodes(fixture.accountId(),
                ACCOUNT_CREATED, INVITATION_REQUESTED, PASSWORD_ESTABLISHED, ACCOUNT_ACTIVATED, IDENTITY_REVOKED);
    }

    @Test
    void emailUpdateBeforeActivationRejectsPriorProofAndPassword() throws Exception {
        ActivationFixture activation = prepareActivation();
        Fixture fixture = activation.account();

        var failure = assertThrows(ExecutionException.class, () -> assertSecondWaitsForFirst(
                () -> customerService.updateCustomer(fixture.customerId(), emailRequest(NEW_EMAIL), fixture.actor()),
                () -> customerAccounts.activate(fixture.accountId(), fixture.actor())));
        var rejection = assertInstanceOf(AccountOperationException.class, failure.getCause());
        assertEquals(AccountOperationException.Code.CUSTOMER_VERIFICATION_REQUIRED, rejection.getCode());

        assertActivationRevoked(activation);
        assertAuditCodes(fixture.accountId(),
                ACCOUNT_CREATED, INVITATION_REQUESTED, PASSWORD_ESTABLISHED, IDENTITY_REVOKED);
    }

    private ActivationFixture prepareActivation() {
        Fixture customer = createFixture(false);
        var registration = new CustomerAccountCreateRequest(customer.customerId(), uniqueUsername("activation"));
        Long accountId = customerAccounts.register(registration, customer.actor()).accountId();
        when(recoveryDelivery.available()).thenReturn(true);
        customerAccounts.verifyAndInvite(accountId, "CASE-ACTIVATION", customer.actor());
        String invitation = deliveredToken("INITIAL_PASSWORD");
        recovery.setupInitialPassword(invitation, CHOSEN_PASSWORD);

        UserAccount account = accounts.findOneById(accountId).orElseThrow();
        assertFalse(account.isEnabled());
        assertTrue(account.hasCustomerVerifiedIdentity());
        assertTrue(account.hasCustomerChosenPassword());
        assertTrue(passwords.matches(CHOSEN_PASSWORD, account.getPasswordHash()));
        assertEquals(2, account.getCredentialVersion());
        assertEquals(0, challengeCount(accountId));
        return new ActivationFixture(
                new Fixture(customer.customerId(), accountId, account.getCredentialVersion(), customer.actor()),
                invitation);
    }

    private void assertActivationRevoked(ActivationFixture activation) {
        Fixture fixture = activation.account();
        assertActivationRequiresProof(fixture.accountId(), fixture.actor());
        assertThrows(RecoveryFailure.class,
                () -> recovery.setupInitialPassword(activation.invitation(), CHOSEN_PASSWORD));
        assertUpdatedEmail(fixture, NEW_EMAIL);
        UserAccount account = loadAccount(fixture);
        assertClearedIdentity(account, fixture.version() + 1);
        assertFalse(passwords.matches(CHOSEN_PASSWORD, account.getPasswordHash()));
        assertEquals(0, challengeCount(fixture));
    }

    @Test
    void suspensionFirstKeepsContactUpdateAndSuspendedStatus() throws Exception {
        Fixture fixture = createFixture(true);
        String bearer = assertBearerInitiallyUsable(fixture);

        assertSecondWaitsForFirst(
                () -> {
                    customerService.suspendCustomer(fixture.customerId(), fixture.actor());
                    customers.flush();
                },
                () -> updateBothContacts(fixture));

        assertStatusAndContactSecurity(fixture, CustomerStatus.SUSPENDED, bearer);
    }

    @Test
    void suspensionAfterContactCommitPreservesContactSecurity() throws Exception {
        Fixture fixture = createFixture(true);
        String bearer = assertBearerInitiallyUsable(fixture);

        runAfterFirstCommit(
                () -> updateBothContacts(fixture),
                () -> customerService.suspendCustomer(
                        fixture.customerId(),
                        fixture.actor()
                )
        );

        assertStatusAndContactSecurity(fixture, CustomerStatus.SUSPENDED, bearer);
    }


    @Test
    void activationFirstKeepsContactUpdateAndActiveStatus() throws Exception {
        Fixture fixture = createFixture(true);
        String bearer = assertBearerInitiallyUsable(fixture);

        customerService.suspendCustomer(
                fixture.customerId(),
                fixture.actor()
        );

        assertEquals(
                CustomerStatus.SUSPENDED,
                loadCustomer(fixture).getStatus()
        );

        assertSecondWaitsForFirst(
                () -> {
                    customerService.activateCustomer(
                            fixture.customerId(),
                            fixture.actor()
                    );
                    customers.flush();
                },
                () -> updateBothContacts(fixture)
        );

        assertStatusAndContactSecurity(
                fixture,
                CustomerStatus.ACTIVE,
                bearer
        );
    }



    @Test
    void activationAfterContactCommitPreservesContactSecurity() throws Exception {
        Fixture fixture = createFixture(true);
        String bearer = assertBearerInitiallyUsable(fixture);

        customerService.suspendCustomer(
                fixture.customerId(),
                fixture.actor()
        );

        assertEquals(
                CustomerStatus.SUSPENDED,
                loadCustomer(fixture).getStatus()
        );

        runAfterFirstCommit(
                () -> updateBothContacts(fixture),
                () -> customerService.activateCustomer(
                        fixture.customerId(),
                        fixture.actor()
                )
        );

        assertStatusAndContactSecurity(
                fixture,
                CustomerStatus.ACTIVE,
                bearer
        );
    }


    @Test
    void contactFirstBlocksConcurrentSuspensionUntilContactCommit() throws Exception {
        Fixture fixture = createFixture(true);
        String bearer = assertBearerInitiallyUsable(fixture);

        // Unlike the post-commit ordering test, both transactions overlap.
        // The helper observes pg_blocking_pids before releasing the first.
        assertSecondWaitsForFirst(
                () -> updateBothContacts(fixture),
                () -> customerService.suspendCustomer(fixture.customerId(), fixture.actor())
        );

        assertStatusAndContactSecurity(fixture, CustomerStatus.SUSPENDED, bearer);
    }

    @Test
    void contactFirstBlocksConcurrentReactivationUntilContactCommit() throws Exception {
        Fixture fixture = createFixture(true);
        String bearer = assertBearerInitiallyUsable(fixture);
        customerService.suspendCustomer(fixture.customerId(), fixture.actor());
        assertEquals(CustomerStatus.SUSPENDED, loadCustomer(fixture).getStatus());

        assertSecondWaitsForFirst(
                () -> updateBothContacts(fixture),
                () -> customerService.activateCustomer(fixture.customerId(), fixture.actor())
        );

        assertStatusAndContactSecurity(fixture, CustomerStatus.ACTIVE, bearer);
    }

    private String assertBearerInitiallyUsable(Fixture fixture) throws Exception {
        String bearer = customerBearer(fixture);
        mvc.perform(get("/api/customer/me").header("Authorization", bearer)).andExpect(status().isOk());
        return bearer;
    }

    private void updateBothContacts(Fixture fixture) {
        CustomerUpdateRequest request = emailRequest(NEW_EMAIL);
        request.setMobile(NEW_MOBILE);
        customerService.updateCustomer(fixture.customerId(), request, fixture.actor());
    }

    private void assertStatusAndContactSecurity(Fixture fixture, CustomerStatus expectedStatus, String bearer) {
        Customer customer = loadCustomer(fixture);
        assertAll(
                () -> assertEquals(expectedStatus, customer.getStatus()),
                () -> assertEquals(NEW_EMAIL, customer.getEmail()),
                () -> assertEquals(NEW_MOBILE, customer.getMobile()),
                () -> assertFalse(customer.isEmailVerified(), "Email verification must be cleared"),
                () -> assertFalse(customer.isEmailConsent(), "Email consent must be cleared"),
                () -> assertFalse(customer.isMobileVerified(), "Mobile verification must be cleared"),
                () -> assertFalse(customer.isSmsConsent(), "SMS consent must be cleared"),
                () -> assertClearedIdentity(loadAccount(fixture),
                        fixture.version() + (expectedStatus == CustomerStatus.ACTIVE ? 3 : 2)),
                () -> assertEquals(0, challengeCount(fixture)),
                () -> {
                    if (expectedStatus == CustomerStatus.ACTIVE) {
                        assertAuditCodes(fixture.accountId(), IDENTITY_REVOKED,
                                "CUSTOMER_SUSPENSION_TOKENS_REVOKED", "CUSTOMER_REACTIVATION_TOKENS_REVOKED");
                    } else {
                        assertAuditCodes(fixture.accountId(), IDENTITY_REVOKED,
                                "CUSTOMER_SUSPENSION_TOKENS_REVOKED");
                    }
                },
                () -> assertBusinessStatusAudits(fixture, expectedStatus == CustomerStatus.ACTIVE ? 1 : 0, 1),
                () -> mvc.perform(get("/api/customer/me").header("Authorization", bearer))
                        .andExpect(status().isUnauthorized()));
    }

    private void assertBusinessStatusAudits(Fixture fixture, int activations, int suspensions) {
        assertEquals(activations, sql.queryForObject("""
                SELECT count(*) FROM garage.audit_logs
                WHERE entity_type = 'CUSTOMER' AND entity_id = ? AND actor_user_id = ?
                  AND action = 'CUSTOMER_ACTIVATED' AND old_value = 'SUSPENDED' AND new_value = 'ACTIVE'
                """, Integer.class, fixture.customerId(), fixture.actor().accountId()));
        assertEquals(suspensions, sql.queryForObject("""
                SELECT count(*) FROM garage.audit_logs
                WHERE entity_type = 'CUSTOMER' AND entity_id = ? AND actor_user_id = ?
                  AND action = 'CUSTOMER_SUSPENDED' AND old_value = 'ACTIVE' AND new_value = 'SUSPENDED'
                """, Integer.class, fixture.customerId(), fixture.actor().accountId()));
    }

    @Test
    void realLoginJwtCannotResurrectAfterLegacySuspensionAndReactivation() throws Exception {
        Fixture fixture = createFixture(true);
        String password = "synthetic status lifecycle password";
        String hash = passwords.encode(password);
        sql.update("UPDATE garage.user_accounts SET password_hash = ? WHERE id = ?", hash, fixture.accountId());
        String username = loadAccount(fixture).getUsername();
        String loginBody = "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
        String loginResponse = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String oldBearer = "Bearer " + com.jayway.jsonpath.JsonPath.<String>read(loginResponse, "$.accessToken");
        mvc.perform(get("/api/customer/me").header("Authorization", oldBearer)).andExpect(status().isOk());

        // Simulate a legacy status-only suspension that never revoked credentials.
        sql.update("UPDATE garage.customers SET status = 'SUSPENDED' WHERE id = ?", fixture.customerId());
        assertEquals(fixture.version(), loadAccount(fixture).getCredentialVersion());
        mvc.perform(get("/api/customer/me").header("Authorization", oldBearer)).andExpect(status().isUnauthorized());

        String ownerBearer = "Bearer " + tokenService.issue(fixture.actor().accountId()).accessToken();
        mvc.perform(patch("/api/v1/customers/{id}/activate", fixture.customerId())
                        .header("Authorization", ownerBearer)).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/customers/{id}/activate", fixture.customerId())
                        .header("Authorization", ownerBearer)).andExpect(status().isOk());
        assertEquals(CustomerStatus.ACTIVE, loadCustomer(fixture).getStatus());
        UserAccount account = loadAccount(fixture);
        assertEquals(fixture.version() + 1, account.getCredentialVersion());
        assertEquals(hash, account.getPasswordHash());
        assertTrue(account.isEnabled());
        assertTrue(account.hasCustomerVerifiedIdentity());
        assertTrue(account.hasCustomerChosenPassword());
        assertEquals(OLD_EMAIL, account.getRecoveryEmail());
        assertEquals(0, challengeCount(fixture));
        assertAuditCodes(fixture.accountId(), "CUSTOMER_REACTIVATION_TOKENS_REVOKED");
        assertBusinessStatusAudits(fixture, 1, 0);
        mvc.perform(get("/api/customer/me").header("Authorization", oldBearer)).andExpect(status().isUnauthorized());
        String freshResponse = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String freshBearer = "Bearer " + com.jayway.jsonpath.JsonPath.<String>read(freshResponse, "$.accessToken");
        mvc.perform(get("/api/customer/me").header("Authorization", freshBearer)).andExpect(status().isOk());
    }

    @Test
    void mandatoryBusinessAuditConstraintFailureRollsBackSuspension() throws Exception {
        Fixture fixture = createFixture(true);
        String bearer = assertBearerInitiallyUsable(fixture);
        assertIsolatedPostgres();
        // Only this synthetic customer/action is rejected; NOT VALID leaves prior rows untouched.
        sql.execute("ALTER TABLE garage.audit_logs ADD CONSTRAINT c01_test_reject_suspension "
                + "CHECK (NOT (entity_type = 'CUSTOMER' AND entity_id = " + fixture.customerId()
                + " AND action = 'CUSTOMER_SUSPENDED')) NOT VALID");
        try {
            RuntimeException failure = assertThrows(RuntimeException.class,
                    () -> customerService.suspendCustomer(fixture.customerId(), fixture.actor()));
            Throwable cause = failure;
            boolean constraintViolation = false;
            while (cause != null) {
                if (cause instanceof java.sql.SQLException exception
                        && "23514".equals(exception.getSQLState())
                        && exception.getMessage().contains("c01_test_reject_suspension")) {
                    constraintViolation = true;
                    break;
                }
                cause = cause.getCause();
            }
            assertTrue(constraintViolation, "Expected the deliberate PostgreSQL business audit constraint violation");
            assertEquals(CustomerStatus.ACTIVE, loadCustomer(fixture).getStatus());
            assertIdentityPreserved(fixture);
            assertAuditCodes(fixture.accountId());
            assertBusinessStatusAudits(fixture, 0, 0);
            mvc.perform(get("/api/customer/me").header("Authorization", bearer)).andExpect(status().isOk());
        } finally {
            sql.execute("ALTER TABLE garage.audit_logs DROP CONSTRAINT c01_test_reject_suspension");
        }
    }

    @Test
    void concurrentDuplicateSuspensionAndReactivationAreIdempotent() throws Exception {
        Fixture fixture = createFixture(true);
        String bearer = assertBearerInitiallyUsable(fixture);
        assertSecondWaitsForFirst(
                () -> customerService.suspendCustomer(fixture.customerId(), fixture.actor()),
                () -> customerService.suspendCustomer(fixture.customerId(), fixture.actor()));
        assertEquals(CustomerStatus.SUSPENDED, loadCustomer(fixture).getStatus());
        assertEquals(fixture.version() + 1, loadAccount(fixture).getCredentialVersion());
        assertBusinessStatusAudits(fixture, 0, 1);
        mvc.perform(get("/api/customer/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());

        assertSecondWaitsForFirst(
                () -> customerService.activateCustomer(fixture.customerId(), fixture.actor()),
                () -> customerService.activateCustomer(fixture.customerId(), fixture.actor()));
        assertEquals(CustomerStatus.ACTIVE, loadCustomer(fixture).getStatus());
        assertEquals(fixture.version() + 2, loadAccount(fixture).getCredentialVersion());
        assertEquals(0, challengeCount(fixture));
        assertAuditCodes(fixture.accountId(), "CUSTOMER_SUSPENSION_TOKENS_REVOKED",
                "CUSTOMER_REACTIVATION_TOKENS_REVOKED");
        assertBusinessStatusAudits(fixture, 1, 1);
        mvc.perform(get("/api/customer/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());
    }

    private void runAfterFirstCommit(Runnable first, Runnable second) throws Exception {
        var tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setTimeout(25);
        var firstCommitted = new CompletableFuture<Void>();
        var secondBackend = new CompletableFuture<Integer>();
        var executor = Executors.newSingleThreadExecutor();
        Future<?> worker = executor.submit(() -> tx.executeWithoutResult(status -> {
            secondBackend.complete(transactionBackend());
            firstCommitted.orTimeout(15, TimeUnit.SECONDS).join();
            second.run();
        }));

        try {
            tx.executeWithoutResult(status -> {
                assertNotEquals(transactionBackend(), awaitBackend(secondBackend),
                        "Operations must use separate PostgreSQL sessions");
                first.run();
            });
            firstCommitted.complete(null);
            worker.get(20, TimeUnit.SECONDS);
        } finally {
            firstCommitted.cancel(false);
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(15, TimeUnit.SECONDS), "Status update worker did not terminate");
        }
    }

    private void assertSecondWaitsForFirst(Runnable first, Runnable second) throws Exception {
        var tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setTimeout(25);
        var firstHoldingLocks = new CountDownLatch(1);
        var secondBackend = new CompletableFuture<Integer>();
        var executor = Executors.newSingleThreadExecutor();
        Future<?> worker = executor.submit(() -> {
            try {
                assertTrue(firstHoldingLocks.await(15, TimeUnit.SECONDS), "First operation never acquired its locks");
                tx.executeWithoutResult(status -> {
                    secondBackend.complete(transactionBackend());
                    second.run();
                });
            } catch (Exception | Error failure) {
                secondBackend.completeExceptionally(failure);
                throw failure;
            }
            return null;
        });

        try {
            tx.executeWithoutResult(status -> {
                int firstPid = transactionBackend();
                first.run();
                firstHoldingLocks.countDown();
                int secondPid = awaitBackend(secondBackend);
                assertNotEquals(firstPid, secondPid, "Operations must use separate PostgreSQL sessions");

                // Observe the wait on the first transaction's connection before letting it commit.
                await().alias("second PostgreSQL session blocked by the first").pollInSameThread()
                        .pollInterval(Duration.ofMillis(25)).atMost(Duration.ofSeconds(5))
                        .until(() -> worker.isDone() || Boolean.TRUE.equals(sql.queryForObject(
                                "SELECT ? = ANY(pg_blocking_pids(?))", Boolean.class, firstPid, secondPid)));
                assertWorkerWaiting(worker);
            });
            worker.get(20, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(15, TimeUnit.SECONDS), "Lock contention worker did not terminate");
        }
    }

    private static void assertWorkerWaiting(Future<?> worker) {
        if (worker.isDone()) {
            try {
                worker.get(0, TimeUnit.SECONDS);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while inspecting the second operation", failure);
            } catch (ExecutionException failure) {
                throw new AssertionError("Second operation failed before lock contention was observed", failure.getCause());
            } catch (TimeoutException failure) {
                throw new AssertionError("Could not retrieve the completed second operation", failure);
            }
            fail("Second operation completed before lock contention was observed");
        }
    }

    private int transactionBackend() {
        sql.execute("SET LOCAL lock_timeout = '12s'");
        sql.execute("SET LOCAL statement_timeout = '15s'");
        return sql.queryForObject("SELECT pg_backend_pid()", Integer.class);
    }

    private static int awaitBackend(CompletableFuture<Integer> backend) {
        try {
            return backend.get(5, TimeUnit.SECONDS);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for the second PostgreSQL session", failure);
        } catch (ExecutionException | TimeoutException failure) {
            throw new AssertionError("The second PostgreSQL session did not start", failure);
        }
    }

    // -----------------------------------------
    // Synthetic test fixtures
    // -----------------------------------------

    private Fixture createFixture(boolean linkedAccount) {

        TransactionTemplate tx =
                new TransactionTemplate(transactions);

        Fixture fixture = tx.execute(status -> {

            Employee employee = new Employee();

            String suffix = UUID.randomUUID()
                    .toString()
                    .substring(0, 12);

            employee.setEmployeeCode("SEC-O" + suffix);
            employee.setNic("SEC" + suffix);
            employee.setFirstName("Synthetic");
            employee.setLastName("Owner");
            employee.setPhone(OLD_MOBILE);
            employee.setPosition(EmployeePosition.OWNER);
            employee.setPaymentRate(BigDecimal.ZERO);

            employees.saveAndFlush(employee);

            UserAccount owner = new UserAccount(
                    employee,
                    uniqueUsername("owner"),
                    "synthetic-test-hash"
            );

            owner.assignRole(
                    roles.findByCode("OWNER").orElseThrow()
            );

            owner.enable();

            accounts.saveAndFlush(owner);

            AccountPrincipal actor =
                    AccountPrincipal.from(owner);

            Customer customer = new Customer();

            customer.setCustomerType(CustomerType.COMPANY);
            customer.setName("Synthetic Contact Customer");
            customer.setAddress("Synthetic Address");
            customer.setCity("Synthetic City");
            customer.setMobile(OLD_MOBILE);
            customer.setEmail(OLD_EMAIL);

            customer.setMobileVerified(true);
            customer.setSmsConsent(true);
            customer.setEmailVerified(true);
            customer.setEmailConsent(true);

            customers.saveAndFlush(customer);

            if (!linkedAccount) {

                return new Fixture(
                        customer.getId(),
                        null,
                        0L,
                        actor
                );
            }

            UserAccount account = UserAccount.customer(
                    customer,
                    uniqueUsername("contact"),
                    "synthetic-placeholder",
                    roles.findByCode("CUSTOMER").orElseThrow()
            );

            account.recordCustomerIdentityProof(
                    owner.getId(),
                    "CASE-CONTACT",
                    OLD_EMAIL,
                    Instant.now()
            );

            account.setCustomerInitialPassword(
                    "synthetic-customer-hash",
                    Instant.now()
            );

            account.verifyRecoveryEmail(OLD_EMAIL);

            account.enable();

            accounts.saveAndFlush(account);

            sql.update("""
                    INSERT INTO garage.recovery_challenges
                    (id, account_id, purpose, token_hash,
                     email, credential_version,
                     expires_at, consumed)
                    VALUES (
                        ?, ?, 'RESET_PASSWORD', ?, ?, ?,
                        CURRENT_TIMESTAMP + INTERVAL '15 minutes',
                        false
                    )
                    """,
                    UUID.randomUUID(),
                    account.getId(),
                    UUID.randomUUID().toString().replace("-", "")
                            + UUID.randomUUID().toString().replace("-", ""),
                    OLD_EMAIL,
                    account.getCredentialVersion()
            );

            return new Fixture(
                    customer.getId(),
                    account.getId(),
                    account.getCredentialVersion(),
                    actor
            );
        });

        assertNotNull(fixture);

        // Track only the successfully committed OWNER fixture.

        createdOwnerIds.add(fixture.actor().accountId());

        return fixture;
    }

    // -----------------------------------------
    // Assertion helpers
    // -----------------------------------------

    private void assertRevoked(Fixture fixture) {
        assertClearedIdentity(loadAccount(fixture), fixture.version() + 1);
    }

    private void assertClearedIdentity(UserAccount account, long version) {
        assertFalse(account.isEnabled());
        assertFalse(account.hasCustomerVerifiedIdentity());
        assertFalse(account.hasCustomerChosenPassword());

        assertNull(account.getRecoveryEmail());
        assertTrue(sql.queryForObject("""
                SELECT customer_verified_at IS NULL AND customer_verified_by IS NULL
                    AND customer_verification_ref IS NULL AND customer_verified_email IS NULL
                    AND customer_password_set_at IS NULL
                FROM garage.user_accounts WHERE id = ?
                """, Boolean.class, account.getId()));

        assertEquals(version, account.getCredentialVersion());
    }

    private void assertUpdatedEmail(Fixture fixture, String email) {
        Customer customer = loadCustomer(fixture);
        assertEquals(email, customer.getEmail());
        assertFalse(customer.isEmailVerified());
        assertFalse(customer.isEmailConsent());
        assertEquals(OLD_MOBILE, customer.getMobile());
        assertTrue(customer.isMobileVerified());
        assertTrue(customer.isSmsConsent());
    }

    private void assertIdentityPreserved(Fixture fixture) {

        UserAccount account = loadAccount(fixture);

        assertTrue(account.isEnabled());
        assertTrue(account.hasCustomerVerifiedIdentity());
        assertTrue(account.hasCustomerChosenPassword());

        assertEquals(
                OLD_EMAIL,
                account.getRecoveryEmail()
        );

        assertEquals(
                fixture.version(),
                account.getCredentialVersion()
        );

        assertEquals(1, challengeCount(fixture));
        assertEquals(0, auditCount(fixture));
    }

    private Customer loadCustomer(Fixture fixture) {

        return customers.findById(
                fixture.customerId()
        ).orElseThrow();
    }

    private UserAccount loadAccount(Fixture fixture) {

        return accounts.findOneById(
                fixture.accountId()
        ).orElseThrow();
    }

    private int challengeCount(Fixture fixture) {
        return challengeCount(fixture.accountId());
    }

    private int challengeCount(Long accountId) {
        return sql.queryForObject("""
                SELECT count(*)
                FROM garage.recovery_challenges
                WHERE account_id = ?
                """,
                Integer.class,
                accountId
        );
    }

    private void assertAuditCodes(Long accountId, String... expected) {
        assertEquals(Arrays.stream(expected).sorted().toList(), sql.queryForList("""
                SELECT event_code FROM garage.security_audit_events WHERE target_id = ? ORDER BY event_code
                """, String.class, accountId));
    }

    private int auditCount(Fixture fixture) {

        return sql.queryForObject("""
                SELECT count(*)
                FROM garage.security_audit_events
                WHERE target_id = ?
                AND event_code =
                    'CUSTOMER_EMAIL_CHANGED_IDENTITY_REVOKED'
                """,
                Integer.class,
                fixture.accountId()
        );
    }

    private CustomerUpdateRequest emailRequest(String email) {

        CustomerUpdateRequest request =
                new CustomerUpdateRequest();

        request.setEmail(email);

        return request;
    }

    private String customerBearer(Fixture fixture) {

        return "Bearer " + tokenService.issue(
                fixture.accountId(),
                fixture.version()
        ).accessToken();
    }

    private String uniqueUsername(String prefix) {

        return prefix + "." + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 14);
    }

    private record Fixture(
            Long customerId,
            Long accountId,
            long version,
            AccountPrincipal actor
    ) {}

    private record ActivationFixture(Fixture account, String invitation) {}
}
