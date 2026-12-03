package com.richcomes.garage.reminder.controller;

import com.richcomes.garage.reminder.dto.*;
import com.richcomes.garage.reminder.enums.ServiceReminderStatus;
import com.richcomes.garage.reminder.service.ServiceReminderService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceReminderControllerTest {
    @Mock private ServiceReminderService reminderService;
    private ServiceReminderController controller;
    private ServiceReminderResponse sample;
    private ServiceReminderCreateRequest createRequest;
    private GenerateReminderRequest generateRequest;
    private ServiceReminderUpdateRequest updateRequest;
    private MockHttpServletRequest httpRequest;
    private static final String IP = "192.168.1.1";
    private static final String PHONE = "+94771234567";

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        controller = new ServiceReminderController(reminderService);
        LocalDate next = LocalDate.now(ZoneId.of("Asia/Colombo")).plusDays(30);
        sample = new ServiceReminderResponse();
        sample.setId(1L);
        sample.setVehicleId(10L);
        sample.setCustomerId(2L);
        sample.setServiceHistoryId(100L);
        sample.setNextServiceDate(next);
        sample.setReminderDate(next.minusDays(7));
        sample.setMessage("Service due soon");
        sample.setStatus(ServiceReminderStatus.PENDING);
        createRequest = new ServiceReminderCreateRequest();
        createRequest.setVehicleId(10L);
        createRequest.setCustomerId(2L);
        createRequest.setServiceHistoryId(100L);
        createRequest.setNextServiceDate(next);
        createRequest.setReminderDate(next.minusDays(7));
        createRequest.setMessage("Service due soon");
        generateRequest = new GenerateReminderRequest();
        generateRequest.setServiceHistoryId(100L);
        generateRequest.setCustomerId(2L);
        updateRequest = new ServiceReminderUpdateRequest();
        updateRequest.setMessage("Updated reminder");
        httpRequest = new MockHttpServletRequest();
        httpRequest.setRemoteAddr(IP);
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private void authenticate(String name) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(name, null, List.of()));
    }

    private void expectStatus(HttpStatus status, org.junit.jupiter.api.function.Executable action) {
        assertEquals(status, assertThrows(ResponseStatusException.class, action).getStatusCode());
    }

    @Test
    void createReminder_returnsCreated() {
        when(reminderService.createReminder(createRequest)).thenReturn(sample);
        var response = controller.createReminder(createRequest);
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertSame(sample, response.getBody());
        verify(reminderService).createReminder(createRequest);
    }

    @Test
    void generateFromHistory_returnsCreated() {
        when(reminderService.generateFromServiceHistory(generateRequest)).thenReturn(sample);
        var response = controller.generateFromHistory(generateRequest);
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertSame(sample, response.getBody());
        verify(reminderService).generateFromServiceHistory(generateRequest);
    }

    @Test
    void getAllReminders_withoutStatus_returnsAll() {
        when(reminderService.getAllReminders(null)).thenReturn(List.of(sample));
        var response = controller.getAllReminders(null);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(List.of(sample), response.getBody());
        verify(reminderService).getAllReminders(null);
    }

    @Test
    void getAllReminders_withStatus_returnsFiltered() {
        when(reminderService.getAllReminders(ServiceReminderStatus.PENDING)).thenReturn(List.of(sample));
        var response = controller.getAllReminders(ServiceReminderStatus.PENDING);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(List.of(sample), response.getBody());
        verify(reminderService).getAllReminders(ServiceReminderStatus.PENDING);
    }

    @Test
    void getDueReminders_returnsList() {
        when(reminderService.getDueReminders()).thenReturn(List.of(sample));
        var response = controller.getDueReminders();
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(List.of(sample), response.getBody());
        verify(reminderService).getDueReminders();
    }

    @Test
    void getReminderById_returnsReminder() {
        when(reminderService.getReminderById(1L)).thenReturn(sample);
        var response = controller.getReminderById(1L);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(sample, response.getBody());
        verify(reminderService).getReminderById(1L);
    }

    @Test
    void getReminderById_missing_propagates404() {
        when(reminderService.getReminderById(999L)).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        expectStatus(HttpStatus.NOT_FOUND, () -> controller.getReminderById(999L));
    }

    @Test
    void getRemindersByVehicle_returnsList() {
        when(reminderService.getRemindersByVehicle(10L)).thenReturn(List.of(sample));
        var response = controller.getRemindersByVehicle(10L);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(List.of(sample), response.getBody());
        verify(reminderService).getRemindersByVehicle(10L);
    }

    @Test
    void getRemindersByCustomer_returnsList() {
        when(reminderService.getRemindersByCustomer(2L)).thenReturn(List.of(sample));
        var response = controller.getRemindersByCustomer(2L);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(List.of(sample), response.getBody());
        verify(reminderService).getRemindersByCustomer(2L);
    }

    @Test
    void sendReminder_trimsRecipientAndReturnsQueuedResponse() {
        sample.setNotificationId(500L);
        when(reminderService.sendReminder(1L, PHONE)).thenReturn(sample);
        var response = controller.sendReminder(1L, " " + PHONE + " ");
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(sample, response.getBody());
        assertEquals(500L, response.getBody().getNotificationId());
        assertEquals(ServiceReminderStatus.PENDING, response.getBody().getStatus());
        verify(reminderService).sendReminder(1L, PHONE);
    }

    @Test
    void sendReminder_blankOrNullRecipient_rejected() {
        expectStatus(HttpStatus.BAD_REQUEST, () -> controller.sendReminder(1L, "   "));
        expectStatus(HttpStatus.BAD_REQUEST, () -> controller.sendReminder(1L, null));
        verifyNoInteractions(reminderService);
    }

    @Test
    void sendReminder_consentDenied_propagates403() {
        when(reminderService.sendReminder(1L, PHONE)).thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN));
        expectStatus(HttpStatus.FORBIDDEN, () -> controller.sendReminder(1L, PHONE));
    }

    @Test
    void sendReminder_alreadyQueued_propagates409() {
        when(reminderService.sendReminder(1L, PHONE)).thenThrow(new ResponseStatusException(HttpStatus.CONFLICT));
        expectStatus(HttpStatus.CONFLICT, () -> controller.sendReminder(1L, PHONE));
    }

    @Test
    void cancelReminder_passesAuthenticatedActorAndIp() {
        authenticate("7");
        sample.setStatus(ServiceReminderStatus.CANCELLED);
        when(reminderService.cancelReminder(1L, 7L, IP)).thenReturn(sample);
        var response = controller.cancelReminder(1L, httpRequest);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(sample, response.getBody());
        verify(reminderService).cancelReminder(1L, 7L, IP);
    }

    @Test
    void updateReminder_passesAuthenticatedActorAndIp() {
        authenticate("7");
        sample.setMessage("Updated reminder");
        when(reminderService.updateReminder(1L, updateRequest, 7L, IP)).thenReturn(sample);
        var response = controller.updateReminder(1L, updateRequest, httpRequest);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(sample, response.getBody());
        verify(reminderService).updateReminder(1L, updateRequest, 7L, IP);
    }

    @Test
    void deleteReminder_propagatesServiceConflict() {
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT)).when(reminderService).deleteReminder(1L);
        expectStatus(HttpStatus.CONFLICT, () -> controller.deleteReminder(1L));
        verify(reminderService).deleteReminder(1L);
    }

    @Test
    void invalidIds_rejectedBeforeService() {
        for (Long id : new Long[]{null, 0L, -1L}) {
            expectStatus(HttpStatus.BAD_REQUEST, () -> controller.getReminderById(id));
            expectStatus(HttpStatus.BAD_REQUEST, () -> controller.getRemindersByVehicle(id));
            expectStatus(HttpStatus.BAD_REQUEST, () -> controller.getRemindersByCustomer(id));
            expectStatus(HttpStatus.BAD_REQUEST, () -> controller.sendReminder(id, PHONE));
            expectStatus(HttpStatus.BAD_REQUEST, () -> controller.cancelReminder(id, httpRequest));
            expectStatus(HttpStatus.BAD_REQUEST, () -> controller.updateReminder(id, updateRequest, httpRequest));
            expectStatus(HttpStatus.BAD_REQUEST, () -> controller.deleteReminder(id));
        }
        verifyNoInteractions(reminderService);
    }

    private void assertMutationsUnauthorized() {
        expectStatus(HttpStatus.UNAUTHORIZED, () -> controller.cancelReminder(1L, httpRequest));
        expectStatus(HttpStatus.UNAUTHORIZED, () -> controller.updateReminder(1L, updateRequest, httpRequest));
        verifyNoInteractions(reminderService);
    }

    @Test
    void missingAuthentication_rejectsMutations() { assertMutationsUnauthorized(); }

    @Test
    void unauthenticatedToken_rejectsMutations() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("7", null));
        assertMutationsUnauthorized();
    }

    @Test
    void anonymousAuthentication_rejectsMutations() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken("test-key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        assertMutationsUnauthorized();
    }

    @Test
    void nonNumericPrincipal_rejectsMutations() {
        authenticate("employee@example.com");
        assertMutationsUnauthorized();
    }

    @Test
    void nonPositivePrincipal_rejectsMutations() {
        authenticate("0");
        assertMutationsUnauthorized();
        authenticate("-1");
        assertMutationsUnauthorized();
    }

    @Test
    void blankPrincipal_rejectsMutations() {
        authenticate("   ");
        assertMutationsUnauthorized();
    }
}
