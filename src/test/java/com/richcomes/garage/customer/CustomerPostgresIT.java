package com.richcomes.garage.customer;

import com.jayway.jsonpath.JsonPath;
import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.repository.RoleRepository;
import com.richcomes.garage.auth.repository.UserAccountRepository;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.AccessTokenService;
import com.richcomes.garage.customer.dto.CustomerUpdateRequest;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.repository.CustomerRepository;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.employee.entity.EmployeePosition;
import com.richcomes.garage.employee.repository.EmployeeRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("isolated-pg")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "RICHCOMES_LOCAL_PG_TESTS", matches = "YES")
class CustomerPostgresIT {
    private static final String CUSTOMERS = "/api/v1/customers";
    private static final String OLD_EMAIL = "old@example.invalid";
    private static final String NEW_EMAIL = "new@example.invalid";
    private static final String OLD_MOBILE = "0771234567";
    private static final String NEW_MOBILE = "0777654321";
    private static final String ORIGINAL_PASSWORD_HASH = "synthetic-customer-hash";

    @Autowired DataSource dataSource;
    @Autowired PlatformTransactionManager transactions;
    @Autowired EntityManager entityManager;
    @Autowired JdbcTemplate sql;
    @Autowired MockMvc mvc;
    @Autowired CustomerRepository customers;
    @Autowired CustomerService customerService;
    @Autowired EmployeeRepository employees;
    @Autowired UserAccountRepository accounts;
    @Autowired RoleRepository roles;
    @Autowired AccessTokenService tokens;

    @BeforeEach
    void requireDisposablePostgres() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertTrue(connection.getMetaData().getURL().matches(
                    "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/richcomes_context\\?sslmode=disable"));
        }
    }

    @Test
    void registersWithThreeFieldsAndPersistsAPartialEdit() throws Exception {
        String owner = bearer(createStaff(EmployeePosition.OWNER));
        assertEquals(0, sql.queryForObject("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'garage' AND table_name = 'customers'
                  AND column_name IN ('customer_type', 'city')
                """, Integer.class));

        var created = mvc.perform(post(CUSTOMERS).header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"  Synthetic Customer  ","mobile":" 0771234567 ","address":" 10 Main Street "}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Synthetic Customer"))
                .andExpect(jsonPath("$.mobile").value(OLD_MOBILE))
                .andExpect(jsonPath("$.address").value("10 Main Street"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.customerType").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.city").doesNotHaveJsonPath())
                .andReturn();
        Number id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        var before = customers.findById(id.longValue()).orElseThrow();
        assertNull(before.getNic());
        assertNull(before.getEmail());
        assertNull(before.getOfficeNumber());
        assertNull(before.getVatNumber());
        assertNull(before.getCreditLimit());
        assertFalse(before.isSmsConsent() || before.isMobileVerified()
                || before.isEmailConsent() || before.isEmailVerified());

        edit(id.longValue(), owner, """
                {"address":" 20 Second Street ","name":null}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerCode").value(before.getCustomerCode()))
                .andExpect(jsonPath("$.name").value("Synthetic Customer"))
                .andExpect(jsonPath("$.mobile").value(OLD_MOBILE))
                .andExpect(jsonPath("$.customerType").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.city").doesNotHaveJsonPath());
        assertEquals("20 Second Street", customers.findById(id.longValue()).orElseThrow().getAddress());
    }

    @Test
    void equivalentContactsPreserveFlagsAndMobileChangeResetsOnlySms() throws Exception {
        var owner = createStaff(EmployeePosition.OWNER);
        var fixture = createLinkedCustomer(owner.getId());
        String authorization = bearer(owner);

        edit(fixture.customerId(), authorization, """
                {"mobile":" 0771234567 ","email":" OLD@EXAMPLE.INVALID ","name":"Updated Name"}
                """).andExpect(status().isOk());
        var equivalent = customers.findById(fixture.customerId()).orElseThrow();
        assertEquals("Updated Name", equivalent.getName());
        assertEquals(OLD_MOBILE, equivalent.getMobile());
        assertEquals(OLD_EMAIL, equivalent.getEmail());
        assertTrue(equivalent.isSmsConsent() && equivalent.isMobileVerified());
        assertTrue(equivalent.isEmailConsent() && equivalent.isEmailVerified());
        assertIdentityIntact(fixture);

        edit(fixture.customerId(), authorization, """
                {"mobile":"0777654321"}
                """).andExpect(status().isOk());
        var changed = customers.findById(fixture.customerId()).orElseThrow();
        assertEquals(NEW_MOBILE, changed.getMobile());
        assertFalse(changed.isSmsConsent() || changed.isMobileVerified());
        assertEquals(OLD_EMAIL, changed.getEmail());
        assertTrue(changed.isEmailConsent() && changed.isEmailVerified());
        assertIdentityIntact(fixture);
        mvc.perform(get("/api/customer/me").header("Authorization", fixture.bearer()))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {NEW_EMAIL, ""})
    void ownerEmailChangeOrRemovalRevokesIdentityAndRollsBackAtomically(String newEmail) throws Exception {
        var owner = createStaff(EmployeePosition.OWNER);
        var cashier = createStaff(EmployeePosition.CASHIER);
        var fixture = createLinkedCustomer(owner.getId());
        String payload = "{\"email\":\"" + newEmail + "\"}";

        mvc.perform(put(CUSTOMERS + "/{id}", fixture.customerId())
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isUnauthorized());
        edit(fixture.customerId(), bearer(cashier), payload).andExpect(status().isForbidden());
        assertIdentityIntact(fixture);

        var request = new CustomerUpdateRequest();
        request.setEmail(newEmail);
        var actor = AccountPrincipal.from(accounts.findOneById(owner.getId()).orElseThrow());
        var failure = new IllegalStateException("Force rollback after the database writes");
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
                    customerService.updateCustomer(fixture.customerId(), request, actor);
                    entityManager.flush();
                    assertEquals(0, challengeCount(fixture.accountId()));
                    assertEquals(owner.getId(), auditActors(fixture.accountId()).getFirst());
                    assertFalse(customers.findById(fixture.customerId()).orElseThrow().isEmailVerified());
                    throw failure;
                })));

        var restored = customers.findById(fixture.customerId()).orElseThrow();
        assertEquals(OLD_EMAIL, restored.getEmail());
        assertTrue(restored.isEmailConsent() && restored.isEmailVerified());
        assertIdentityIntact(fixture);
        mvc.perform(get("/api/customer/me").header("Authorization", fixture.bearer()))
                .andExpect(status().isOk());

        edit(fixture.customerId(), bearer(owner), payload).andExpect(status().isOk());
        var committed = customers.findById(fixture.customerId()).orElseThrow();
        assertEquals(newEmail.isEmpty() ? null : newEmail, committed.getEmail());
        assertFalse(committed.isEmailConsent() || committed.isEmailVerified());
        assertTrue(committed.isSmsConsent() && committed.isMobileVerified());
        var account = accounts.findOneById(fixture.accountId()).orElseThrow();
        assertFalse(account.isEnabled());
        assertFalse(account.hasCustomerVerifiedIdentity());
        assertFalse(account.hasCustomerChosenPassword());
        assertNotEquals(ORIGINAL_PASSWORD_HASH, account.getPasswordHash());
        assertNull(account.getRecoveryEmail());
        assertEquals(fixture.version() + 1, account.getCredentialVersion());
        assertEquals(0, challengeCount(fixture.accountId()));
        assertEquals(List.of(owner.getId()), auditActors(fixture.accountId()));
        mvc.perform(get("/api/customer/me").header("Authorization", fixture.bearer()))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @EnumSource(CustomerStatus.class)
    void contactEditAndStatusChangeSerializeWithoutLosingResetFlags(CustomerStatus targetStatus) throws Exception {
        var owner = createStaff(EmployeePosition.OWNER);
        var fixture = createLinkedCustomer(owner.getId());
        if (targetStatus == CustomerStatus.ACTIVE) {
            customerService.suspendCustomer(fixture.customerId());
        }

        var request = new CustomerUpdateRequest();
        request.setMobile(NEW_MOBILE);
        request.setEmail(NEW_EMAIL);
        var actor = AccountPrincipal.from(accounts.findOneById(owner.getId()).orElseThrow());
        var tx = new TransactionTemplate(transactions);
        var contactLockAcquired = new CompletableFuture<Void>();
        var statusPid = new CompletableFuture<Integer>();
        try (var executor = Executors.newSingleThreadExecutor()) {
            var statusChange = CompletableFuture.runAsync(() -> {
                contactLockAcquired.orTimeout(10, TimeUnit.SECONDS).join();
                tx.executeWithoutResult(transaction -> {
                    statusPid.complete(sql.queryForObject("SELECT pg_backend_pid()", Integer.class));
                    if (targetStatus == CustomerStatus.SUSPENDED) {
                        customerService.suspendCustomer(fixture.customerId());
                    } else {
                        customerService.activateCustomer(fixture.customerId());
                    }
                });
            }, executor);

            tx.executeWithoutResult(transaction -> {
                customerService.updateCustomer(fixture.customerId(), request, actor);
                entityManager.flush();
                int contactPid = sql.queryForObject("SELECT pg_backend_pid()", Integer.class);
                contactLockAcquired.complete(null);
                awaitBlockedBy(statusPid.orTimeout(10, TimeUnit.SECONDS).join(), contactPid);
            });
            statusChange.get(10, TimeUnit.SECONDS);
        }

        var result = customers.findById(fixture.customerId()).orElseThrow();
        assertEquals(targetStatus, result.getStatus());
        assertEquals(NEW_MOBILE, result.getMobile());
        assertEquals(NEW_EMAIL, result.getEmail());
        assertFalse(result.isSmsConsent() || result.isMobileVerified());
        assertFalse(result.isEmailConsent() || result.isEmailVerified());
    }

    private void awaitBlockedBy(int waiterPid, int blockerPid) {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        do {
            if (Boolean.TRUE.equals(sql.queryForObject("SELECT ? = ANY(pg_blocking_pids(?))",
                    Boolean.class, blockerPid, waiterPid))) {
                return;
            }
            LockSupport.parkNanos(Duration.ofMillis(25).toNanos());
        } while (System.nanoTime() < deadline);
        fail("Status transaction did not wait for the contact transaction's customer row lock");
    }

    private ResultActions edit(Long id, String authorization, String payload) throws Exception {
        return mvc.perform(put(CUSTOMERS + "/{id}", id).header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON).content(payload));
    }

    private UserAccount createStaff(EmployeePosition position) {
        return new TransactionTemplate(transactions).execute(transaction -> {
            String suffix = UUID.randomUUID().toString().substring(0, 12);
            var employee = new Employee();
            employee.setEmployeeCode("CUS-" + suffix);
            employee.setNic("CUS" + suffix);
            employee.setFirstName("Synthetic");
            employee.setLastName(position.name());
            employee.setPhone(OLD_MOBILE);
            employee.setPosition(position);
            employee.setPaymentRate(BigDecimal.ZERO);
            var account = new UserAccount(employees.saveAndFlush(employee), "customer-test." + suffix, "test-hash");
            account.assignRole(roles.findByCode(position.name()).orElseThrow());
            account.enable();
            return accounts.saveAndFlush(account);
        });
    }

    private LinkedCustomer createLinkedCustomer(Long ownerId) {
        return new TransactionTemplate(transactions).execute(transaction -> {
            var customer = new Customer();
            customer.setName("Synthetic Linked Customer");
            customer.setAddress("10 Main Street");
            customer.setMobile(OLD_MOBILE);
            customer.setEmail(OLD_EMAIL);
            customer.setSmsConsent(true);
            customer.setMobileVerified(true);
            customer.setEmailConsent(true);
            customer.setEmailVerified(true);
            customers.saveAndFlush(customer);
            var account = UserAccount.customer(customer, "contact." + UUID.randomUUID(), "initial-placeholder",
                    roles.findByCode("CUSTOMER").orElseThrow());
            account.recordCustomerIdentityProof(ownerId, "CASE-CUSTOMER", OLD_EMAIL, Instant.now());
            account.setCustomerInitialPassword(ORIGINAL_PASSWORD_HASH, Instant.now());
            account.verifyRecoveryEmail(OLD_EMAIL);
            account.enable();
            accounts.saveAndFlush(account);
            sql.update("""
                    INSERT INTO garage.recovery_challenges
                        (id, account_id, purpose, token_hash, email, credential_version, expires_at, consumed)
                    VALUES (?, ?, 'RESET_PASSWORD', ?, ?, ?, CURRENT_TIMESTAMP + INTERVAL '15 minutes', false)
                    """, UUID.randomUUID(), account.getId(), "0".repeat(32) + UUID.randomUUID().toString().replace("-", ""),
                    OLD_EMAIL, account.getCredentialVersion());
            return new LinkedCustomer(customer.getId(), account.getId(), account.getCredentialVersion(), bearer(account));
        });
    }

    private void assertIdentityIntact(LinkedCustomer fixture) {
        var account = accounts.findOneById(fixture.accountId()).orElseThrow();
        assertTrue(account.isEnabled());
        assertTrue(account.hasCustomerVerifiedIdentity());
        assertTrue(account.hasCustomerChosenPassword());
        assertEquals(ORIGINAL_PASSWORD_HASH, account.getPasswordHash());
        assertEquals(OLD_EMAIL, account.getRecoveryEmail());
        assertEquals(fixture.version(), account.getCredentialVersion());
        assertEquals(1, challengeCount(fixture.accountId()));
        assertTrue(auditActors(fixture.accountId()).isEmpty());
    }

    private int challengeCount(Long accountId) {
        return sql.queryForObject("SELECT count(*) FROM garage.recovery_challenges WHERE account_id = ?",
                Integer.class, accountId);
    }

    private List<Long> auditActors(Long accountId) {
        return sql.queryForList("""
                SELECT actor_id FROM garage.security_audit_events
                WHERE target_id = ? AND event_code = 'CUSTOMER_EMAIL_CHANGED_IDENTITY_REVOKED'
                """, Long.class, accountId);
    }

    private String bearer(UserAccount account) {
        return "Bearer " + tokens.issue(account.getId(), account.getCredentialVersion()).accessToken();
    }

    private record LinkedCustomer(Long customerId, Long accountId, long version, String bearer) {}
}
