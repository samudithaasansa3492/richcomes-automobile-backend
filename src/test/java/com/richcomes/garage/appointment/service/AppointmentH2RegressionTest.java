package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.dto.AppointmentCreateRequest;
import com.richcomes.garage.appointment.dto.AppointmentResponse;
import com.richcomes.garage.appointment.dto.CustomerAppointmentCreateRequest;
import com.richcomes.garage.appointment.dto.CustomerAppointmentResponse;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.audit.entity.AuditLog;
import com.richcomes.garage.audit.repository.AuditLogRepository;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerType;
import com.richcomes.garage.customer.repository.CustomerRepository;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.repository.VehicleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
@ActiveProfiles("test")
class AppointmentH2RegressionTest {

    // 19:00 UTC on January 1 is 00:30 on January 2 in Colombo.
    private static final LocalDate TODAY = LocalDate.of(2027, 1, 2);
    private static final AccountPrincipal STAFF = new AccountPrincipal(51L, null, "staff", Set.of("CASHIER"),
            Set.of("appointment:create", "appointment:manage"));

    @Autowired private AppointmentService service;
    @Autowired private AppointmentRepository appointments;
    @Autowired private AuditLogRepository auditLogs;
    @Autowired private CustomerRepository customers;
    @Autowired private VehicleRepository vehicles;
    @MockitoSpyBean private AuditLogService auditService;

    @Test
    void normalizedPlateBlocksAllBookingChannelsOnAnyDateUntilTerminal() {
        Vehicle vehicle = vehicle("DUP-1901");
        AccountPrincipal customer = principal(vehicle.getCustomer().getId());
        var online = onlineRequest(vehicle, TODAY);
        var linked = staffRequest("DUP-1901", TODAY.plusDays(2));
        linked.setCustomerId(vehicle.getCustomer().getId());
        linked.setVehicleId(vehicle.getId());

        var plateOnly = service.createAppointment(staffRequest(" dup - 1901 ", TODAY), STAFF);
        assertHttp(HttpStatus.CONFLICT, () -> service.createCustomerAppointment(online, customer));
        assertHttp(HttpStatus.CONFLICT, () -> service.createAppointment(linked, STAFF));
        service.approveAppointment(plateOnly.getId(), TODAY, LocalTime.NOON, null, STAFF);
        assertHttp(HttpStatus.CONFLICT, () -> service.createAppointment(staffRequest("DUP-1901", TODAY.plusDays(1)), STAFF));
        service.completeAppointment(plateOnly.getId(), null, STAFF);

        var registered = service.createCustomerAppointment(online, customer);
        assertHttp(HttpStatus.CONFLICT, () -> service.createAppointment(staffRequest("dup - 1901", TODAY), STAFF));
        assertThat(registered.getStatus()).isEqualTo(AppointmentStatus.PENDING);
        assertThat(appointments.findByVehicleNumber("DUP-1901")).hasSize(2);
        assertThat(auditLogs.findByEntityTypeAndEntityIdOrderByTimestampDesc("APPOINTMENT", registered.getId()))
                .singleElement().satisfies(log -> assertThat(log.getActorUserId()).isEqualTo(customer.accountId()));
    }

    @Test
    void usesColomboDateForCreationApprovalAndDailySchedule() {
        Vehicle vehicle = vehicle("TZ-1902");
        assertHttp(HttpStatus.BAD_REQUEST, () -> service.createAppointment(staffRequest("TZ-1902", TODAY.minusDays(1)), STAFF));
        assertHttp(HttpStatus.BAD_REQUEST, () -> service.createCustomerAppointment(
                onlineRequest(vehicle, TODAY.minusDays(1)), principal(vehicle.getCustomer().getId())));

        var created = service.createAppointment(staffRequest("TZ-1902", TODAY), STAFF);
        assertHttp(HttpStatus.BAD_REQUEST, () -> service.approveAppointment(created.getId(), TODAY, LocalTime.of(0, 29), null, STAFF));
        service.approveAppointment(created.getId(), TODAY, LocalTime.of(0, 30), null, STAFF);
        assertThat(service.getTodayApprovedAppointments()).extracting(AppointmentResponse::getId).contains(created.getId());
    }

    @Test
    void portalReadsAreScopedToLinkedCustomer() {
        Vehicle vehicle = vehicle("OWN-1903");
        AccountPrincipal customer = principal(vehicle.getCustomer().getId());
        var linked = service.createCustomerAppointment(onlineRequest(vehicle, TODAY), customer);
        var unlinked = service.createAppointment(staffRequest("OWN-1904", TODAY), STAFF);
        service.approveAppointment(linked.getId(), TODAY, LocalTime.NOON, "Internal note", STAFF);

        assertThat(service.getCustomerAppointments(customer)).extracting(CustomerAppointmentResponse::appointmentId)
                .containsExactly(linked.getId());
        assertThat(service.getCustomerAppointment(linked.getId(), customer).status()).isEqualTo(AppointmentStatus.APPROVED);
        assertHttp(HttpStatus.NOT_FOUND, () -> service.getCustomerAppointment(unlinked.getId(), customer));
        assertHttp(HttpStatus.NOT_FOUND, () -> service.getCustomerAppointment(linked.getId(), principal(customer.customerId() + 1000)));
        assertHttp(HttpStatus.FORBIDDEN, () -> service.getCustomerAppointments(STAFF));
    }

    @Test
    void searchesUsingAllFiltersBeforeStablePagination() {
        var first = service.createAppointment(staffRequest("FND-1905", TODAY), STAFF);
        var second = service.createAppointment(staffRequest("FND-1906", TODAY), STAFF);
        service.approveAppointment(first.getId(), TODAY.plusDays(1), LocalTime.NOON, null, STAFF);
        service.approveAppointment(second.getId(), TODAY.plusDays(1), LocalTime.NOON, null, STAFF);
        service.createAppointment(staffRequest("FND-1907", TODAY), STAFF);
        var page = service.searchAppointments("nImAL", "1234", "fnd - 19", AppointmentStatus.APPROVED,
                TODAY, TODAY.plusDays(1), 0, 1);

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(AppointmentResponse::getId).containsExactly(second.getId());
        assertThat(service.searchAppointments("Perera", null, "FND-19", AppointmentStatus.APPROVED,
                TODAY, TODAY.plusDays(1), 1, 1).getContent()).extracting(AppointmentResponse::getId).containsExactly(first.getId());
        assertThat(service.searchAppointments("%", null, "FND-19", null, null, null, 0, 25)).isEmpty();
        assertHttp(HttpStatus.BAD_REQUEST, () -> service.searchAppointments(null, null, null, null, null, null, 0, 101));
    }

    @Test
    void cancellationsPersistNotesAndRepeatedTransitionsDoNotAddEvents() {
        var created = service.createAppointment(staffRequest("CAN-1908", TODAY), STAFF);
        service.approveAppointment(created.getId(), TODAY, LocalTime.NOON, "Previous note", STAFF);
        service.cancelStaffAppointment(created.getId(), "Vehicle is unavailable", " Workshop informed ", STAFF);
        assertHttp(HttpStatus.CONFLICT,
                () -> service.cancelStaffAppointment(created.getId(), "Retry", "Duplicate note", STAFF));

        AppointmentResponse cancelled = service.getAppointmentById(created.getId());
        assertThat(cancelled.getStaffNotes()).isEqualTo("Workshop informed");
        assertThat(cancelled.getCancellationReason()).isEqualTo("Vehicle is unavailable");
        assertThat(cancelled.getCancelledByAccountId()).isEqualTo(STAFF.accountId());
        assertThat(cancelled.getCancelledAt()).isNotNull();
        List<AuditLog> events = auditLogs.findByEntityTypeAndEntityIdOrderByTimestampDesc("APPOINTMENT", created.getId());
        assertThat(events).extracting(AuditLog::getNewValue).containsExactlyInAnyOrder("PENDING", "APPROVED", "CANCELLED");
        assertThat(events).filteredOn(log -> log.getNewValue().equals("CANCELLED")).singleElement()
                .satisfies(log -> {
                    assertThat(log.getAction()).isEqualTo("STATUS_CHANGE");
                    assertThat(log.getOldValue()).isEqualTo("APPROVED");
                    assertThat(log.getActorUserId()).isEqualTo(STAFF.accountId());
                });
    }

    @Test
    void failedAuditRollsBackCreationAndStatusChange() {
        var pending = service.createAppointment(staffRequest("AUD-1909", TODAY), STAFF);
        long auditCount = auditLogs.count();
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new IllegalStateException("Audit write failed");
        }).when(auditService).logEvent(eq(STAFF.accountId()), anyString(), eq("APPOINTMENT"), anyLong(),
                nullable(String.class), anyString(), anyString(), isNull());

        assertThrows(IllegalStateException.class, () -> service.createAppointment(staffRequest("AUD-1910", TODAY), STAFF));
        assertThrows(IllegalStateException.class, () -> service.rejectAppointment(pending.getId(), "Unavailable", null, STAFF));

        assertThat(appointments.findByVehicleNumber("AUD-1910")).isEmpty();
        assertThat(service.getAppointmentById(pending.getId()).getStatus()).isEqualTo(AppointmentStatus.PENDING);
        assertThat(auditLogs.count()).isEqualTo(auditCount);
    }

    private AppointmentCreateRequest staffRequest(String plate, LocalDate date) {
        var request = new AppointmentCreateRequest();
        request.setCustomerName("Nimal Perera");
        request.setCustomerMobile("0771234567");
        request.setVehicleNumber(plate);
        request.setRequestedDate(date);
        return request;
    }

    private CustomerAppointmentCreateRequest onlineRequest(Vehicle vehicle, LocalDate date) {
        var request = new CustomerAppointmentCreateRequest();
        request.setVehicleId(vehicle.getId());
        request.setRequestedDate(date);
        return request;
    }

    private Vehicle vehicle(String plate) {
        var customer = new Customer();
        customer.setCustomerType(CustomerType.COMPANY);
        customer.setName("Nimal Perera");
        customer.setMobile("0771234567");
        customer.setCity("Colombo");
        customer.setAddress("Test address");
        var vehicle = new Vehicle();
        vehicle.setCustomer(customers.saveAndFlush(customer));
        vehicle.setVehicleNumber(plate);
        return vehicles.saveAndFlush(vehicle);
    }

    private AccountPrincipal principal(Long customerId) {
        return new AccountPrincipal(52L, null, "customer", Set.of("CUSTOMER"), Set.of("customer:self"), customerId);
    }

    private void assertHttp(HttpStatus status, org.junit.jupiter.api.function.Executable action) {
        assertThat(assertThrows(ResponseStatusException.class, action).getStatusCode()).isEqualTo(status);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfiguration {
        @Bean
        @Primary
        Clock fixedAppointmentClock() {
            return Clock.fixed(Instant.parse("2027-01-01T19:00:00Z"), ZoneOffset.UTC);
        }
    }
}
