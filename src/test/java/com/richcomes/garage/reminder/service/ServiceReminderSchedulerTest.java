package com.richcomes.garage.reminder.service;

import com.richcomes.garage.reminder.dto.ServiceReminderResponse;
import com.richcomes.garage.reminder.enums.ServiceReminderStatus;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceReminderSchedulerTest {

    @Mock
    private ServiceReminderService reminderService;

    @Mock
    private CustomerPhoneResolver phoneResolver;

    @InjectMocks
    private ServiceReminderScheduler scheduler;

    private ServiceReminderResponse dueReminder;

    private static final String PHONE_1 =
            "+94771234567";

    private static final String PHONE_2 =
            "+94771234568";

    @BeforeEach
    void setUp() {

        ReflectionTestUtils.setField(
                scheduler,
                "enabled",
                true
        );

        dueReminder = createReminder(
                1L,
                1L,
                10L
        );
    }

    // =====================================================
    // SCHEDULER CONFIGURATION
    // =====================================================

    @Test
    void checkDueReminders_whenDisabled_skipsProcessing() {

        ReflectionTestUtils.setField(
                scheduler,
                "enabled",
                false
        );

        scheduler.checkDueReminders();

        verifyNoInteractions(
                reminderService,
                phoneResolver
        );
    }

    @Test
    void checkDueReminders_whenEnabled_loadsDueReminders() {

        when(reminderService.getDueReminders())
                .thenReturn(List.of());

        scheduler.checkDueReminders();

        verify(reminderService)
                .getDueReminders();

        verifyNoInteractions(phoneResolver);
    }

    // =====================================================
    // NO DUE REMINDERS
    // =====================================================

    @Test
    void checkDueReminders_withNoDueReminders_doesNothing() {

        when(reminderService.getDueReminders())
                .thenReturn(List.of());

        scheduler.checkDueReminders();

        verify(reminderService)
                .getDueReminders();

        verify(phoneResolver, never())
                .phoneForCustomer(anyLong());

        verify(reminderService, never())
                .sendReminder(anyLong(), anyString());
    }

    // =====================================================
    // SUCCESSFUL NOTIFICATION QUEUING
    // =====================================================

    @Test
    void checkDueReminders_withDueReminder_queuesNotification() {

        ServiceReminderResponse queued =
                createQueuedReminder(1L, 1L, 10L, 500L);

        when(reminderService.getDueReminders())
                .thenReturn(List.of(dueReminder));

        when(phoneResolver.phoneForCustomer(1L))
                .thenReturn(PHONE_1);

        when(reminderService.sendReminder(1L, PHONE_1))
                .thenReturn(queued);

        assertDoesNotThrow(
                scheduler::checkDueReminders
        );

        verify(reminderService)
                .getDueReminders();

        verify(phoneResolver)
                .phoneForCustomer(1L);

        verify(reminderService)
                .sendReminder(1L, PHONE_1);
    }

    @Test
    void checkDueReminders_withMultipleDueReminders_processesEach() {

        ServiceReminderResponse secondReminder =
                createReminder(2L, 2L, 20L);

        when(reminderService.getDueReminders())
                .thenReturn(
                        List.of(dueReminder, secondReminder)
                );

        when(phoneResolver.phoneForCustomer(1L))
                .thenReturn(PHONE_1);

        when(phoneResolver.phoneForCustomer(2L))
                .thenReturn(PHONE_2);

        when(reminderService.sendReminder(1L, PHONE_1))
                .thenReturn(
                        createQueuedReminder(
                                1L, 1L, 10L, 500L
                        )
                );

        when(reminderService.sendReminder(2L, PHONE_2))
                .thenReturn(
                        createQueuedReminder(
                                2L, 2L, 20L, 501L
                        )
                );

        scheduler.checkDueReminders();

        verify(reminderService)
                .sendReminder(1L, PHONE_1);

        verify(reminderService)
                .sendReminder(2L, PHONE_2);
    }

    // =====================================================
    // CUSTOMER PHONE VALIDATION
    // =====================================================

    @Test
    void checkDueReminders_withNullPhone_skipsReminder() {

        when(reminderService.getDueReminders())
                .thenReturn(List.of(dueReminder));

        when(phoneResolver.phoneForCustomer(1L))
                .thenReturn(null);

        scheduler.checkDueReminders();

        verify(phoneResolver)
                .phoneForCustomer(1L);

        verify(reminderService, never())
                .sendReminder(anyLong(), anyString());
    }

    @Test
    void checkDueReminders_withBlankPhone_skipsReminder() {

        when(reminderService.getDueReminders())
                .thenReturn(List.of(dueReminder));

        when(phoneResolver.phoneForCustomer(1L))
                .thenReturn("   ");

        scheduler.checkDueReminders();

        verify(phoneResolver)
                .phoneForCustomer(1L);

        verify(reminderService, never())
                .sendReminder(anyLong(), anyString());
    }

    @Test
    void checkDueReminders_withMissingPhone_continuesNextReminder() {

        ServiceReminderResponse secondReminder =
                createReminder(2L, 2L, 20L);

        when(reminderService.getDueReminders())
                .thenReturn(
                        List.of(dueReminder, secondReminder)
                );

        when(phoneResolver.phoneForCustomer(1L))
                .thenReturn(null);

        when(phoneResolver.phoneForCustomer(2L))
                .thenReturn(PHONE_2);

        when(reminderService.sendReminder(2L, PHONE_2))
                .thenReturn(
                        createQueuedReminder(
                                2L, 2L, 20L, 501L
                        )
                );

        scheduler.checkDueReminders();

        verify(reminderService, never())
                .sendReminder(eq(1L), anyString());

        verify(reminderService)
                .sendReminder(2L, PHONE_2);
    }

    // =====================================================
    // DUPLICATE NOTIFICATION PREVENTION
    // =====================================================

    @Test
    void checkDueReminders_withAlreadyQueuedReminder_skipsReminder() {

        dueReminder.setNotificationId(500L);

        when(reminderService.getDueReminders())
                .thenReturn(List.of(dueReminder));

        scheduler.checkDueReminders();

        verifyNoInteractions(phoneResolver);

        verify(reminderService, never())
                .sendReminder(anyLong(), anyString());
    }

    // =====================================================
    // REMINDER STATUS VALIDATION
    // =====================================================

    @Test
    void checkDueReminders_withCancelledReminder_skipsReminder() {

        dueReminder.setStatus(
                ServiceReminderStatus.CANCELLED
        );

        when(reminderService.getDueReminders())
                .thenReturn(List.of(dueReminder));

        scheduler.checkDueReminders();

        verifyNoInteractions(phoneResolver);

        verify(reminderService, never())
                .sendReminder(anyLong(), anyString());
    }

    @Test
    void checkDueReminders_withSentReminder_skipsReminder() {

        dueReminder.setStatus(
                ServiceReminderStatus.SENT
        );

        when(reminderService.getDueReminders())
                .thenReturn(List.of(dueReminder));

        scheduler.checkDueReminders();

        verifyNoInteractions(phoneResolver);

        verify(reminderService, never())
                .sendReminder(anyLong(), anyString());
    }

    // =====================================================
    // FAILED NOTIFICATION QUEUING
    // =====================================================

    @Test
    void checkDueReminders_whenNotificationNotQueued_doesNotRetryImmediately() {

        ServiceReminderResponse notQueued =
                createReminder(1L, 1L, 10L);

        notQueued.setNotificationId(null);

        when(reminderService.getDueReminders())
                .thenReturn(List.of(dueReminder));

        when(phoneResolver.phoneForCustomer(1L))
                .thenReturn(PHONE_1);

        when(reminderService.sendReminder(1L, PHONE_1))
                .thenReturn(notQueued);

        assertDoesNotThrow(
                scheduler::checkDueReminders
        );

        verify(reminderService, times(1))
                .sendReminder(1L, PHONE_1);
    }

    // =====================================================
    // NOTIFICATION SERVICE FAILURE
    // =====================================================

    @Test
    void checkDueReminders_withSendReminderException_continuesProcessing() {

        ServiceReminderResponse secondReminder =
                createReminder(2L, 2L, 20L);

        when(reminderService.getDueReminders())
                .thenReturn(
                        List.of(dueReminder, secondReminder)
                );

        when(phoneResolver.phoneForCustomer(1L))
                .thenReturn(PHONE_1);

        when(phoneResolver.phoneForCustomer(2L))
                .thenReturn(PHONE_2);

        when(reminderService.sendReminder(1L, PHONE_1))
                .thenThrow(
                        new RuntimeException(
                                "Notification service error"
                        )
                );

        when(reminderService.sendReminder(2L, PHONE_2))
                .thenReturn(
                        createQueuedReminder(
                                2L, 2L, 20L, 501L
                        )
                );

        assertDoesNotThrow(
                scheduler::checkDueReminders
        );

        verify(reminderService)
                .sendReminder(1L, PHONE_1);

        verify(reminderService)
                .sendReminder(2L, PHONE_2);
    }

    // =====================================================
    // CUSTOMER RESOLVER FAILURE
    // =====================================================

    @Test
    void checkDueReminders_withPhoneResolverException_continuesProcessing() {

        ServiceReminderResponse secondReminder =
                createReminder(2L, 2L, 20L);

        when(reminderService.getDueReminders())
                .thenReturn(
                        List.of(dueReminder, secondReminder)
                );

        when(phoneResolver.phoneForCustomer(1L))
                .thenThrow(
                        new RuntimeException(
                                "Customer lookup failed"
                        )
                );

        when(phoneResolver.phoneForCustomer(2L))
                .thenReturn(PHONE_2);

        when(reminderService.sendReminder(2L, PHONE_2))
                .thenReturn(
                        createQueuedReminder(
                                2L, 2L, 20L, 501L
                        )
                );

        assertDoesNotThrow(
                scheduler::checkDueReminders
        );

        verify(reminderService, never())
                .sendReminder(eq(1L), anyString());

        verify(reminderService)
                .sendReminder(2L, PHONE_2);
    }

    // =====================================================
    // HTTP 409 - REMINDER CONFLICT
    // =====================================================

    @Test
    void checkDueReminders_withConflict_continuesProcessing() {

        ServiceReminderResponse secondReminder =
                createReminder(2L, 2L, 20L);

        when(reminderService.getDueReminders())
                .thenReturn(
                        List.of(dueReminder, secondReminder)
                );

        when(phoneResolver.phoneForCustomer(1L))
                .thenReturn(PHONE_1);

        when(phoneResolver.phoneForCustomer(2L))
                .thenReturn(PHONE_2);

        when(reminderService.sendReminder(1L, PHONE_1))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Notification already queued"
                        )
                );

        when(reminderService.sendReminder(2L, PHONE_2))
                .thenReturn(
                        createQueuedReminder(
                                2L, 2L, 20L, 501L
                        )
                );

        assertDoesNotThrow(
                scheduler::checkDueReminders
        );

        verify(reminderService, times(1))
                .sendReminder(1L, PHONE_1);

        verify(reminderService)
                .sendReminder(2L, PHONE_2);
    }

    // =====================================================
    // HTTP 403 - CUSTOMER CONSENT
    // =====================================================

    @Test
    void checkDueReminders_withConsentDenied_continuesProcessing() {

        ServiceReminderResponse secondReminder =
                createReminder(2L, 2L, 20L);

        when(reminderService.getDueReminders())
                .thenReturn(
                        List.of(dueReminder, secondReminder)
                );

        when(phoneResolver.phoneForCustomer(1L))
                .thenReturn(PHONE_1);

        when(phoneResolver.phoneForCustomer(2L))
                .thenReturn(PHONE_2);

        when(reminderService.sendReminder(1L, PHONE_1))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.FORBIDDEN,
                                "Customer SMS consent is required"
                        )
                );

        when(reminderService.sendReminder(2L, PHONE_2))
                .thenReturn(
                        createQueuedReminder(
                                2L, 2L, 20L, 501L
                        )
                );

        assertDoesNotThrow(
                scheduler::checkDueReminders
        );

        verify(reminderService, times(1))
                .sendReminder(1L, PHONE_1);

        verify(reminderService)
                .sendReminder(2L, PHONE_2);
    }

    // =====================================================
    // DUE REMINDER RETRIEVAL FAILURE
    // =====================================================

    @Test
    void checkDueReminders_whenLoadingDueRemindersFails_handlesException() {

        when(reminderService.getDueReminders())
                .thenThrow(
                        new RuntimeException(
                                "Database unavailable"
                        )
                );

        assertDoesNotThrow(
                scheduler::checkDueReminders
        );

        verify(reminderService)
                .getDueReminders();

        verifyNoInteractions(phoneResolver);

        verify(reminderService, never())
                .sendReminder(anyLong(), anyString());
    }

    // =====================================================
    // SHARED TEST HELPERS
    // =====================================================

    private ServiceReminderResponse createReminder(
            Long reminderId,
            Long customerId,
            Long vehicleId) {

        ServiceReminderResponse response =
                new ServiceReminderResponse();

        response.setId(reminderId);
        response.setCustomerId(customerId);
        response.setVehicleId(vehicleId);

        response.setStatus(
                ServiceReminderStatus.PENDING
        );

        response.setNotificationId(null);

        return response;
    }

    private ServiceReminderResponse createQueuedReminder(
            Long reminderId,
            Long customerId,
            Long vehicleId,
            Long notificationId) {

        ServiceReminderResponse response =
                createReminder(
                        reminderId,
                        customerId,
                        vehicleId
                );

        response.setNotificationId(notificationId);

        // Queued does not mean delivered.
        response.setStatus(
                ServiceReminderStatus.PENDING
        );

        return response;
    }
}
