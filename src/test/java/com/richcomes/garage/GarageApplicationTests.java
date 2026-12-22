package com.richcomes.garage;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.audit.actor.AuditActor;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.history.integration.JobCompletionHistoryAdapter;
import com.richcomes.garage.history.dto.ServiceHistoryCreateRequest;
import com.richcomes.garage.history.service.ServiceHistoryService;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.repository.RoleRepository;
import com.richcomes.garage.auth.service.AccessTokenService;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.employee.entity.EmployeePosition;
import com.richcomes.garage.vehicle.entity.Vehicle;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.context.WebApplicationContext;

import javax.sql.DataSource;
import java.time.Instant;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("isolated-pg")
@EnabledIfEnvironmentVariable(named = "RICHCOMES_LOCAL_PG_TESTS", matches = "YES")
class GarageApplicationTests {
    @Autowired WebApplicationContext context;
    @Autowired EntityManager entityManager;
    @Autowired RoleRepository roles;
    @Autowired AccessTokenService tokens;
    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate sql;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JobCompletionHistoryAdapter historyAdapter;
    @Autowired ServiceHistoryService historyService;

    @Test
    void contextLoads() {}

    @Test
    void onlyNonSensitiveHealthProbesArePublic() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isUnauthorized());
    }

    @Test
    void recoveryPageAndAssetsAreAvailableWithoutAuthentication() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mvc.perform(get("/account-setup.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(content().string(containsString("account-setup.js")));
        mvc.perform(get("/account-setup.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("window.history.replaceState")));
        mvc.perform(get("/account-setup.css")).andExpect(status().isOk());
        mvc.perform(get("/other-secret-file.txt")).andExpect(status().isUnauthorized());
    }

    @Test
    @Transactional
    void customerVehicleListScopesRealDatabaseRowsAndKeepsStaffView() throws Exception {
        assertIsolatedPostgres();

        String suffix = UUID.randomUUID().toString().substring(0, 8);
        UserAccount owner = createVehicleListOwner(suffix);
        UserAccount first = createVehicleListCustomer("first." + suffix, owner.getId());
        UserAccount second = createVehicleListCustomer("second." + suffix, owner.getId());
        UserAccount empty = createVehicleListCustomer("empty." + suffix, owner.getId());
        Vehicle firstVehicle = persistVehicle(first.getCustomer(), "ZQA-9401");
        Vehicle secondVehicle = persistVehicle(second.getCustomer(), "ZQA-9402");
        entityManager.flush();
        entityManager.clear();

        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mvc.perform(get("/api/customer/vehicles").param("customerId", second.getCustomer().getId().toString())
                        .header("Authorization", vehicleListBearer(first)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("""
                        [{
                          "id": %d, "vehicleNumber": "ZQA-9401", "vehicleType": "Car",
                          "brand": "Fixture Brand", "model": "Fixture Model", "colour": "Blue", "status": "ACTIVE"
                        }]
                        """.formatted(firstVehicle.getId()), JsonCompareMode.STRICT));
        mvc.perform(get("/api/customer/vehicles").header("Authorization", vehicleListBearer(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(secondVehicle.getId()));
        mvc.perform(get("/api/customer/vehicles").header("Authorization", vehicleListBearer(empty)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));

        mvc.perform(get("/api/v1/vehicles/{id}", firstVehicle.getId()).header("Authorization", vehicleListBearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(first.getCustomer().getId()))
                .andExpect(jsonPath("$.engineNumber").value("synthetic-engine"));
        mvc.perform(get("/api/v1/vehicles/{id}", firstVehicle.getId()).header("Authorization", vehicleListBearer(first)))
                .andExpect(status().isForbidden());
    }

    @Test
    @Transactional
    void customerVehicleDetailReturnsOnlyOwnedVehicleAndConcealsOtherRows() throws Exception {
        assertIsolatedPostgres();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        UserAccount owner = createVehicleListOwner(suffix);
        UserAccount first = createVehicleListCustomer("first." + suffix, owner.getId());
        UserAccount second = createVehicleListCustomer("second." + suffix, owner.getId());
        Vehicle owned = persistVehicle(first.getCustomer(), "ZQA-9401");
        Vehicle other = persistVehicle(second.getCustomer(), "ZQA-9402");
        entityManager.flush();
        entityManager.clear();

        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String bearer = vehicleListBearer(first);
        mvc.perform(get("/api/customer/vehicles/{id}", owned.getId()).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("""
                        {
                          "id": %d, "vehicleNumber": "ZQA-9401", "vehicleType": "Car",
                          "brand": "Fixture Brand", "model": "Fixture Model", "colour": "Blue", "status": "ACTIVE"
                        }
                        """.formatted(owned.getId()), JsonCompareMode.STRICT));
        String nonOwnedBody = mvc.perform(get("/api/customer/vehicles/{id}", other.getId())
                        .param("customerId", second.getCustomer().getId().toString())
                        .header("Authorization", bearer))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/customer/vehicles/{id}", Long.MAX_VALUE).header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(content().string(nonOwnedBody));
    }

    @Test
    @Transactional
    void customerAppointmentListExcludesOtherCustomersAndUnlinkedGuests() throws Exception {
        assertIsolatedPostgres();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        UserAccount owner = createVehicleListOwner(suffix);
        UserAccount first = createVehicleListCustomer("first." + suffix, owner.getId());
        UserAccount second = createVehicleListCustomer("second." + suffix, owner.getId());
        UserAccount empty = createVehicleListCustomer("empty." + suffix, owner.getId());
        Vehicle owned = persistVehicle(first.getCustomer(), "ZQA-9401");
        Vehicle other = persistVehicle(second.getCustomer(), "ZQA-9402");
        Appointment appointment = persistAppointment(first.getCustomer(), owned, "ZQA-9401");
        Appointment otherAppointment = persistAppointment(second.getCustomer(), other, "ZQA-9402");
        persistAppointment(null, null, "ZQA-9401");
        entityManager.flush();
        entityManager.clear();

        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mvc.perform(get("/api/customer/appointments").param("customerId", second.getCustomer().getId().toString())
                        .header("Authorization", vehicleListBearer(first)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("""
                        [{"id": %d, "vehicleNumber": "ZQA-9401", "requestedDate": "2030-05-10",
                          "confirmedDate": "2030-05-11", "appointmentTime": "10:15:30", "status": "APPROVED"}]
                        """.formatted(appointment.getId()), JsonCompareMode.STRICT));
        mvc.perform(get("/api/customer/appointments").header("Authorization", vehicleListBearer(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(otherAppointment.getId()));
        mvc.perform(get("/api/customer/appointments").header("Authorization", vehicleListBearer(empty)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    @Test
    void authenticatedHistoryEntrypointsRequireRealEnclosingTransaction() throws Exception {
        assertIsolatedPostgres();
        assertThrows(IllegalTransactionStateException.class,
                () -> historyAdapter.createHistoryFromAuthenticatedJobCompletion(null, null));
        assertThrows(IllegalTransactionStateException.class,
                () -> historyService.recordHistoryFromAuthenticatedJobCompletion(
                        new ServiceHistoryCreateRequest(), 42L));
    }

    @Test
    void authenticatedHistoryAndAuditCommitAndRollbackTogetherInRealPostgres() throws Exception {
        assertIsolatedPostgres();
        assertEquals(38L, sql.queryForObject("""
                SELECT count(*) FROM public.flyway_schema_history
                WHERE success AND version IS NOT NULL
                """, Long.class));
        var tx = new TransactionTemplate(transactions);
        tx.setTimeout(30);
        var fixture = tx.execute(status -> {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            var owner = createVehicleListOwner(suffix);
            var customer = createVehicleListCustomer("history." + suffix, owner.getId());
            var vehicle = persistVehicle(customer.getCustomer(), "ZQH-9403");
            var technician = new Employee();
            technician.setEmployeeCode("HIST-T-" + suffix);
            technician.setNic("HST" + suffix);
            technician.setFirstName("Synthetic");
            technician.setLastName("Technician");
            technician.setPhone("0770000000");
            technician.setPosition(EmployeePosition.TECHNICIAN);
            entityManager.persist(technician);
            entityManager.flush();
            long jobId = sql.queryForObject("""
                    INSERT INTO garage.service_jobs (job_no, customer_id, vehicle_id, status, total_amount)
                    VALUES ('HIST-' || nextval('garage.service_job_number_seq'), ?, ?, 'IN_PROGRESS', 125.50) RETURNING id
                    """, Integer.class, customer.getCustomer().getId(), vehicle.getId());
            var request = new JobCompletionHistoryAdapter.JobCompletionRequest();
            request.setJobId(jobId);
            request.setVehicleId(vehicle.getId());
            request.setServiceDate(LocalDate.of(2026, 1, 15));
            request.setOdometer(12345);
            request.setSummary("Synthetic completed workshop service");
            request.setTechnicianId(technician.getId());
            request.setTotalCost(new BigDecimal("125.50"));
            return new HistoryFixture(owner.getId(),
                    AuditActor.fromAuthenticatedPrincipal(AccountPrincipal.from(owner)), request);
        });
        assertNotNull(fixture);
        try {
            assertHistoryNotWritten(fixture);
            // DDL belongs to this disposable transaction and rolls back with it.
            RuntimeException failure = assertThrows(RuntimeException.class,
                    () -> tx.executeWithoutResult(status -> {
                        sql.execute("SET LOCAL lock_timeout = '5s'");
                        sql.execute("SET LOCAL statement_timeout = '15s'");
                        sql.execute("ALTER TABLE garage.audit_logs ADD CONSTRAINT history_test_reject_audit "
                                + "CHECK (NOT (entity_type = 'SERVICE_HISTORY' AND actor_user_id = "
                                + fixture.ownerId() + ")) NOT VALID");
                        lockAndCompleteSyntheticJob(fixture.request().getJobId());
                        historyAdapter.createHistoryFromAuthenticatedJobCompletion(fixture.request(), fixture.actor());
                        entityManager.flush();
                    }));
            boolean actualConstraint = false;
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException exception && "23514".equals(exception.getSQLState())
                        && exception.getMessage().contains("history_test_reject_audit")) {
                    actualConstraint = true;
                    break;
                }
            }
            assertTrue(actualConstraint, "Expected actual PostgreSQL history audit constraint violation");
            assertHistoryNotWritten(fixture);
            assertEquals(0L, sql.queryForObject("""
                    SELECT count(*) FROM pg_catalog.pg_constraint
                    WHERE conname = 'history_test_reject_audit'
                    AND conrelid = 'garage.audit_logs'::regclass
                    """, Long.class));

            // Retry after rollback with the same persisted job and actual USER actor.
            Long historyId = tx.execute(status -> {
                lockAndCompleteSyntheticJob(fixture.request().getJobId());
                var saved = historyAdapter.createHistoryFromAuthenticatedJobCompletion(
                        fixture.request(), fixture.actor());
                entityManager.flush();
                return saved.getId();
            });
            assertNotNull(historyId);
            assertEquals("COMPLETED", sql.queryForObject(
                    "SELECT status FROM garage.service_jobs WHERE id = ?", String.class, fixture.request().getJobId()));
            assertEquals(1L, sql.queryForObject("""
                    SELECT count(*) FROM garage.service_history WHERE job_id = ? AND vehicle_id = ?
                        AND technician_id = ? AND odometer = 12345 AND total_cost = 125.50
                    """, Long.class, fixture.request().getJobId(), fixture.request().getVehicleId(),
                    fixture.request().getTechnicianId()));
            assertEquals(1L, sql.queryForObject("""
                    SELECT count(*) FROM garage.audit_logs
                    WHERE actor_user_id = ? AND action = 'CREATE' AND entity_type = 'SERVICE_HISTORY'
                      AND entity_id = ? AND summary = 'Service history created from authenticated job completion'
                    """, Long.class, fixture.ownerId(), historyId));
            // The new bridge rejects a second invocation; caller must handle legitimate replay.
            assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> {
                sql.queryForObject("SELECT id FROM garage.service_jobs WHERE id = ? FOR UPDATE",
                        Integer.class, fixture.request().getJobId());
                historyAdapter.createHistoryFromAuthenticatedJobCompletion(fixture.request(), fixture.actor());
            }));
            assertEquals(1L, sql.queryForObject(
                    "SELECT count(*) FROM garage.service_history WHERE job_id = ?", Long.class, fixture.request().getJobId()));
            assertEquals(1L, historyAuditCount(fixture.ownerId()));
        } finally {
            // Do not leave an active synthetic OWNER for the cashier fixture's fresh-owner checks.
            assertIsolatedPostgres();
            sql.update("UPDATE garage.user_accounts SET enabled = false WHERE id = ?", fixture.ownerId());
        }
    }

    private void lockAndCompleteSyntheticJob(Long jobId) {
        assertEquals(jobId.longValue(), sql.queryForObject(
                "SELECT id FROM garage.service_jobs WHERE id = ? FOR UPDATE", Integer.class, jobId).longValue());
        assertEquals(1, sql.update("""
                UPDATE garage.service_jobs SET status = 'COMPLETED'
                WHERE id = ? AND status = 'IN_PROGRESS'
                """, jobId));
    }

    private void assertHistoryNotWritten(HistoryFixture fixture) {
        assertEquals("IN_PROGRESS", sql.queryForObject(
                "SELECT status FROM garage.service_jobs WHERE id = ?", String.class, fixture.request().getJobId()));
        assertEquals(0L, sql.queryForObject(
                "SELECT count(*) FROM garage.service_history WHERE job_id = ?", Long.class, fixture.request().getJobId()));
        assertEquals(0L, historyAuditCount(fixture.ownerId()));
    }

    private long historyAuditCount(Long ownerId) {
        return sql.queryForObject("""
                SELECT count(*) FROM garage.audit_logs
                WHERE actor_user_id = ? AND entity_type = 'SERVICE_HISTORY'
                """, Long.class, ownerId);
    }

    private record HistoryFixture(Long ownerId, AuditActor actor,
            JobCompletionHistoryAdapter.JobCompletionRequest request) {}

    private void assertIsolatedPostgres() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertTrue(connection.getMetaData().getURL()
                    .matches("^jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/richcomes_context\\?sslmode=disable$"),
                    "Customer fixtures require disposable loopback PostgreSQL");
        }
    }

    private Appointment persistAppointment(Customer customer, Vehicle vehicle, String vehicleNumber) {
        var appointment = new Appointment();
        appointment.setCustomer(customer);
        appointment.setVehicle(vehicle);
        appointment.setCustomerName(customer == null ? "Synthetic Vehicle Customer" : customer.getName());
        appointment.setCustomerMobile("0770000000");
        appointment.setVehicleNumber(vehicleNumber);
        appointment.setRequestedDate(LocalDate.of(2030, 5, 10));
        appointment.setConfirmedDate(LocalDate.of(2030, 5, 11));
        appointment.setAppointmentTime(LocalTime.of(10, 15, 30));
        appointment.setContactedAt(LocalDate.of(2030, 5, 9).atTime(9, 0));
        appointment.setStatus(AppointmentStatus.APPROVED);
        appointment.setServiceDescription("Synthetic unapproved field");
        appointment.setStaffNotes("Synthetic internal note");
        entityManager.persist(appointment);
        return appointment;
    }

    private UserAccount createVehicleListOwner(String suffix) {
        var employee = new Employee();
        employee.setEmployeeCode("S03-O-" + suffix);
        employee.setNic("S03" + suffix);
        employee.setFirstName("Synthetic");
        employee.setLastName("Vehicle Owner");
        employee.setPhone("0770000000");
        employee.setPosition(EmployeePosition.OWNER);
        entityManager.persist(employee);

        var owner = new UserAccount(employee, "vehicle.owner." + suffix, "synthetic-hash");
        owner.assignRole(roles.findByCode("OWNER").orElseThrow());
        owner.enable();
        entityManager.persist(owner);
        return owner;
    }

    private UserAccount createVehicleListCustomer(String suffix, Long ownerId) {
        var customer = new Customer();
        customer.setCustomerType(CustomerType.COMPANY);
        customer.setName("Synthetic Vehicle Customer");
        customer.setAddress("Synthetic Address");
        customer.setCity("Synthetic City");
        customer.setMobile("0770000000");
        customer.setEmail("vehicle." + suffix + "@example.invalid");
        entityManager.persist(customer);

        var identity = UserAccount.customer(customer, "vehicle." + suffix, "synthetic-placeholder",
                roles.findByCode("CUSTOMER").orElseThrow());
        Instant now = Instant.now();
        identity.recordCustomerIdentityProof(ownerId, "VEHICLE-LIST", customer.getEmail(), now);
        identity.setCustomerInitialPassword("synthetic-hash", now);
        identity.enable();
        entityManager.persist(identity);
        return identity;
    }

    private Vehicle persistVehicle(Customer owner, String number) {
        var vehicle = new Vehicle();
        vehicle.setCustomer(owner);
        vehicle.setVehicleNumber(number);
        vehicle.setVehicleType("Car");
        vehicle.setBrand("Fixture Brand");
        vehicle.setModel("Fixture Model");
        vehicle.setColour("Blue");
        vehicle.setEngineNumber("synthetic-engine");
        vehicle.setChassisNumber("synthetic-chassis");
        vehicle.setTagNumber("synthetic-tag");
        entityManager.persist(vehicle);
        return vehicle;
    }

    private String vehicleListBearer(UserAccount identity) {
        return "Bearer " + tokens.issue(identity.getId(), identity.getCredentialVersion()).accessToken();
    }
}
