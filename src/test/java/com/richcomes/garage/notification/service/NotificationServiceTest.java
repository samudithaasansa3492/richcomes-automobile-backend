package com.richcomes.garage.notification.service;

import com.richcomes.garage.audit.service.AuditLogService;
import com.richcomes.garage.audit.service.SystemAuditActor;

import com.richcomes.garage.notification.dto.NotificationResponse;
import com.richcomes.garage.notification.dto.NotificationSendRequest;

import com.richcomes.garage.notification.entity.Notification;

import com.richcomes.garage.notification.enums.NotificationChannel;
import com.richcomes.garage.notification.enums.NotificationStatus;
import com.richcomes.garage.notification.enums.NotificationType;
import com.richcomes.garage.notification.enums.NotificationDeliveryStatus;

import com.richcomes.garage.notification.repository.NotificationRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationServiceTest {

    private static final Long NOTIFICATION_ID = 1L;

    private static final Long AUDIT_ACTOR_ID = 99L;

    private static final String MESSAGE_SID =
            "SM0123456789abcdef0123456789abcdef";

    @Mock
    private NotificationRepository repository;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private NotificationConsentService consentService;

    @Mock
    private SystemAuditActor systemAuditActor;

    private NotificationService service;

    // =====================================================
    // TEST SETUP
    // =====================================================

    @BeforeEach
    void setUp() {

        service = new NotificationService(
                repository,
                auditLogService,
                consentService,
                systemAuditActor
        );

        when(systemAuditActor.getId())
                .thenReturn(AUDIT_ACTOR_ID);

        when(consentService.isAllowed(
                anyLong(),
                any(NotificationChannel.class),
                anyString()
        )).thenReturn(true);

        when(repository.save(any(Notification.class)))
                .thenAnswer(invocation -> {

                    Notification notification =
                            invocation.getArgument(0);

                    ReflectionTestUtils.setField(
                            notification,
                            "id",
                            NOTIFICATION_ID
                    );

                    return notification;
                });
    }

    // =====================================================
    // CREATE SMS NOTIFICATION
    // =====================================================

    @Test
    void validSmsRequestShouldBeQueued() {

        NotificationResponse response =
                service.sendNotification(validRequest());

        assertEquals(
                NotificationStatus.PENDING,
                response.getStatus()
        );

        assertEquals(
                NotificationChannel.SMS,
                response.getChannel()
        );

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                response.getDeliveryStatus()
        );

        assertEquals(
                0,
                response.getRetryCount()
        );

        verify(repository)
                .save(any(Notification.class));
    }

    // =====================================================
    // CREATE EMAIL NOTIFICATION
    // =====================================================

    @Test
    void validEmailRequestShouldBeQueued() {

        NotificationSendRequest request =
                validRequest();

        request.setChannel(
                NotificationChannel.EMAIL
        );

        request.setRecipient(
                "customer@example.com"
        );

        NotificationResponse response =
                service.sendNotification(request);

        assertEquals(
                NotificationStatus.PENDING,
                response.getStatus()
        );

        assertEquals(
                NotificationChannel.EMAIL,
                response.getChannel()
        );

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                response.getDeliveryStatus()
        );

        assertNull(response.getProviderMessageId());

        assertNull(response.getDeliveredAt());
    }

    // =====================================================
    // B03 - DELIVERY TRACKING INITIALIZATION
    // =====================================================

    @Test
    void newNotificationShouldInitializeDeliveryFields() {

        NotificationResponse response =
                service.sendNotification(validRequest());

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                response.getDeliveryStatus()
        );

        assertNull(response.getDeliveredAt());

        assertNull(response.getProviderErrorCode());

        assertNull(response.getLastCallbackAt());

        assertNull(response.getProviderMessageId());

        assertNull(response.getNextRetryAt());

        assertNull(response.getSentAt());

        assertNull(response.getFailureReason());
    }

    @Test
    void newNotificationShouldPersistUnknownDeliveryStatus() {

        service.sendNotification(validRequest());

        ArgumentCaptor<Notification> captor =
                ArgumentCaptor.forClass(
                        Notification.class
                );

        verify(repository)
                .save(captor.capture());

        Notification saved =
                captor.getValue();

        assertEquals(
                NotificationStatus.PENDING,
                saved.getStatus()
        );

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                saved.getDeliveryStatus()
        );

        assertNull(saved.getDeliveredAt());

        assertNull(saved.getProviderErrorCode());

        assertNull(saved.getLastCallbackAt());
    }

    // =====================================================
    // CUSTOMER CONSENT VALIDATION
    // =====================================================

    @Test
    void missingConsentShouldPreventCreation() {

        when(consentService.isAllowed(
                anyLong(),
                any(NotificationChannel.class),
                anyString()
        )).thenReturn(false);

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.sendNotification(
                                validRequest()
                        )
                );

        assertEquals(
                403,
                exception.getStatusCode().value()
        );

        verify(repository, never()).save(any());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void consentShouldBeCheckedBeforeCreation() {

        service.sendNotification(validRequest());

        var order = inOrder(
                consentService,
                systemAuditActor,
                repository
        );

        order.verify(consentService).isAllowed(
                1L,
                NotificationChannel.SMS,
                "+94771234567"
        );

        order.verify(systemAuditActor).getId();

        order.verify(repository)
                .save(any(Notification.class));
    }

    @Test
    void customerServiceFailureShouldPreventCreation() {

        when(consentService.isAllowed(
                anyLong(),
                any(NotificationChannel.class),
                anyString()
        )).thenThrow(
                new IllegalStateException(
                        "Customer service unavailable"
                )
        );

        assertThrows(
                IllegalStateException.class,
                () -> service.sendNotification(
                        validRequest()
                )
        );

        verify(repository, never()).save(any());

        verifyNoInteractions(auditLogService);
    }

    // =====================================================
    // SYSTEM AUDIT ACTOR
    // =====================================================

    @Test
    void missingAuditActorShouldPreventCreation() {

        when(systemAuditActor.getId())
                .thenThrow(
                        new IllegalStateException(
                                "Approved actor required"
                        )
                );

        assertThrows(
                IllegalStateException.class,
                () -> service.sendNotification(
                        validRequest()
                )
        );

        verify(repository, never()).save(any());

        verifyNoInteractions(auditLogService);
    }

    // =====================================================
    // REQUEST VALIDATION
    // =====================================================

    @Test
    void nullRequestShouldBeRejected() {

        assertBadRequest(
                () -> service.sendNotification(null)
        );

        verifyNoInteractions(repository);
    }

    @Test
    void nullMessageShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setMessage(null);

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void blankMessageShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setMessage(" ");

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void longMessageShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setMessage(
                "A".repeat(5001)
        );

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void maximumMessageLengthShouldBeAccepted() {

        NotificationSendRequest request =
                validRequest();

        // Test the general service limit using EMAIL.
        // SMS has an additional provider-specific limit.

        request.setChannel(NotificationChannel.EMAIL);

        request.setRecipient("customer@example.com");

        request.setMessage(
                "A".repeat(5000)
        );

        NotificationResponse response =
                service.sendNotification(request);

        assertEquals(
                5000,
                response.getMessage().length()
        );

        assertEquals(
                NotificationStatus.PENDING,
                response.getStatus()
        );
    }

    @Test
    void nullChannelShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setChannel(null);

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void nullTypeShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setType(null);

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    // =====================================================
    // RECIPIENT VALIDATION
    // =====================================================

    @Test
    void nullRecipientShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setRecipient(null);

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void blankRecipientShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setRecipient("   ");

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void oversizedRecipientShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setRecipient(
                "A".repeat(151)
        );

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void invalidSmsRecipientShouldBeMarkedFailedWhenConsentAllows() {

        NotificationSendRequest request =
                validRequest();

        request.setRecipient("invalid-number");

        NotificationResponse response =
                service.sendNotification(request);

        assertEquals(
                NotificationStatus.FAILED,
                response.getStatus()
        );

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                response.getDeliveryStatus()
        );

        assertNotNull(response.getFailureReason());
    }

    @Test
    void invalidEmailShouldBeMarkedFailedWhenConsentAllows() {

        NotificationSendRequest request =
                validRequest();

        request.setChannel(
                NotificationChannel.EMAIL
        );

        request.setRecipient("invalid-email");

        NotificationResponse response =
                service.sendNotification(request);

        assertEquals(
                NotificationStatus.FAILED,
                response.getStatus()
        );

        assertNotNull(response.getFailureReason());
    }

    @Test
    void recipientWhitespaceShouldBeTrimmed() {

        NotificationSendRequest request =
                validRequest();

        request.setRecipient(
                "  +94771234567  "
        );

        NotificationResponse response =
                service.sendNotification(request);

        assertEquals(
                "+94771234567",
                response.getRecipient()
        );

        verify(consentService).isAllowed(
                1L,
                NotificationChannel.SMS,
                "+94771234567"
        );
    }

    @Test
    void messageWhitespaceShouldBeTrimmed() {

        NotificationSendRequest request =
                validRequest();

        request.setMessage(
                "  Service reminder  "
        );

        NotificationResponse response =
                service.sendNotification(request);

        assertEquals(
                "Service reminder",
                response.getMessage()
        );
    }

    // =====================================================
    // RELATIONSHIP ID VALIDATION
    // =====================================================

    @Test
    void invalidCustomerIdShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setCustomerId(0L);

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void negativeCustomerIdShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setCustomerId(-1L);

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void invalidVehicleIdShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setVehicleId(0L);

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void invalidAppointmentIdShouldBeRejected() {

        NotificationSendRequest request =
                validRequest();

        request.setAppointmentId(-1L);

        assertBadRequest(
                () -> service.sendNotification(request)
        );
    }

    @Test
    void optionalVehicleAndAppointmentIdsMayBeNull() {

        NotificationSendRequest request =
                validRequest();

        request.setVehicleId(null);

        request.setAppointmentId(null);

        NotificationResponse response =
                service.sendNotification(request);

        assertNull(response.getVehicleId());

        assertNull(response.getAppointmentId());

        assertEquals(
                NotificationStatus.PENDING,
                response.getStatus()
        );
    }

    // =====================================================
    // AUDIT LOGGING
    // =====================================================

    @Test
    void notificationCreationShouldGenerateAuditLog() {

        service.sendNotification(validRequest());

        verify(auditLogService).logEvent(
                eq(AUDIT_ACTOR_ID),
                eq("CREATE"),
                eq("NOTIFICATION"),
                eq(NOTIFICATION_ID),
                isNull(),
                contains("deliveryStatus=UNKNOWN"),
                anyString(),
                isNull()
        );
    }

    @Test
    void smsRecipientShouldBeMaskedInAuditLog() {

        service.sendNotification(validRequest());

        ArgumentCaptor<String> captor =
                ArgumentCaptor.forClass(
                        String.class
                );

        verify(auditLogService).logEvent(
                eq(AUDIT_ACTOR_ID),
                eq("CREATE"),
                eq("NOTIFICATION"),
                eq(NOTIFICATION_ID),
                isNull(),
                captor.capture(),
                anyString(),
                isNull()
        );

        String auditValue =
                captor.getValue();

        assertFalse(
                auditValue.contains("+94771234567")
        );

        assertTrue(
                auditValue.contains("****")
        );
    }

    @Test
    void emailRecipientShouldBeMaskedInAuditLog() {

        NotificationSendRequest request =
                validRequest();

        request.setChannel(
                NotificationChannel.EMAIL
        );

        request.setRecipient(
                "customer@example.com"
        );

        service.sendNotification(request);

        ArgumentCaptor<String> captor =
                ArgumentCaptor.forClass(
                        String.class
                );

        verify(auditLogService).logEvent(
                eq(AUDIT_ACTOR_ID),
                eq("CREATE"),
                eq("NOTIFICATION"),
                eq(NOTIFICATION_ID),
                isNull(),
                captor.capture(),
                anyString(),
                isNull()
        );

        assertFalse(
                captor.getValue()
                        .contains("customer@example.com")
        );

        assertTrue(
                captor.getValue()
                        .contains("cu****@example.com")
        );
    }

    // =====================================================
    // MANUAL RETRY PROTECTION
    // =====================================================

    @Test
    void manualRetryShouldBeBlocked() {

        Notification notification =
                new Notification();

        notification.setStatus(
                NotificationStatus.FAILED
        );

        when(repository.findByIdForUpdate(1L))
                .thenReturn(
                        Optional.of(notification)
                );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.retryNotification(1L)
                );

        assertEquals(
                409,
                exception.getStatusCode().value()
        );

        assertEquals(
                NotificationStatus.FAILED,
                notification.getStatus()
        );

        verify(repository, never()).save(any());
    }

    @Test
    void retryUnknownNotificationShouldReturn404() {

        when(repository.findByIdForUpdate(1L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.retryNotification(1L)
                );

        assertEquals(
                404,
                exception.getStatusCode().value()
        );
    }

    @Test
    void invalidRetryIdShouldReturn400() {

        assertBadRequest(
                () -> service.retryNotification(0L)
        );

        verifyNoInteractions(repository);
    }

    // =====================================================
    // DELETION PROTECTION
    // =====================================================

    @Test
    void deletionShouldBeBlocked() {

        when(repository.findById(1L))
                .thenReturn(
                        Optional.of(new Notification())
                );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.deleteNotification(1L)
                );

        assertEquals(
                409,
                exception.getStatusCode().value()
        );

        verify(repository, never()).delete(any());

        verify(repository, never()).deleteById(any());
    }

    @Test
    void deletionOfUnknownNotificationShouldReturn404() {

        when(repository.findById(1L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.deleteNotification(1L)
                );

        assertEquals(
                404,
                exception.getStatusCode().value()
        );
    }

    // =====================================================
    // GET NOTIFICATION BY ID
    // =====================================================

    @Test
    void unknownNotificationShouldReturn404() {

        when(repository.findById(1L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.getNotificationById(1L)
                );

        assertEquals(
                404,
                exception.getStatusCode().value()
        );
    }

    @Test
    void invalidNotificationIdShouldReturn400() {

        assertBadRequest(
                () -> service.getNotificationById(0L)
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldReturnNotificationById() {

        Notification notification =
                deliveredNotification();

        when(repository.findById(1L))
                .thenReturn(
                        Optional.of(notification)
                );

        NotificationResponse response =
                service.getNotificationById(1L);

        assertEquals(
                NOTIFICATION_ID,
                response.getId()
        );

        assertEquals(
                NotificationDeliveryStatus.DELIVERED,
                response.getDeliveryStatus()
        );
    }

    // =====================================================
    // PAGINATION VALIDATION
    // =====================================================

    @Test
    void invalidPaginationShouldBeRejected() {

        assertBadRequest(
                () -> service.getAllNotifications(
                        null,
                        null,
                        -1,
                        10
                )
        );
    }

    @Test
    void zeroPageSizeShouldBeRejected() {

        assertBadRequest(
                () -> service.getAllNotifications(
                        null,
                        null,
                        0,
                        0
                )
        );
    }

    @Test
    void oversizedPageShouldBeRejected() {

        assertBadRequest(
                () -> service.getAllNotifications(
                        null,
                        null,
                        0,
                        101
                )
        );
    }

    @Test
    void shouldReturnPaginatedNotifications() {

        Notification notification =
                new Notification();

        notification.setMessage(
                "Test notification"
        );

        when(repository.findAllByOrderByCreatedAtDescIdDesc(
                any()
        )).thenReturn(
                new PageImpl<>(
                        List.of(notification)
                )
        );

        var result =
                service.getAllNotifications(
                        null,
                        null,
                        0,
                        10
                );

        assertEquals(
                1L,
                result.getTotalElements()
        );

        assertEquals(
                "Test notification",
                result.getContent()
                        .getFirst()
                        .getMessage()
        );

        verify(repository)
                .findAllByOrderByCreatedAtDescIdDesc(
                        PageRequest.of(0, 10)
                );
    }

    // =====================================================
    // PAGINATION FILTERS
    // =====================================================

    @Test
    void shouldFilterNotificationsByStatus() {

        when(repository.findByStatusOrderByCreatedAtDescIdDesc(
                eq(NotificationStatus.SENT),
                any()
        )).thenReturn(
                new PageImpl<>(
                        List.of(deliveredNotification())
                )
        );

        var result =
                service.getAllNotifications(
                        NotificationStatus.SENT,
                        null,
                        0,
                        10
                );

        assertEquals(
                1L,
                result.getTotalElements()
        );

        verify(repository)
                .findByStatusOrderByCreatedAtDescIdDesc(
                        NotificationStatus.SENT,
                        PageRequest.of(0, 10)
                );
    }

    @Test
    void shouldFilterNotificationsByChannel() {

        when(repository.findByChannelOrderByCreatedAtDescIdDesc(
                eq(NotificationChannel.SMS),
                any()
        )).thenReturn(
                new PageImpl<>(
                        List.of(deliveredNotification())
                )
        );

        var result =
                service.getAllNotifications(
                        null,
                        NotificationChannel.SMS,
                        0,
                        10
                );

        assertEquals(
                1L,
                result.getTotalElements()
        );

        verify(repository)
                .findByChannelOrderByCreatedAtDescIdDesc(
                        NotificationChannel.SMS,
                        PageRequest.of(0, 10)
                );
    }

    @Test
    void shouldFilterByStatusAndChannel() {

        when(repository
                .findByStatusAndChannelOrderByCreatedAtDescIdDesc(
                        eq(NotificationStatus.SENT),
                        eq(NotificationChannel.SMS),
                        any()
                )).thenReturn(
                        new PageImpl<>(
                                List.of(deliveredNotification())
                        )
                );

        var result =
                service.getAllNotifications(
                        NotificationStatus.SENT,
                        NotificationChannel.SMS,
                        0,
                        10
                );

        assertEquals(
                1L,
                result.getTotalElements()
        );

        verify(repository)
                .findByStatusAndChannelOrderByCreatedAtDescIdDesc(
                        NotificationStatus.SENT,
                        NotificationChannel.SMS,
                        PageRequest.of(0, 10)
                );
    }

    // =====================================================
    // CUSTOMER NOTIFICATIONS
    // =====================================================

    @Test
    void shouldReturnNotificationsByCustomer() {

        when(repository.findByCustomerIdOrderByCreatedAtDesc(
                1L
        )).thenReturn(
                List.of(deliveredNotification())
        );

        List<NotificationResponse> result =
                service.getNotificationsByCustomer(1L);

        assertEquals(1, result.size());

        assertEquals(
                1L,
                result.getFirst().getCustomerId()
        );
    }

    @Test
    void invalidCustomerQueryIdShouldBeRejected() {

        assertBadRequest(
                () -> service.getNotificationsByCustomer(0L)
        );
    }

    // =====================================================
    // VEHICLE NOTIFICATIONS
    // =====================================================

    @Test
    void shouldReturnNotificationsByVehicle() {

        when(repository.findByVehicleIdOrderByCreatedAtDesc(
                2L
        )).thenReturn(
                List.of(deliveredNotification())
        );

        List<NotificationResponse> result =
                service.getNotificationsByVehicle(2L);

        assertEquals(1, result.size());

        assertEquals(
                2L,
                result.getFirst().getVehicleId()
        );
    }

    @Test
    void invalidVehicleQueryIdShouldBeRejected() {

        assertBadRequest(
                () -> service.getNotificationsByVehicle(-1L)
        );
    }

    // =====================================================
    // B03 - DTO DELIVERY STATUS MAPPING
    // =====================================================

    @Test
    void shouldMapDeliveredNotificationFields() {

        Notification notification =
                deliveredNotification();

        NotificationResponse response =
                service.mapToResponse(notification);

        assertEquals(
                notification.getId(),
                response.getId()
        );

        assertEquals(
                NotificationStatus.SENT,
                response.getStatus()
        );

        assertEquals(
                NotificationDeliveryStatus.DELIVERED,
                response.getDeliveryStatus()
        );

        assertEquals(
                notification.getDeliveredAt(),
                response.getDeliveredAt()
        );

        assertEquals(
                notification.getLastCallbackAt(),
                response.getLastCallbackAt()
        );

        assertEquals(
                MESSAGE_SID,
                response.getProviderMessageId()
        );

        assertNull(response.getProviderErrorCode());
    }

    @Test
    void shouldMapUndeliveredNotificationFields() {

        Notification notification =
                deliveredNotification();

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.UNDELIVERED
        );

        notification.setDeliveredAt(null);

        notification.setProviderErrorCode("30007");

        NotificationResponse response =
                service.mapToResponse(notification);

        assertEquals(
                NotificationStatus.SENT,
                response.getStatus()
        );

        assertEquals(
                NotificationDeliveryStatus.UNDELIVERED,
                response.getDeliveryStatus()
        );

        assertEquals(
                "30007",
                response.getProviderErrorCode()
        );

        assertNull(response.getDeliveredAt());

        assertEquals(
                notification.getLastCallbackAt(),
                response.getLastCallbackAt()
        );
    }

    @Test
    void shouldMapRetryInformation() {

        Notification notification =
                new Notification();

        Instant nextRetry =
                Instant.parse("2027-01-01T10:00:00Z");

        notification.setStatus(
                NotificationStatus.PENDING
        );

        notification.setRetryCount(2);

        notification.setNextRetryAt(nextRetry);

        notification.setProviderErrorCode(
                "PROVIDER_ERROR"
        );

        NotificationResponse response =
                service.mapToResponse(notification);

        assertEquals(
                2,
                response.getRetryCount()
        );

        assertEquals(
                nextRetry,
                response.getNextRetryAt()
        );

        assertEquals(
                "PROVIDER_ERROR",
                response.getProviderErrorCode()
        );
    }

    @Test
    void shouldMapUnknownDeliveryStatus() {

        Notification notification =
                new Notification();

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.UNKNOWN
        );

        NotificationResponse response =
                service.mapToResponse(notification);

        assertEquals(
                NotificationDeliveryStatus.UNKNOWN,
                response.getDeliveryStatus()
        );

        assertNull(response.getDeliveredAt());

        assertNull(response.getLastCallbackAt());

        assertNull(response.getProviderErrorCode());
    }

    // =====================================================
    // TEST HELPERS
    // =====================================================

    private NotificationSendRequest validRequest() {

        NotificationSendRequest request =
                new NotificationSendRequest();

        request.setCustomerId(1L);

        request.setVehicleId(2L);

        request.setAppointmentId(3L);

        request.setType(
                NotificationType.SERVICE_REMINDER
        );

        request.setChannel(
                NotificationChannel.SMS
        );

        request.setRecipient(
                "+94771234567"
        );

        request.setMessage(
                "Your vehicle is due for service."
        );

        return request;
    }

    private Notification deliveredNotification() {

        Notification notification =
                new Notification();

        ReflectionTestUtils.setField(
                notification,
                "id",
                NOTIFICATION_ID
        );

        notification.setCustomerId(1L);

        notification.setVehicleId(2L);

        notification.setAppointmentId(3L);

        notification.setType(
                NotificationType.SERVICE_REMINDER
        );

        notification.setChannel(
                NotificationChannel.SMS
        );

        notification.setRecipient(
                "+94771234567"
        );

        notification.setMessage(
                "Service reminder"
        );

        notification.setStatus(
                NotificationStatus.SENT
        );

        notification.setDeliveryStatus(
                NotificationDeliveryStatus.DELIVERED
        );

        notification.setProviderMessageId(
                MESSAGE_SID
        );

        notification.setSentAt(
                LocalDateTime.of(
                        2026, 11, 26, 18, 30
                )
        );

        Instant deliveredAt =
                Instant.parse(
                        "2026-11-26T13:00:05Z"
                );

        notification.setDeliveredAt(
                deliveredAt
        );

        notification.setLastCallbackAt(
                deliveredAt
        );

        return notification;
    }

    private void assertBadRequest(
            org.junit.jupiter.api.function.Executable action) {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        action
                );

        assertEquals(
                400,
                exception.getStatusCode().value()
        );

        verify(repository, never()).save(any());
    }
}
