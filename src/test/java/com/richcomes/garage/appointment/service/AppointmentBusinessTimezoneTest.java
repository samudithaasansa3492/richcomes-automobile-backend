package com.richcomes.garage.appointment.service;

import com.richcomes.garage.appointment.dto.AppointmentCreateRequest;
import com.richcomes.garage.appointment.dto.CustomerAppointmentCreateRequest;
import com.richcomes.garage.appointment.dto.GuestAppointmentCreateRequest;
import com.richcomes.garage.appointment.entity.Appointment;
import com.richcomes.garage.appointment.enums.AppointmentStatus;
import com.richcomes.garage.appointment.repository.AppointmentRepository;
import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.vehicle.service.VehicleService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AppointmentBusinessTimezoneTest {

    private static final Long APPOINTMENT_ID = 105L;

    private static final Instant FIXED_INSTANT =
            Instant.parse("2026-11-30T19:00:00Z");

    private static final LocalDate COLOMBO_TODAY =
            LocalDate.of(2026, 12, 1);

    private static final LocalDate UTC_TODAY =
            LocalDate.of(2026, 11, 30);

    private static final LocalDateTime COLOMBO_NOW =
            COLOMBO_TODAY.atTime(0, 30);

    @Mock
    private AppointmentRepository appointmentRepository;

    @Mock
    private CustomerService customerService;

    @Mock
    private VehicleService vehicleService;

    @Mock
    private AuditLogService auditLogService;

    private AppointmentService appointmentService;

    @BeforeEach
    void setUp() {

        Clock clock = Clock.fixed(
                FIXED_INSTANT,
                ZoneOffset.UTC
        );

        appointmentService = new AppointmentService(
                appointmentRepository,
                customerService,
                vehicleService,
                auditLogService,
                clock
        );
    }

    @Test
    void staffBookingRejectsPreviousColomboDate() {

        AppointmentCreateRequest request =
                mock(AppointmentCreateRequest.class);

        when(request.getCustomerId()).thenReturn(10L);
        when(request.getVehicleId()).thenReturn(20L);

        when(request.getCustomerName())
                .thenReturn("Test Customer");

        when(request.getCustomerMobile())
                .thenReturn("0771234567");

        when(request.getVehicleNumber())
                .thenReturn("ABC-1234");

        when(request.getRequestedDate())
                .thenReturn(UTC_TODAY);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> appointmentService.createAppointment(request)
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        assertEquals(
                "Requested date cannot be in the past",
                exception.getReason()
        );

        verifyNoInteractions(
                appointmentRepository,
                customerService,
                vehicleService
        );
    }

    @Test
    void customerBookingRejectsPreviousColomboDate() {

        AccountPrincipal principal = new AccountPrincipal(
                42L,
                null,
                "synthetic.customer",
                Set.of("CUSTOMER"),
                Set.of("customer:self"),
                10L
        );

        CustomerAppointmentCreateRequest request =
                mock(CustomerAppointmentCreateRequest.class);

        when(request.getVehicleId())
                .thenReturn(20L);

        when(request.getRequestedDate())
                .thenReturn(UTC_TODAY);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> appointmentService.createCustomerAppointment(
                        request,
                        principal
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        assertEquals(
                "Requested date must be today or a future date",
                exception.getReason()
        );

        verifyNoInteractions(
                appointmentRepository,
                customerService,
                vehicleService
        );
    }

    @Test
    void guestBookingRejectsPreviousColomboDate() {

        GuestAppointmentCreateRequest request =
                mock(GuestAppointmentCreateRequest.class);

        when(request.getCustomerName())
                .thenReturn("Test Guest");

        when(request.getCustomerMobile())
                .thenReturn("0771234567");

        when(request.getVehicleNumber())
                .thenReturn("ABC-1234");

        when(request.getRequestedDate())
                .thenReturn(UTC_TODAY);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> appointmentService.createGuestAppointment(
                        request
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        assertEquals(
                "Requested date must be today or a future date",
                exception.getReason()
        );

        verifyNoInteractions(appointmentRepository);
    }

    @Test
    void todayApprovedAppointmentsUseColomboDate() {

        when(appointmentRepository
                .findByConfirmedDateAndStatusOrderByAppointmentTimeAscIdAsc(
                        COLOMBO_TODAY,
                        AppointmentStatus.APPROVED
                ))
                .thenReturn(List.of());

        var result =
                appointmentService.getTodayApprovedAppointments();

        assertTrue(result.isEmpty());

        verify(appointmentRepository)
                .findByConfirmedDateAndStatusOrderByAppointmentTimeAscIdAsc(
                        COLOMBO_TODAY,
                        AppointmentStatus.APPROVED
                );

        verifyNoMoreInteractions(appointmentRepository);
    }

    @Test
    void approvalRejectsPastColomboSchedule() {

        Appointment appointment = pendingAppointment();

        when(appointmentRepository.findByIdForUpdate(
                APPOINTMENT_ID
        ))
                .thenReturn(Optional.of(appointment));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> appointmentService.approveAppointment(
                        APPOINTMENT_ID,
                        COLOMBO_TODAY,
                        LocalTime.of(0, 29),
                        "Test approval"
                )
        );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        assertEquals(
                AppointmentStatus.PENDING,
                appointment.getStatus()
        );

        assertNull(appointment.getContactedAt());

        verify(appointmentRepository, never())
                .save(any(Appointment.class));
    }

    @Test
    void approvalStoresInjectedColomboTime() {

        Appointment appointment = pendingAppointment();

        when(appointmentRepository.findByIdForUpdate(
                APPOINTMENT_ID
        ))
                .thenReturn(Optional.of(appointment));

        when(appointmentRepository.save(
                any(Appointment.class)
        ))
                .thenAnswer(invocation ->
                        invocation.getArgument(0)
                );

        var response = appointmentService.approveAppointment(
                APPOINTMENT_ID,
                COLOMBO_TODAY,
                LocalTime.of(0, 30),
                "Test approval"
        );

        assertEquals(
                AppointmentStatus.APPROVED,
                response.getStatus()
        );

        assertEquals(
                COLOMBO_NOW,
                response.getContactedAt()
        );

        assertEquals(
                COLOMBO_NOW,
                appointment.getContactedAt()
        );

        verify(appointmentRepository)
                .save(appointment);
    }

    private Appointment pendingAppointment() {

        Appointment appointment = new Appointment();

        appointment.setStatus(AppointmentStatus.PENDING);
        appointment.setCustomerName("Test Guest");
        appointment.setCustomerMobile("0771234567");
        appointment.setVehicleNumber("ABC-1234");
        appointment.setRequestedDate(COLOMBO_TODAY);

        return appointment;
    }
}
