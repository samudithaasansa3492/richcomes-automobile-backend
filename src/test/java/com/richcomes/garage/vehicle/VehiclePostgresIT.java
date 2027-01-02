package com.richcomes.garage.vehicle;

import com.richcomes.garage.appointment.dto.AppointmentCreateRequest;
import com.richcomes.garage.appointment.service.AppointmentService;
import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.repository.PermissionRepository;
import com.richcomes.garage.auth.repository.RoleRepository;
import com.richcomes.garage.auth.repository.UserAccountRepository;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.auth.service.AccessTokenService;
import com.richcomes.garage.customer.repository.CustomerRepository;
import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.employee.entity.EmployeePosition;
import com.richcomes.garage.employee.repository.EmployeeRepository;
import com.richcomes.garage.vehicle.dto.VehicleCreateRequest;
import com.richcomes.garage.vehicle.dto.VehicleResponse;
import com.richcomes.garage.vehicle.dto.VehicleWithCustomerCreateRequest;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import com.richcomes.garage.vehicle.service.VehicleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("isolated-pg")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "RICHCOMES_LOCAL_PG_TESTS", matches = "YES")
class VehiclePostgresIT {
    private static final String ROUTE = "/api/v1/vehicles";
    private static final String MOBILE = "0771234567";
    private static final String NAME = "Synthetic Vehicle Customer";
    private static final AtomicInteger PLATES = new AtomicInteger();

    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate sql;
    @Autowired PlatformTransactionManager transactions;
    @Autowired VehicleService vehicles;
    @Autowired AppointmentService appointments;
    @Autowired MockMvc mvc;
    @Autowired EmployeeRepository employees;
    @Autowired UserAccountRepository accounts;
    @Autowired CustomerRepository customerRepository;
    @Autowired RoleRepository roles;
    @Autowired PermissionRepository permissions;
    @Autowired AccessTokenService tokens;
    @Autowired ObjectMapper json;

    @BeforeEach
    void requireLocalFixture() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertTrue(connection.getMetaData().getURL().matches(
                    "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/richcomes_context\\?sslmode=disable"));
        }
    }

    @Test
    void registersNormalizesAndSearchesWithLeastCustomerData() throws Exception {
        long ownerId = customer("ACTIVE");
        long suspendedId = customer("ACTIVE");
        String prefix = "QAA-07";
        var active = register(ownerId, " qaa - 0701 ");
        var inactive = register(ownerId, prefix + "02");
        var suspendedOwnerVehicle = register(suspendedId, prefix + "03");
        vehicles.deactivateVehicle(inactive.getId());
        sql.update("UPDATE garage.customers SET status='SUSPENDED' WHERE id=?", suspendedId);

        assertEquals(prefix + "01", active.getVehicleNumber());
        assertNull(active.getVehicleType());
        assertNull(active.getCurrentMileage());
        assertEquals(active.getId(), vehicles.getVehicleByNumber(" qaa - 0701 ").getId());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> register(ownerId, "QaA - 0701")).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> register(suspendedId, plate())).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> vehicles.activateVehicle(suspendedOwnerVehicle.getId())).getStatusCode());
        assertEquals(VehicleStatus.ACTIVE, vehicles.getVehicleById(suspendedOwnerVehicle.getId()).getStatus());

        String reader = staff("vehicle:read");
        mvc.perform(get(ROUTE + "/search").header("Authorization", reader).param("query", "aA - 07"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].customerId").value(ownerId))
                .andExpect(jsonPath("$[0].customerName").value(NAME))
                .andExpect(jsonPath("$[0].mobile").doesNotHaveJsonPath())
                .andExpect(jsonPath("$[0].email").doesNotHaveJsonPath());
        mvc.perform(get(ROUTE + "/search").header("Authorization", reader).param("query", "aA-07")
                        .param("context", "SUGGESTIONS"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(active.getId()));
        mvc.perform(get(ROUTE + "/search").header("Authorization", reader).param("query", NAME))
                .andExpect(status().isBadRequest());
        mvc.perform(patch(ROUTE + "/{id}/deactivate", active.getId()).header("Authorization", reader))
                .andExpect(status().isForbidden());
        mvc.perform(post(ROUTE).header("Authorization", staff("vehicle:create"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleNumber\":\"%s\",\"customerId\":%d}".formatted(plate(), ownerId)))
                .andExpect(status().isCreated());
    }

    @Test
    void updatesAndClearsOnlySuppliedFieldsAndReturnsPersistedTimestamp() throws Exception {
        long customer = customer("ACTIVE");
        String number = plate();
        var request = registration(customer, number);
        request.setVehicleType("Car");
        request.setBrand("Toyota");
        request.setCurrentMileage(120.5);
        request.setDeliveryDate(LocalDate.parse("2025-03-01"));
        var result = vehicles.createVehicle(request);
        String updater = staff("vehicle:update");
        var response = mvc.perform(put(ROUTE + "/{id}", result.getId()).header("Authorization", updater)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"model":" Updated ","vehicleType":"  ","deliveryDate":null,"currentMileage":null,
                                 "vehicleNumber":"ZZZ-9999","customerId":999999}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.brand").value("Toyota"))
                .andExpect(jsonPath("$.model").value("Updated"))
                .andExpect(jsonPath("$.vehicleType").isEmpty()).andExpect(jsonPath("$.deliveryDate").isEmpty())
                .andExpect(jsonPath("$.currentMileage").isEmpty())
                .andExpect(jsonPath("$.customerId").value(customer)).andExpect(jsonPath("$.vehicleNumber").value(number))
                .andReturn();
        var saved = vehicles.getVehicleById(result.getId());
        assertTrue(saved.getUpdatedAt().isAfter(result.getUpdatedAt()));
        var returned = json.readTree(response.getResponse().getContentAsString());
        assertEquals(saved.getUpdatedAt(), LocalDateTime.parse(returned.get("updatedAt").asText()));
    }

    @Test
    void combinedRegistrationEnforcesBothPermissionsAndCreatesNewCustomerEvenWithMatchingMobile() throws Exception {
        long existingCustomer = customer("ACTIVE");
        String number = plate();
        String minimal = withCustomer(number, NAME, false);
        mvc.perform(post(ROUTE + "/with-customer").contentType(MediaType.APPLICATION_JSON).content(minimal))
                .andExpect(status().isUnauthorized());
        for (String permission : Set.of("vehicle:create", "customer:register")) {
            mvc.perform(post(ROUTE + "/with-customer").header("Authorization", staff(permission))
                            .contentType(MediaType.APPLICATION_JSON).content(minimal))
                    .andExpect(status().isForbidden());
        }
        String registrar = staff("vehicle:create", "customer:register");
        if (legacyCustomerSchema()) {
            mvc.perform(post(ROUTE + "/with-customer").header("Authorization", registrar)
                            .contentType(MediaType.APPLICATION_JSON).content(minimal))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(ROUTE + "/with-customer").header("Authorization", registrar)
                        .contentType(MediaType.APPLICATION_JSON).content(withCustomer(number, NAME, legacyCustomerSchema())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.vehicleNumber").value(number));
        long createdCustomer = vehicles.getVehicleByNumber(number).getCustomerId();
        assertNotEquals(existingCustomer, createdCustomer);
        assertEquals(MOBILE, sql.queryForObject("SELECT mobile FROM garage.customers WHERE id=?", String.class, createdCustomer));
    }

    @Test
    void rollsBackCustomerWhenVehicleInsertFails() throws Exception {
        String name = "Rollback Vehicle Customer " + UUID.randomUUID();
        String number = plate();
        var request = json.readValue(withCustomer(number, name, legacyCustomerSchema()), VehicleWithCustomerCreateRequest.class);
        request.setBrand("a".repeat(61));
        assertThrows(DataIntegrityViolationException.class, () -> vehicles.createVehicleWithCustomer(request));
        assertEquals(0, sql.queryForObject("SELECT count(*) FROM garage.customers WHERE name=?", Integer.class, name));
        assertEquals(0, sql.queryForObject("SELECT count(*) FROM garage.vehicles WHERE vehicle_number=?", Integer.class, number));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void databaseUniqueConstraintRejectsConcurrentNormalizedDuplicate(boolean combinedLoser) throws Exception {
        long customer = customer("ACTIVE");
        String number = plate();
        String duplicateNumber = number.toLowerCase(Locale.ROOT);
        String customerName = "Duplicate Vehicle Customer " + UUID.randomUUID();
        var combined = json.readValue(withCustomer(duplicateNumber, customerName, legacyCustomerSchema()),
                VehicleWithCustomerCreateRequest.class);
        Runnable duplicate = combinedLoser ? () -> vehicles.createVehicleWithCustomer(combined)
                : () -> register(customer, duplicateNumber);
        var error = race(() -> register(customer, number), duplicate);
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals("Vehicle number already exists", error.getReason());
        assertEquals(1, sql.queryForObject("SELECT count(*) FROM garage.vehicles WHERE vehicle_number=?", Integer.class, number));
        assertEquals(0, sql.queryForObject("SELECT count(*) FROM garage.customers WHERE name=?", Integer.class, customerName));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void serializesDeactivationAndAppointmentCreation(boolean bookingFirst) throws Exception {
        long customer = customer("ACTIVE");
        var vehicle = register(customer, plate());
        var request = booking(customer, vehicle.getId(), vehicle.getVehicleNumber());
        var actor = AccountPrincipal.from(staffAccount(EmployeePosition.CASHIER, "appointment:create"));
        Runnable book = () -> appointments.createAppointment(request, actor);
        Runnable deactivate = () -> vehicles.deactivateVehicle(vehicle.getId());
        var error = bookingFirst ? race(book, deactivate) : race(deactivate, book);
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(bookingFirst ? "Vehicle has ongoing appointments" : "Vehicle is not active", error.getReason());
        assertEquals(bookingFirst ? VehicleStatus.ACTIVE : VehicleStatus.INACTIVE,
                vehicles.getVehicleById(vehicle.getId()).getStatus());
    }

    @Test
    void blocksOngoingJobsAndStaffPlateOnlyAppointmentsAndPreservesCompletedRecords() {
        long customer = customer("ACTIVE");
        var vehicle = register(customer, plate());
        String jobNo = "VEHICLE-IT-" + UUID.randomUUID();
        sql.update("""
                INSERT INTO garage.service_jobs (job_no, customer_id, vehicle_id, status)
                VALUES (?, ?, ?, 'PENDING')
                """, jobNo, customer, vehicle.getId());
        assertEquals("Vehicle has ongoing job cards", assertThrows(ResponseStatusException.class,
                () -> vehicles.deactivateVehicle(vehicle.getId())).getReason());
        sql.update("UPDATE garage.service_jobs SET status='IN_PROGRESS' WHERE job_no=?", jobNo);
        assertEquals("Vehicle has ongoing job cards", assertThrows(ResponseStatusException.class,
                () -> vehicles.deactivateVehicle(vehicle.getId())).getReason());
        sql.update("UPDATE garage.service_jobs SET status='COMPLETED' WHERE job_no=?", jobNo);

        var staffBooking = booking(null, null, vehicle.getVehicleNumber());
        var actor = AccountPrincipal.from(staffAccount(EmployeePosition.CASHIER, "appointment:create", "appointment:manage"));
        var appointment = appointments.createAppointment(staffBooking, actor);
        assertNull(appointment.getCustomerId());
        assertNull(appointment.getVehicleId());
        assertEquals("Vehicle has ongoing appointments", assertThrows(ResponseStatusException.class,
                () -> vehicles.deactivateVehicle(vehicle.getId())).getReason());
        appointments.approveAppointment(appointment.getId(), staffBooking.getRequestedDate(), LocalTime.NOON, null, actor);
        assertEquals("Vehicle has ongoing appointments", assertThrows(ResponseStatusException.class,
                () -> vehicles.deactivateVehicle(vehicle.getId())).getReason());
        appointments.completeAppointment(appointment.getId(), null, actor);
        assertEquals(VehicleStatus.INACTIVE, vehicles.deactivateVehicle(vehicle.getId()).getStatus());
        assertEquals("COMPLETED", sql.queryForObject(
                "SELECT status FROM garage.service_jobs WHERE job_no=?", String.class, jobNo));
        assertEquals(1, sql.queryForObject("SELECT count(*) FROM garage.appointments WHERE id=?", Integer.class, appointment.getId()));
        assertEquals(VehicleStatus.ACTIVE, vehicles.activateVehicle(vehicle.getId()).getStatus());
        sql.update("UPDATE garage.customers SET status='SUSPENDED' WHERE id=?", customer);
        var historical = appointments.createAppointment(staffBooking, actor);
        appointments.approveAppointment(historical.getId(), staffBooking.getRequestedDate(), LocalTime.NOON, null, actor);
        assertNull(appointments.createAppointment(booking(null, null, plate()), actor).getVehicleId());
    }

    @Test
    void customerPortalReturnsBothOwnStatusesAndRejectsCrossCustomerAccessAndWrites() throws Exception {
        long own = customer("ACTIVE");
        var active = register(own, plate());
        var inactive = register(own, plate());
        var other = register(customer("ACTIVE"), plate());
        vehicles.deactivateVehicle(inactive.getId());
        String portal = customerBearer(own);
        String portalRoute = "/api/customer/vehicles";
        mvc.perform(get(portalRoute)).andExpect(status().isUnauthorized());
        mvc.perform(get(portalRoute).header("Authorization", portal).param("customerId", other.getCustomerId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get(portalRoute + "/{id}", active.getId()).header("Authorization", portal))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        mvc.perform(get(portalRoute + "/{id}", inactive.getId()).header("Authorization", portal))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INACTIVE"));
        mvc.perform(get(portalRoute + "/{id}", other.getId()).header("Authorization", portal))
                .andExpect(status().isNotFound());
        String appointmentBody = "{\"vehicleId\":%d,\"requestedDate\":\"%s\"}";
        for (String route : Set.of("/api/customer/appointments", "/api/public/appointments", "/api/v1/appointments")) {
            mvc.perform(post(route).contentType(MediaType.APPLICATION_JSON)
                            .content(appointmentBody.formatted(active.getId(), LocalDate.now().plusDays(2))))
                    .andExpect(status().isUnauthorized());
        }
        for (String route : Set.of("/api/public/appointments", "/api/v1/appointments")) {
            mvc.perform(post(route).header("Authorization", portal).contentType(MediaType.APPLICATION_JSON)
                            .content(appointmentBody.formatted(active.getId(), LocalDate.now().plusDays(2))))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/customer/appointments").header("Authorization", portal)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(appointmentBody.formatted(inactive.getId(), LocalDate.now().plusDays(2))))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/customer/appointments").header("Authorization", portal)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(appointmentBody.formatted(other.getId(), LocalDate.now().plusDays(2))))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/customer/appointments").header("Authorization", portal)
                        .param("customerId", other.getCustomerId().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(appointmentBody.formatted(active.getId(), LocalDate.now().plusDays(2))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"));
        assertEquals(own, sql.queryForObject(
                "SELECT customer_id FROM garage.appointments WHERE vehicle_id=?", Long.class, active.getId()));
        mvc.perform(get(ROUTE + "/search").header("Authorization", portal).param("query", "Q"))
                .andExpect(status().isForbidden());
        mvc.perform(post(ROUTE).header("Authorization", portal)).andExpect(status().isForbidden());
        mvc.perform(put(ROUTE + "/{id}", active.getId()).header("Authorization", portal)).andExpect(status().isForbidden());
        for (String action : Set.of("activate", "deactivate")) {
            mvc.perform(patch(ROUTE + "/{id}/" + action, active.getId()).header("Authorization", portal))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void rejectsSuspendedCustomerOnlineAndDisabledGuestService() throws Exception {
        long owner = customer("ACTIVE");
        var vehicle = register(owner, plate());
        String bearer = customerBearer(owner);
        sql.update("UPDATE garage.customers SET status='SUSPENDED' WHERE id=?", owner);
        mvc.perform(post("/api/customer/appointments").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vehicleId\":" + vehicle.getId() + ",\"requestedDate\":\""
                                + LocalDate.now().plusDays(2) + "\"}"))
                .andExpect(status().isUnauthorized());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> appointments.createGuestAppointment(null)).getStatusCode());
    }

    @Test
    void staffCanStillCreateUnregisteredPlateAppointment() throws Exception {
        String body = "{\"customerName\":\"Staff Visitor\",\"customerMobile\":\"" + MOBILE
                + "\",\"vehicleNumber\":\"" + plate() + "\",\"requestedDate\":\""
                + LocalDate.now().plusDays(2) + "\"}";
        mvc.perform(post("/api/v1/appointments").header("Authorization", staff("appointment:create"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"));
        mvc.perform(post("/api/v1/appointments").header("Authorization", staff("vehicle:read"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void databaseEnforcesRestrictiveCustomerForeignKeyAndFiniteMileage() {
        long customer = customer("ACTIVE");
        var vehicle = register(customer, plate());
        assertEquals("RESTRICT", sql.queryForObject("""
                SELECT delete_rule FROM information_schema.referential_constraints
                WHERE constraint_schema='garage' AND constraint_name='vehicles_customer_id_fkey'
                """, String.class));
        assertEquals(1, sql.queryForObject("""
                SELECT count(*) FROM pg_indexes WHERE schemaname='garage' AND tablename='vehicles'
                  AND indexdef LIKE 'CREATE INDEX% (customer_id)'
                """, Integer.class));
        assertThrows(DataIntegrityViolationException.class,
                () -> sql.update("UPDATE garage.vehicles SET customer_id=NULL WHERE id=?", vehicle.getId()));
        assertThrows(DataIntegrityViolationException.class,
                () -> sql.update("UPDATE garage.vehicles SET status=NULL WHERE id=?", vehicle.getId()));
        for (Double invalid : Set.of(-1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertThrows(DataIntegrityViolationException.class,
                    () -> sql.update("UPDATE garage.vehicles SET current_mileage=? WHERE id=?", invalid, vehicle.getId()));
        }
    }

    private ResponseStatusException race(Runnable first, Runnable second) throws Exception {
        var tx = new TransactionTemplate(transactions);
        var firstHasLock = new CompletableFuture<Void>();
        var secondPid = new CompletableFuture<Integer>();
        try (var executor = Executors.newSingleThreadExecutor()) {
            var loser = executor.submit(() -> {
                firstHasLock.orTimeout(10, TimeUnit.SECONDS).join();
                return assertThrows(ResponseStatusException.class, () -> tx.executeWithoutResult(status -> {
                    secondPid.complete(sql.queryForObject("SELECT pg_backend_pid()", Integer.class));
                    second.run();
                }));
            });
            tx.executeWithoutResult(status -> {
                first.run();
                int blocker = sql.queryForObject("SELECT pg_backend_pid()", Integer.class);
                firstHasLock.complete(null);
                int waiting = secondPid.orTimeout(10, TimeUnit.SECONDS).join();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (System.nanoTime() < deadline) {
                    if (Boolean.TRUE.equals(sql.queryForObject("SELECT ? = ANY(pg_blocking_pids(?))",
                            Boolean.class, blocker, waiting))) {
                        return;
                    }
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
                }
                fail("Second request did not wait for the first transaction");
            });
            return loser.get(10, TimeUnit.SECONDS);
        }
    }

    private long customer(String status) {
        String email = UUID.randomUUID() + "@example.invalid";
        if (legacyCustomerSchema()) {
            return sql.queryForObject("""
                    INSERT INTO garage.customers (name, mobile, address, email, status, customer_type, city,
                        sms_consent, mobile_verified, email_consent, email_verified, created_at, updated_at)
                    VALUES (?, ?, 'Synthetic address', ?, ?, 'COMPANY', 'Synthetic city',
                        false, false, false, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id
                    """, Long.class, NAME, MOBILE, email, status);
        }
        return sql.queryForObject("""
                INSERT INTO garage.customers (name, mobile, address, email, status,
                    sms_consent, mobile_verified, email_consent, email_verified, created_at, updated_at)
                VALUES (?, ?, 'Synthetic address', ?, ?,
                    false, false, false, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id
                """, Long.class, NAME, MOBILE, email, status);
    }

    private boolean legacyCustomerSchema() {
        return Boolean.TRUE.equals(sql.queryForObject("""
                SELECT EXISTS (SELECT FROM information_schema.columns WHERE table_schema='garage'
                  AND table_name='customers' AND column_name='customer_type')
                """, Boolean.class));
    }

    private String withCustomer(String number, String name, boolean legacy) {
        String oldFields = legacy ? ",\"customerType\":\"COMPANY\",\"city\":\"Synthetic City\"" : "";
        return "{\"vehicleNumber\":\"%s\",\"customer\":{\"name\":\"%s\",\"mobile\":\"%s\",\"address\":\"Main Street\"%s}}"
                .formatted(number, name, MOBILE, oldFields);
    }

    private VehicleResponse register(long customer, String number) {
        return vehicles.createVehicle(registration(customer, number));
    }

    private VehicleCreateRequest registration(long customer, String number) {
        var request = new VehicleCreateRequest();
        request.setCustomerId(customer);
        request.setVehicleNumber(number);
        return request;
    }

    private AppointmentCreateRequest booking(Long customer, Long vehicle, String number) {
        var request = new AppointmentCreateRequest();
        request.setCustomerId(customer);
        request.setVehicleId(vehicle);
        request.setVehicleNumber(number);
        request.setCustomerName(NAME);
        request.setCustomerMobile(MOBILE);
        request.setRequestedDate(LocalDate.now().plusDays(2));
        return request;
    }

    private String staff(String... authorities) {
        return bearer(staffAccount(EmployeePosition.CASHIER, authorities));
    }

    private UserAccount staffAccount(EmployeePosition position, String... authorities) {
        return new TransactionTemplate(transactions).execute(status -> {
            String suffix = UUID.randomUUID().toString().substring(0, 12);
            var employee = new Employee();
            employee.setEmployeeCode("VEH-" + suffix);
            employee.setNic("VEH" + suffix);
            employee.setFirstName("Synthetic");
            employee.setLastName("Vehicle Staff");
            employee.setPhone(MOBILE);
            employee.setPosition(position);
            employee.setPaymentRate(BigDecimal.ZERO);
            var account = new UserAccount(employees.saveAndFlush(employee), "vehicle-staff." + suffix, "test-hash");
            account.assignRole(roles.findByCode(position.name()).orElseThrow());
            for (String authority : authorities) {
                account.grantDirectPermission(permissions.findByCode(authority).orElseThrow());
            }
            account.enable();
            return accounts.saveAndFlush(account);
        });
    }

    private String customerBearer(long id) {
        Long ownerId = staffAccount(EmployeePosition.OWNER).getId();
        return new TransactionTemplate(transactions).execute(status -> {
            var customer = customerRepository.findById(id).orElseThrow();
            var account = UserAccount.customer(customer, "portal." + UUID.randomUUID(), "test-hash",
                    roles.findByCode("CUSTOMER").orElseThrow());
            account.recordCustomerIdentityProof(ownerId, "CASE-VEHICLE", customer.getEmail(), Instant.now());
            account.setCustomerInitialPassword("test-password-hash", Instant.now());
            account.enable();
            return bearer(accounts.saveAndFlush(account));
        });
    }

    private String bearer(UserAccount account) {
        return "Bearer " + tokens.issue(account.getId(), account.getCredentialVersion()).accessToken();
    }

    private String plate() {
        return "QAB-%04d".formatted(PLATES.incrementAndGet());
    }
}
