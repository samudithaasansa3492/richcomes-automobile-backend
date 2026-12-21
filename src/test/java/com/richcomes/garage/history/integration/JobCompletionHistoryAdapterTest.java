package com.richcomes.garage.history.integration;

import com.richcomes.garage.audit.actor.AuditActor;
import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.history.dto.ServiceHistoryCreateRequest;
import com.richcomes.garage.history.dto.ServiceHistoryResponse;
import com.richcomes.garage.history.service.ServiceHistoryService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobCompletionHistoryAdapterTest {

    private static final UUID TECHNICIAN_ID =
            UUID.fromString("550e8400-e29b-41d4-a716-446655440000");

    @Mock
    private ServiceHistoryService serviceHistoryService;

    @InjectMocks
    private JobCompletionHistoryAdapter adapter;

    private JobCompletionHistoryAdapter.JobCompletionRequest
            validRequest;

    private static final LocalDate SERVICE_DATE =
            LocalDate.of(2024, 1, 15);

    private static final LocalDate NEXT_SERVICE_DATE =
            LocalDate.of(2024, 7, 15);

    @BeforeEach
    void setUp() {

        validRequest =
                new JobCompletionHistoryAdapter
                        .JobCompletionRequest();

        validRequest.setJobId(100L);
        validRequest.setVehicleId(10L);
        validRequest.setServiceDate(SERVICE_DATE);
        validRequest.setOdometer(50000);

        validRequest.setSummary(
                "Regular service - oil change, filter replacement"
        );

        validRequest.setTechnicianId(TECHNICIAN_ID);
        validRequest.setInvoiceId(200L);

        validRequest.setTotalCost(
                new BigDecimal("15000.00")
        );

        validRequest.setNextServiceDate(
                NEXT_SERVICE_DATE
        );
    }

    private AuditActor completionActor() {
        return AuditActor.fromAuthenticatedPrincipal(new AccountPrincipal(
                42L, TECHNICIAN_ID, "synthetic.owner", java.util.Set.of("OWNER"),
                java.util.Set.of("service:update")));
    }

    @Test
    void authenticatedCompletionUsesExplicitAccountAndAuthoritativeSnapshot() {
        mockNoExistingHistory();
        ServiceHistoryResponse expected = createHistoryResponse();
        when(serviceHistoryService.recordHistoryFromAuthenticatedJobCompletion(
                any(ServiceHistoryCreateRequest.class), eq(42L))).thenReturn(expected);
        assertSame(expected, adapter.createHistoryFromAuthenticatedJobCompletion(validRequest, completionActor()));
        var request = ArgumentCaptor.forClass(ServiceHistoryCreateRequest.class);
        verify(serviceHistoryService).recordHistoryFromAuthenticatedJobCompletion(request.capture(), eq(42L));
        assertEquals(100L, request.getValue().getJobId());
        assertEquals(10L, request.getValue().getVehicleId());
        assertEquals(TECHNICIAN_ID, request.getValue().getTechnicianId());
        assertEquals(new BigDecimal("15000.00"), request.getValue().getTotalCost());
        assertEquals(50000, request.getValue().getOdometer());
        verify(serviceHistoryService).findExistingHistoryByJobId(100L);
        verifyNoMoreInteractions(serviceHistoryService);
    }

    @Test
    void authenticatedCompletionRejectsNonUserAndMissingActorBeforeLookup() {
        assertThrows(NullPointerException.class,
                () -> adapter.createHistoryFromAuthenticatedJobCompletion(validRequest, null));
        assertThrows(IllegalStateException.class, () -> adapter.createHistoryFromAuthenticatedJobCompletion(
                validRequest, AuditActor.forSystemOperation(AuditActor.SystemOperation.REMINDER_SCHEDULER)));
        assertThrows(IllegalStateException.class, () -> adapter.createHistoryFromAuthenticatedJobCompletion(
                validRequest, AuditActor.forGuestOperation(AuditActor.GuestOperation.APPOINTMENT_BOOKING)));
        verifyNoInteractions(serviceHistoryService);
    }

    @Test
    void genuineCompletionRejectsPreexistingHistoryRatherThanSilentlyReusingIt() {
        when(serviceHistoryService.findExistingHistoryByJobId(100L))
                .thenReturn(Optional.of(createHistoryResponse()));
        assertThrows(IllegalStateException.class,
                () -> adapter.createHistoryFromAuthenticatedJobCompletion(validRequest, completionActor()));
        verify(serviceHistoryService).findExistingHistoryByJobId(100L);
        verifyNoMoreInteractions(serviceHistoryService);
    }

    @Test
    void authenticatedCompletionRejectsIncompleteSnapshotBeforeLookup() {
        validRequest.setTotalCost(null);
        assertThrows(IllegalArgumentException.class,
                () -> adapter.createHistoryFromAuthenticatedJobCompletion(validRequest, completionActor()));
        verifyNoInteractions(serviceHistoryService);
    }

    @Test
    void authenticatedCompletionPropagatesMandatoryHistoryFailure() {
        mockNoExistingHistory();
        when(serviceHistoryService.recordHistoryFromAuthenticatedJobCompletion(
                any(ServiceHistoryCreateRequest.class), eq(42L)))
                .thenThrow(new IllegalStateException("synthetic audit failure"));
        assertThrows(IllegalStateException.class,
                () -> adapter.createHistoryFromAuthenticatedJobCompletion(validRequest, completionActor()));
        verify(serviceHistoryService).findExistingHistoryByJobId(100L);
        verify(serviceHistoryService).recordHistoryFromAuthenticatedJobCompletion(any(), eq(42L));
        verifyNoMoreInteractions(serviceHistoryService);
    }

    @Test
    void bothAuthenticatedCompletionEntrypointsRequireExistingTransaction() throws Exception {
        var adapterTx = JobCompletionHistoryAdapter.class.getMethod(
                "createHistoryFromAuthenticatedJobCompletion",
                JobCompletionHistoryAdapter.JobCompletionRequest.class, AuditActor.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        var serviceTx = ServiceHistoryService.class.getMethod(
                "recordHistoryFromAuthenticatedJobCompletion",
                ServiceHistoryCreateRequest.class, Long.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        assertEquals(org.springframework.transaction.annotation.Propagation.MANDATORY, adapterTx.propagation());
        assertEquals(org.springframework.transaction.annotation.Propagation.MANDATORY, serviceTx.propagation());
    }

    // =====================================================
    // VALID JOB COMPLETION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_withValidRequest_createsHistory() {

        ServiceHistoryResponse expectedResponse =
                createHistoryResponse();

        mockNoExistingHistory();

        when(serviceHistoryService.recordServiceHistory(
                any(ServiceHistoryCreateRequest.class)
        )).thenReturn(expectedResponse);

        ServiceHistoryResponse response =
                adapter.createHistoryFromJobCompletion(
                        validRequest
                );

        assertNotNull(response);
        assertEquals(1L, response.getId());
        assertEquals(100L, response.getJobId());
        assertEquals(10L, response.getVehicleId());

        verify(serviceHistoryService)
                .findExistingHistoryByJobId(100L);

        verify(serviceHistoryService)
                .recordServiceHistory(
                        any(ServiceHistoryCreateRequest.class)
                );
    }

    // =====================================================
    // F1 - IDEMPOTENCY AND DUPLICATE PREVENTION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_returnsExistingHistory() {

        ServiceHistoryResponse existing =
                createHistoryResponse();

        when(serviceHistoryService.findExistingHistoryByJobId(
                100L
        )).thenReturn(Optional.of(existing));

        ServiceHistoryResponse result =
                adapter.createHistoryFromJobCompletion(
                        validRequest
                );

        assertSame(existing, result);

        verify(serviceHistoryService)
                .findExistingHistoryByJobId(100L);

        verify(serviceHistoryService, never())
                .recordServiceHistory(
                        any(ServiceHistoryCreateRequest.class)
                );
    }

    @Test
    void createHistoryFromJobCompletion_repeatedEventCreatesOnlyOnce() {

        ServiceHistoryResponse existing =
                createHistoryResponse();

        when(serviceHistoryService.findExistingHistoryByJobId(
                100L
        )).thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));

        when(serviceHistoryService.recordServiceHistory(
                any(ServiceHistoryCreateRequest.class)
        )).thenReturn(existing);

        ServiceHistoryResponse first =
                adapter.createHistoryFromJobCompletion(
                        validRequest
                );

        ServiceHistoryResponse second =
                adapter.createHistoryFromJobCompletion(
                        validRequest
                );

        assertEquals(first.getId(), second.getId());
        assertEquals(first.getJobId(), second.getJobId());

        verify(serviceHistoryService, times(2))
                .findExistingHistoryByJobId(100L);

        verify(serviceHistoryService, times(1))
                .recordServiceHistory(
                        any(ServiceHistoryCreateRequest.class)
                );
    }

    @Test
    void createHistoryFromJobCompletion_rejectsExistingHistoryForDifferentVehicle() {

        ServiceHistoryResponse existing =
                createHistoryResponse();

        existing.setVehicleId(999L);

        when(serviceHistoryService.findExistingHistoryByJobId(
                100L
        )).thenReturn(Optional.of(existing));

        assertThrows(
                IllegalStateException.class,
                () -> adapter.createHistoryFromJobCompletion(
                        validRequest
                )
        );

        verify(serviceHistoryService, never())
                .recordServiceHistory(
                        any(ServiceHistoryCreateRequest.class)
                );
    }

    // =====================================================
    // NULL REQUEST VALIDATION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_withNullRequest_throwsException() {

        assertThrows(
                IllegalArgumentException.class,
                () -> adapter.createHistoryFromJobCompletion(
                        null
                )
        );

        verifyNoInteractions(serviceHistoryService);
    }

    // =====================================================
    // JOB ID VALIDATION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_withNullJobId_throwsException() {

        validRequest.setJobId(null);

        assertInvalidRequest();
        verifyNoInteractions(serviceHistoryService);
    }

    @Test
    void createHistoryFromJobCompletion_withZeroJobId_throwsException() {

        validRequest.setJobId(0L);

        assertInvalidRequest();
        verifyNoInteractions(serviceHistoryService);
    }

    @Test
    void createHistoryFromJobCompletion_withNegativeJobId_throwsException() {

        validRequest.setJobId(-1L);

        assertInvalidRequest();
        verifyNoInteractions(serviceHistoryService);
    }

    // =====================================================
    // VEHICLE ID VALIDATION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_withNullVehicleId_throwsException() {

        validRequest.setVehicleId(null);

        assertInvalidRequest();
        verifyNoInteractions(serviceHistoryService);
    }

    @Test
    void createHistoryFromJobCompletion_withZeroVehicleId_throwsException() {

        validRequest.setVehicleId(0L);

        assertInvalidRequest();
        verifyNoInteractions(serviceHistoryService);
    }

    @Test
    void createHistoryFromJobCompletion_withNegativeVehicleId_throwsException() {

        validRequest.setVehicleId(-1L);

        assertInvalidRequest();
        verifyNoInteractions(serviceHistoryService);
    }

    // =====================================================
    // SERVICE DATE VALIDATION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_withNullServiceDate_throwsException() {

        validRequest.setServiceDate(null);

        assertInvalidRequest();
    }

    // =====================================================
    // ODOMETER VALIDATION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_withNullOdometer_throwsException() {

        validRequest.setOdometer(null);

        assertInvalidRequest();
    }

    @Test
    void createHistoryFromJobCompletion_withNegativeOdometer_throwsException() {

        validRequest.setOdometer(-1);

        assertInvalidRequest();
    }

    @Test
    void createHistoryFromJobCompletion_withZeroOdometer_isAllowed() {

        validRequest.setOdometer(0);

        mockNoExistingHistory();

        ServiceHistoryResponse expected =
                createHistoryResponse();

        expected.setOdometer(0);

        when(serviceHistoryService.recordServiceHistory(
                any(ServiceHistoryCreateRequest.class)
        )).thenReturn(expected);

        ServiceHistoryResponse response =
                adapter.createHistoryFromJobCompletion(
                        validRequest
                );

        assertEquals(0, response.getOdometer());
    }

    // =====================================================
    // SUMMARY VALIDATION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_withNullSummary_throwsException() {

        validRequest.setSummary(null);

        assertInvalidRequest();
    }

    @Test
    void createHistoryFromJobCompletion_withBlankSummary_throwsException() {

        validRequest.setSummary("   ");

        assertInvalidRequest();
    }

    // =====================================================
    // TECHNICIAN ID VALIDATION
    // =====================================================

    @Test
        void createHistoryFromJobCompletion_withNullTechnicianId_throwsException() {

        validRequest.setTechnicianId(null);

        assertInvalidRequest();

        verify(serviceHistoryService)
                .findExistingHistoryByJobId(100L);
        }
    // =====================================================
    // INVOICE ID VALIDATION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_withNullInvoiceId_isAllowed() {

        validRequest.setInvoiceId(null);

        mockNoExistingHistory();

        ServiceHistoryResponse expected =
                createHistoryResponse();

        expected.setInvoiceId(null);

        when(serviceHistoryService.recordServiceHistory(
                any(ServiceHistoryCreateRequest.class)
        )).thenReturn(expected);

        ServiceHistoryResponse response =
                adapter.createHistoryFromJobCompletion(
                        validRequest
                );

        assertNull(response.getInvoiceId());

        verify(serviceHistoryService)
                .recordServiceHistory(
                        argThat(request ->
                                request.getInvoiceId() == null)
                );
    }

    @Test
    void createHistoryFromJobCompletion_withZeroInvoiceId_throwsException() {

        validRequest.setInvoiceId(0L);

        assertInvalidRequest();
    }

    @Test
    void createHistoryFromJobCompletion_withNegativeInvoiceId_throwsException() {

        validRequest.setInvoiceId(-1L);

        assertInvalidRequest();
    }

    // =====================================================
    // TOTAL COST VALIDATION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_withNullTotalCost_throwsException() {

        validRequest.setTotalCost(null);

        assertInvalidRequest();
    }

    @Test
    void createHistoryFromJobCompletion_withNegativeTotalCost_throwsException() {

        validRequest.setTotalCost(
                new BigDecimal("-100.00")
        );

        assertInvalidRequest();
    }

    @Test
    void createHistoryFromJobCompletion_withExcessiveTotalCost_throwsException() {

        validRequest.setTotalCost(
                new BigDecimal("10000000000.00")
        );

        assertInvalidRequest();
    }

    @Test
    void createHistoryFromJobCompletion_withExcessiveDecimalPlaces_throwsException() {

        validRequest.setTotalCost(
                new BigDecimal("15000.123")
        );

        assertInvalidRequest();
    }

    @Test
    void createHistoryFromJobCompletion_withZeroCost_isAllowed() {

        validRequest.setTotalCost(
                new BigDecimal("0.00")
        );

        mockNoExistingHistory();

        ServiceHistoryResponse expected =
                createHistoryResponse();

        expected.setTotalCost(
                new BigDecimal("0.00")
        );

        when(serviceHistoryService.recordServiceHistory(
                any(ServiceHistoryCreateRequest.class)
        )).thenReturn(expected);

        ServiceHistoryResponse response =
                adapter.createHistoryFromJobCompletion(
                        validRequest
                );

        assertEquals(
                new BigDecimal("0.00"),
                response.getTotalCost()
        );
    }

    // =====================================================
    // NEXT SERVICE DATE VALIDATION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_withNextServiceDateBeforeServiceDate_throwsException() {

        validRequest.setNextServiceDate(
                SERVICE_DATE.minusDays(1)
        );

        assertInvalidRequest();
    }

    @Test
    void createHistoryFromJobCompletion_withNextServiceDateEqualToServiceDate_throwsException() {

        validRequest.setNextServiceDate(
                SERVICE_DATE
        );

        assertInvalidRequest();
    }

    @Test
    void createHistoryFromJobCompletion_withNextServiceDateAfterServiceDate_isAllowed() {

        validRequest.setNextServiceDate(
                SERVICE_DATE.plusDays(1)
        );

        mockNoExistingHistory();

        ServiceHistoryResponse expected =
                createHistoryResponse();

        expected.setNextServiceDate(
                SERVICE_DATE.plusDays(1)
        );

        when(serviceHistoryService.recordServiceHistory(
                any(ServiceHistoryCreateRequest.class)
        )).thenReturn(expected);

        ServiceHistoryResponse response =
                adapter.createHistoryFromJobCompletion(
                        validRequest
                );

        assertEquals(
                SERVICE_DATE.plusDays(1),
                response.getNextServiceDate()
        );
    }

    @Test
    void createHistoryFromJobCompletion_withNullNextServiceDate_isAllowed() {

        validRequest.setNextServiceDate(null);

        mockNoExistingHistory();

        ServiceHistoryResponse expected =
                createHistoryResponse();

        expected.setNextServiceDate(null);

        when(serviceHistoryService.recordServiceHistory(
                any(ServiceHistoryCreateRequest.class)
        )).thenReturn(expected);

        ServiceHistoryResponse response =
                adapter.createHistoryFromJobCompletion(
                        validRequest
                );

        assertNotNull(response);
        assertNull(response.getNextServiceDate());

        verify(serviceHistoryService)
                .recordServiceHistory(
                        argThat(request ->
                                request.getNextServiceDate() == null)
                );
    }

    // =====================================================
    // DTO FIELD MAPPING
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_mapsAllFieldsCorrectly() {

        mockNoExistingHistory();

        when(serviceHistoryService.recordServiceHistory(
                any(ServiceHistoryCreateRequest.class)
        )).thenReturn(createHistoryResponse());

        adapter.createHistoryFromJobCompletion(
                validRequest
        );

        ArgumentCaptor<ServiceHistoryCreateRequest> captor =
                ArgumentCaptor.forClass(
                        ServiceHistoryCreateRequest.class
                );

        verify(serviceHistoryService)
                .recordServiceHistory(captor.capture());

        ServiceHistoryCreateRequest request =
                captor.getValue();

        assertEquals(100L, request.getJobId());
        assertEquals(10L, request.getVehicleId());

        assertEquals(
                SERVICE_DATE,
                request.getServiceDate()
        );

        assertEquals(50000, request.getOdometer());

        assertEquals(
                "Regular service - oil change, filter replacement",
                request.getSummary()
        );

        assertEquals(TECHNICIAN_ID, request.getTechnicianId());
        assertEquals(200L, request.getInvoiceId());

        assertEquals(
                new BigDecimal("15000.00"),
                request.getTotalCost()
        );

        assertEquals(
                NEXT_SERVICE_DATE,
                request.getNextServiceDate()
        );
    }

    // =====================================================
    // SERVICE FAILURE PROPAGATION
    // =====================================================

    @Test
    void createHistoryFromJobCompletion_propagatesServiceConflict() {

        mockNoExistingHistory();

        when(serviceHistoryService.recordServiceHistory(
                any(ServiceHistoryCreateRequest.class)
        )).thenThrow(
                new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Service history already exists"
                )
        );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> adapter.createHistoryFromJobCompletion(
                                validRequest
                        )
                );

        assertEquals(
                HttpStatus.CONFLICT,
                exception.getStatusCode()
        );

        verify(serviceHistoryService, times(1))
                .recordServiceHistory(
                        any(ServiceHistoryCreateRequest.class)
                );
    }

    @Test
    void createHistoryFromJobCompletion_propagatesUnexpectedServiceFailure() {

        mockNoExistingHistory();

        when(serviceHistoryService.recordServiceHistory(
                any(ServiceHistoryCreateRequest.class)
        )).thenThrow(
                new IllegalStateException(
                        "History persistence failed"
                )
        );

        IllegalStateException exception =
                assertThrows(
                        IllegalStateException.class,
                        () -> adapter.createHistoryFromJobCompletion(
                                validRequest
                        )
                );

        assertEquals(
                "History persistence failed",
                exception.getMessage()
        );
    }

    @Test
    void createHistoryFromJobCompletion_propagatesLookupFailure() {

        when(serviceHistoryService.findExistingHistoryByJobId(
                100L
        )).thenThrow(
                new IllegalStateException(
                        "History lookup failed"
                )
        );

        assertThrows(
                IllegalStateException.class,
                () -> adapter.createHistoryFromJobCompletion(
                        validRequest
                )
        );

        verify(serviceHistoryService, never())
                .recordServiceHistory(
                        any(ServiceHistoryCreateRequest.class)
                );
    }

    // =====================================================
    // SHARED TEST HELPERS
    // =====================================================

    private void mockNoExistingHistory() {

        when(serviceHistoryService.findExistingHistoryByJobId(
                100L
        )).thenReturn(Optional.empty());
    }

    private void assertInvalidRequest() {

        assertThrows(
                IllegalArgumentException.class,
                () -> adapter.createHistoryFromJobCompletion(
                        validRequest
                )
        );

        verify(serviceHistoryService, never())
                .recordServiceHistory(
                        any(ServiceHistoryCreateRequest.class)
                );
    }

    private ServiceHistoryResponse createHistoryResponse() {

        ServiceHistoryResponse response =
                new ServiceHistoryResponse();

        response.setId(1L);
        response.setJobId(100L);
        response.setVehicleId(10L);
        response.setServiceDate(SERVICE_DATE);
        response.setOdometer(50000);

        response.setSummary(
                "Regular service - oil change, filter replacement"
        );

        response.setTechnicianId(TECHNICIAN_ID);
        response.setInvoiceId(200L);

        response.setTotalCost(
                new BigDecimal("15000.00")
        );

        response.setNextServiceDate(
                NEXT_SERVICE_DATE
        );

        return response;
    }
}
