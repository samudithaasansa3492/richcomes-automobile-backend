package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.audit.repository.AuditLogRepository;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.vehicle.service.VehicleService;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@SpringJUnitConfig(AppointmentNotCompletedAuditTest.Config.class)
class AppointmentNotCompletedAuditTest {
    private static final long ACTOR_ID = 50L;
    private static final String ORIGINAL_NOTES = "Original staff notes";
    private static final String PRIVATE_REASON = "Synthetic private reason";
    private static final String PRIVATE_NOTES = "Synthetic private staff notes";

    @Autowired private AppointmentService service;
    @Autowired private AppointmentRepository appointments;
    @Autowired private AuditLogRepository auditLogs;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    void commitsStatusChangeAndAuditWithOnlyApprovedMetadata() {
        Long id = saveApprovedAppointment();

        service.markNotCompleted(id, PRIVATE_REASON, PRIVATE_NOTES, ACTOR_ID);

        var appointment = appointments.findById(id).orElseThrow();
        assertEquals(AppointmentStatus.NOT_COMPLETED, appointment.getStatus());
        assertEquals(PRIVATE_REASON, appointment.getNotCompletedReason());
        assertEquals(PRIVATE_NOTES, appointment.getStaffNotes());

        var entries = auditLogs.findByEntityTypeAndEntityIdOrderByTimestampDesc("APPOINTMENT", id);
        assertEquals(1, entries.size());
        var entry = entries.getFirst();
        assertEquals(ACTOR_ID, entry.getActorUserId());
        assertEquals(id, entry.getEntityId());
        assertEquals("APPOINTMENT", entry.getEntityType());
        assertEquals("MARK_NOT_COMPLETED", entry.getAction());
        assertEquals("status=APPROVED", entry.getOldValue());
        assertEquals("status=NOT_COMPLETED", entry.getNewValue());
        assertEquals("Appointment marked not completed", entry.getSummary());
        assertNull(entry.getIpAddress());
    }

    @Test
    void rollsBackStatusChangeAndAuditTogether() {
        Long id = saveApprovedAppointment();

        new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
            service.markNotCompleted(id, PRIVATE_REASON, PRIVATE_NOTES, ACTOR_ID);
            appointments.flush();
            assertEquals(1, auditLogs.findByEntityTypeAndEntityIdOrderByTimestampDesc("APPOINTMENT", id).size());
            transaction.setRollbackOnly();
        });

        var appointment = appointments.findById(id).orElseThrow();
        assertEquals(AppointmentStatus.APPROVED, appointment.getStatus());
        assertNull(appointment.getNotCompletedReason());
        assertEquals(ORIGINAL_NOTES, appointment.getStaffNotes());
        assertTrue(auditLogs.findByEntityTypeAndEntityIdOrderByTimestampDesc("APPOINTMENT", id).isEmpty());
    }

    private Long saveApprovedAppointment() {
        var appointment = new Appointment();
        appointment.setCustomerName("Synthetic audit fixture");
        appointment.setCustomerMobile("0700000000");
        appointment.setVehicleNumber("QA-1001");
        appointment.setRequestedDate(LocalDate.of(2026, 12, 1));
        appointment.setConfirmedDate(appointment.getRequestedDate());
        appointment.setAppointmentTime(LocalTime.of(10, 30));
        appointment.setStaffNotes(ORIGINAL_NOTES);
        appointment.setStatus(AppointmentStatus.APPROVED);
        return appointments.saveAndFlush(appointment).getId();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {AppointmentRepository.class, AuditLogRepository.class})
    @Import({AppointmentService.class, AuditLogService.class})
    static class Config {
        @Bean
        DataSource dataSource() {
            return new EmbeddedDatabaseBuilder()
                    .generateUniqueName(true)
                    .setType(EmbeddedDatabaseType.H2)
                    .addScript("classpath:init-garage-schema.sql")
                    .build();
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setPackagesToScan(
                    "com.richcomes.garage.service.entity", "com.richcomes.garage.inventory.store.entity",
                    "com.richcomes.garage.inventory.stockitem.entity", "com.richcomes.garage.inventory.category.entity",
                    "com.richcomes.garage.appointment.entity", "com.richcomes.garage.audit.entity",
                    "com.richcomes.garage.customer.entity", "com.richcomes.garage.vehicle.entity");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of(
                    "hibernate.hbm2ddl.auto", "create-drop", "hibernate.default_schema", "garage",
                    "hibernate.hbm2ddl.halt_on_error", "true"));
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-01T05:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        CustomerService customerService() {
            return mock(CustomerService.class);
        }

        @Bean
        VehicleService vehicleService() {
            return mock(VehicleService.class);
        }
    }
}
