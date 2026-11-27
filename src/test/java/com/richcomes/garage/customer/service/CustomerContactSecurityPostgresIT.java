package com.richcomes.garage.customer.service;

import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.repository.RoleRepository;
import com.richcomes.garage.auth.repository.UserAccountRepository;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.AccessTokenService;

import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.customer.repository.CustomerRepository;

import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.employee.entity.EmployeePosition;
import com.richcomes.garage.employee.repository.EmployeeRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("isolated-pg")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(
        named = "RICHCOMES_LOCAL_PG_TESTS",
        matches = "YES"
)
class CustomerContactSecurityPostgresIT {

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

        UserAccount account = loadAccount(fixture);

        assertFalse(account.isEnabled());
        assertFalse(account.hasCustomerVerifiedIdentity());
        assertFalse(account.hasCustomerChosenPassword());

        assertNull(account.getRecoveryEmail());

        assertEquals(
                fixture.version() + 1,
                account.getCredentialVersion()
        );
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

        return sql.queryForObject("""
                SELECT count(*)
                FROM garage.recovery_challenges
                WHERE account_id = ?
                """,
                Integer.class,
                fixture.accountId()
        );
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
}