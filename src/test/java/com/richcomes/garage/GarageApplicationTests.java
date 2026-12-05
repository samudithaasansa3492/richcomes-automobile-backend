package com.richcomes.garage;

import com.richcomes.garage.appointment.entity.Appointment;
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
import org.springframework.web.context.WebApplicationContext;

import javax.sql.DataSource;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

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
