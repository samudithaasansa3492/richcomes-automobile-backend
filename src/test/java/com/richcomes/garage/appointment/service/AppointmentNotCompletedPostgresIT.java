
package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.audit.repository.AuditLogRepository;
import com.richcomes.garage.auth.entity.UserAccount;
import com.richcomes.garage.auth.repository.RoleRepository;
import com.richcomes.garage.auth.repository.UserAccountRepository;
import com.richcomes.garage.auth.service.AccessTokenService;
import com.richcomes.garage.employee.entity.Employee;
import com.richcomes.garage.employee.entity.EmployeePosition;
import com.richcomes.garage.employee.repository.EmployeeRepository;
import com.richcomes.garage.notification.service.NotificationDeliveryWorker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "app.recovery.enabled=false",
        "notification.sms.enabled=false"
})
@ActiveProfiles("isolated-pg")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(
        named = "RICHCOMES_LOCAL_PG_TESTS",
        matches = "YES"
)
class AppointmentNotCompletedPostgresIT {

    private static final String NOTES = "Synthetic internal notes";
    private static final String REASON = "Synthetic private reason";
    private static final String ORIGINAL_NOTES = "Original notes";
    private static final ZoneId APPOINTMENT_ZONE =
            ZoneId.of("Asia/Colombo");

    @Autowired private DataSource dataSource;
    @Autowired private MockMvc mvc;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private AppointmentService service;
    @Autowired private AppointmentRepository appointments;
    @Autowired private AuditLogRepository audits;
    @Autowired private EmployeeRepository employees;
    @Autowired private UserAccountRepository accounts;
    @Autowired private RoleRepository roles;
    @Autowired private AccessTokenService tokens;

    @MockitoBean(enforceOverride = true)
    private NotificationDeliveryWorker notificationWorker;

    private UserAccount owner;

    @BeforeEach
    void createIsolatedOwner() throws Exception {

        try (var connection = dataSource.getConnection()) {
            assertTrue(connection.getMetaData().getURL().matches(
                    "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]{1,5}/richcomes_context\\?sslmode=disable"),
                    "This test requires the disposable localhost PostgreSQL database");
        }

        var suffix = UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 12);

        owner = new TransactionTemplate(transactions).execute(transaction -> {

            var employee = new Employee();

            employee.setEmployeeCode("AUD-" + suffix);
            employee.setNic("AUD" + suffix);
            employee.setFirstName("Synthetic");
            employee.setLastName("Audit");
            employee.setPhone("0700000000");
            employee.setPosition(EmployeePosition.OWNER);
            employee.setPaymentRate(BigDecimal.ZERO);

            var account = new UserAccount(
                    employees.saveAndFlush(employee),
                    "audit." + suffix,
                    "synthetic-test-hash"
            );

            account.assignRole(
                    roles.findByCode("OWNER").orElseThrow()
            );

            account.enable();

            return accounts.saveAndFlush(account);
        });
    }

    @AfterEach
    void cleanupIsolatedOwner() throws Exception {

        if (owner == null) {
            return;
        }

        try (var connection = dataSource.getConnection()) {
            assertTrue(connection.getMetaData().getURL().matches(
                    "jdbc:postgresql://127\\.0\\.0\\.1:[0-9]{1,5}/richcomes_context\\?sslmode=disable"),
                    "Cleanup requires disposable localhost PostgreSQL");
        }

        new TransactionTemplate(transactions)
                .executeWithoutResult(transaction -> {

                    var account = accounts.findById(owner.getId())
                            .orElseThrow();

                    account.disable();

                    accounts.saveAndFlush(account);
                });
    }

    @Test
    void commitsAuthenticatedTransitionAndApprovedAuditMetadata()
            throws Exception {

        Long id = saveAppointment(
                AppointmentStatus.APPROVED,
                LocalDateTime.now(APPOINTMENT_ZONE).minusDays(1)
        );

        markNotCompleted(id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NOT_COMPLETED"));

        var persisted = appointments.findById(id).orElseThrow();

        assertEquals(
                AppointmentStatus.NOT_COMPLETED,
                persisted.getStatus()
        );

        assertEquals(REASON, persisted.getNotCompletedReason());
        assertEquals(NOTES, persisted.getStaffNotes());

        var entries = audits
                .findByEntityTypeAndEntityIdOrderByTimestampDesc(
                        "APPOINTMENT", id
                );

        assertEquals(1, entries.size());

        var entry = entries.getFirst();

        assertEquals(owner.getId(), entry.getActorUserId());
        assertEquals(id, entry.getEntityId());
        assertEquals("APPOINTMENT", entry.getEntityType());
        assertEquals("MARK_NOT_COMPLETED", entry.getAction());
        assertEquals("status=APPROVED", entry.getOldValue());
        assertEquals("status=NOT_COMPLETED", entry.getNewValue());

        assertEquals(
                "Appointment marked not completed",
                entry.getSummary()
        );

        assertNotNull(entry.getTimestamp());
        assertNull(entry.getIpAddress());
    }

    @Test
    void rejectsNonApprovedAppointmentWithoutWritingAudit()
            throws Exception {

        Long id = saveAppointment(
                AppointmentStatus.PENDING,
                LocalDateTime.now(APPOINTMENT_ZONE).minusDays(1)
        );

        markNotCompleted(id)
                .andExpect(status().isConflict());

        assertUnchangedWithoutAudit(
                id,
                AppointmentStatus.PENDING
        );
    }

    @Test
    void rejectsEarlyTransitionWithoutWritingAudit()
            throws Exception {

        Long id = saveAppointment(
                AppointmentStatus.APPROVED,
                LocalDateTime.now(APPOINTMENT_ZONE).plusDays(1)
        );

        markNotCompleted(id)
                .andExpect(status().isConflict());

        assertUnchangedWithoutAudit(
                id,
                AppointmentStatus.APPROVED
        );
    }

    @Test
    void rollsBackAppointmentAndAuditWritesInOneTransaction() {

        Long id = saveAppointment(
                AppointmentStatus.APPROVED,
                LocalDateTime.now(APPOINTMENT_ZONE).minusDays(1)
        );

        new TransactionTemplate(transactions)
                .executeWithoutResult(transaction -> {

                    service.markNotCompleted(
                            id,
                            REASON,
                            NOTES,
                            owner.getId()
                    );

                    appointments.flush();

                    assertEquals(
                            1,
                            audits.findByEntityTypeAndEntityIdOrderByTimestampDesc(
                                    "APPOINTMENT", id
                            ).size()
                    );

                    transaction.setRollbackOnly();
                });

        assertUnchangedWithoutAudit(
                id,
                AppointmentStatus.APPROVED
        );
    }

    private ResultActions markNotCompleted(Long id)
            throws Exception {

        String bearer = tokens.issue(
                owner.getId(),
                owner.getCredentialVersion()
        ).accessToken();

        return mvc.perform(
                patch("/api/v1/appointments/{id}/not-completed", id)
                        .header("Authorization", "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"reason\":\"  " + REASON
                                        + "  \",\"staffNotes\":\""
                                        + NOTES + "\"}"
                        )
        );
    }

    private Long saveAppointment(
            AppointmentStatus status,
            LocalDateTime schedule
    ) {

        var appointment = new Appointment();

        appointment.setCustomerName("Synthetic audit appointment");
        appointment.setCustomerMobile("0700000000");
        appointment.setVehicleNumber("QA-1001");
        appointment.setRequestedDate(schedule.toLocalDate());
        appointment.setConfirmedDate(schedule.toLocalDate());
        appointment.setAppointmentTime(schedule.toLocalTime());
        appointment.setContactedAt(schedule.minusHours(1));
        appointment.setStaffNotes(ORIGINAL_NOTES);
        appointment.setStatus(status);

        return appointments.saveAndFlush(appointment).getId();
    }

    private void assertUnchangedWithoutAudit(
            Long id,
            AppointmentStatus expectedStatus
    ) {

        var persisted = appointments.findById(id).orElseThrow();

        assertEquals(expectedStatus, persisted.getStatus());
        assertNull(persisted.getNotCompletedReason());
        assertEquals(ORIGINAL_NOTES, persisted.getStaffNotes());

        assertTrue(
                audits.findByEntityTypeAndEntityIdOrderByTimestampDesc(
                        "APPOINTMENT", id
                ).isEmpty()
        );
    }
}
