package com.richcomes.garage.audit.service;

import com.richcomes.garage.audit.dto.AuditLogResponse;
import com.richcomes.garage.audit.entity.AuditLog;
import com.richcomes.garage.audit.repository.AuditLogRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuditLogServiceTest {

    @Mock
    private AuditLogRepository auditLogRepository;

    @InjectMocks
    private AuditLogService auditLogService;

    private AuditLog sampleLog;

    private static final LocalDateTime START =
            LocalDateTime.of(2024, 1, 1, 0, 0);

    private static final LocalDateTime END =
            LocalDateTime.of(2024, 12, 31, 23, 59);

    private static final LocalDateTime TIMESTAMP =
            LocalDateTime.of(2024, 1, 15, 10, 30);

    @BeforeEach
    void setUp() {
        sampleLog = createTestAuditLog();
    }

    private AuditLog createTestAuditLog() {

        AuditLog log = new AuditLog();

        log.setActorUserId(5L);
        log.setAction("UPDATE");
        log.setEntityType("SERVICE_HISTORY");
        log.setEntityId(100L);
        log.setOldValue("odometer=50000, summary=Old");
        log.setNewValue("odometer=55000, summary=New");
        log.setSummary("Service history updated");
        log.setIpAddress("192.168.1.1");
        log.setTimestamp(TIMESTAMP);

        setId(log, 1L);

        return log;
    }

    private void setId(AuditLog log, Long id) {

        try {

            java.lang.reflect.Field field =
                    AuditLog.class.getDeclaredField("id");

            field.setAccessible(true);
            field.set(log, id);

        } catch (ReflectiveOperationException exception) {

            throw new IllegalStateException(
                    "Unable to initialize audit log ID",
                    exception
            );
        }
    }

    private void mockSave() {

        when(auditLogRepository.save(any(AuditLog.class)))
                .thenAnswer(invocation -> {

                    AuditLog log = invocation.getArgument(0);

                    setId(log, 1L);

                    return log;
                });
    }

    // =====================================================
    // AUDIT EVENT CREATION
    // =====================================================

    @Test
    void logEvent_withValidParams_createsAuditLog() {

        mockSave();

        AuditLog result = auditLogService.logEvent(
                5L,
                "UPDATE",
                "SERVICE_HISTORY",
                100L,
                "odometer=50000",
                "odometer=55000",
                "Service history updated",
                "192.168.1.1"
        );

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals(5L, result.getActorUserId());
        assertEquals("UPDATE", result.getAction());

        assertEquals(
                "SERVICE_HISTORY",
                result.getEntityType()
        );

        assertEquals(100L, result.getEntityId());
        assertEquals("odometer=50000", result.getOldValue());
        assertEquals("odometer=55000", result.getNewValue());
        assertEquals("Service history updated", result.getSummary());
        assertEquals("192.168.1.1", result.getIpAddress());
        assertNotNull(result.getTimestamp());

        verify(auditLogRepository).save(
                any(AuditLog.class)
        );
    }

    @Test
    void logEvent_acceptsPositiveSystemActorId() {

        mockSave();

        // Mock system actor ID for testing only.
        long systemActorId = 99L;

        AuditLog result = auditLogService.logEvent(
                systemActorId,
                "CREATE",
                "NOTIFICATION",
                10L,
                null,
                "status=PENDING",
                "Notification created automatically",
                null
        );

        assertEquals(
                systemActorId,
                result.getActorUserId()
        );

        assertEquals("CREATE", result.getAction());
        assertEquals("NOTIFICATION", result.getEntityType());
        assertNull(result.getOldValue());
        assertNull(result.getIpAddress());

        verify(auditLogRepository).save(
                any(AuditLog.class)
        );
    }

    // =====================================================
    // ACTOR ID VALIDATION
    // =====================================================

    @Test
    void logEvent_rejectsNullActorId() {

        assertInvalidEvent(
                null, "UPDATE", "ENTITY", 1L,
                "summary", null,
                "Actor user ID must be positive"
        );
    }

    @Test
    void logEvent_rejectsZeroActorId() {

        assertInvalidEvent(
                0L, "UPDATE", "ENTITY", 1L,
                "summary", null,
                "Actor user ID must be positive"
        );
    }

    @Test
    void logEvent_rejectsNegativeActorId() {

        assertInvalidEvent(
                -1L, "UPDATE", "ENTITY", 1L,
                "summary", null,
                "Actor user ID must be positive"
        );
    }

    // =====================================================
    // ENTITY ID VALIDATION
    // =====================================================

    @Test
    void logEvent_rejectsNullEntityId() {

        assertInvalidEvent(
                1L, "UPDATE", "ENTITY", null,
                "summary", null,
                "Entity ID must be positive"
        );
    }

    @Test
    void logEvent_rejectsZeroEntityId() {

        assertInvalidEvent(
                1L, "UPDATE", "ENTITY", 0L,
                "summary", null,
                "Entity ID must be positive"
        );
    }

    @Test
    void logEvent_rejectsNegativeEntityId() {

        assertInvalidEvent(
                1L, "UPDATE", "ENTITY", -1L,
                "summary", null,
                "Entity ID must be positive"
        );
    }

    // =====================================================
    // ACTION VALIDATION AND NORMALIZATION
    // =====================================================

    @Test
    void logEvent_rejectsNullAction() {

        assertInvalidEvent(
                1L, null, "ENTITY", 1L,
                "summary", null,
                "Action is required"
        );
    }

    @Test
    void logEvent_rejectsBlankAction() {

        assertInvalidEvent(
                1L, "   ", "ENTITY", 1L,
                "summary", null,
                "Action is required"
        );
    }

    @Test
    void logEvent_rejectsActionOver80Characters() {

        assertInvalidEvent(
                1L, "A".repeat(81), "ENTITY", 1L,
                "summary", null,
                "Action cannot exceed 80 characters"
        );
    }

    @Test
    void logEvent_acceptsActionOfExactly80Characters() {

        mockSave();

        String action = "A".repeat(80);

        AuditLog result = auditLogService.logEvent(
                1L, action, "ENTITY", 1L,
                null, null, "summary", null
        );

        assertEquals(action, result.getAction());
    }

    @Test
    void logEvent_normalizesActionToUpperCase() {

        mockSave();

        AuditLog result = auditLogService.logEvent(
                1L, "update", "ENTITY", 1L,
                null, null, "summary", null
        );

        assertEquals("UPDATE", result.getAction());
    }

    @Test
    void logEvent_trimsActionWhitespace() {

        mockSave();

        AuditLog result = auditLogService.logEvent(
                1L, "  create  ", "ENTITY", 1L,
                null, null, "summary", null
        );

        assertEquals("CREATE", result.getAction());
    }

    @Test
    void logEvent_rejectsActionExpandedBeyondMaxLength() {

        // Uppercase conversion expands ß into SS.
        String action = "\u00DF".repeat(41);

        assertInvalidEvent(
                1L, action, "ENTITY", 1L,
                "summary", null,
                "Action cannot exceed 80 characters"
        );
    }

    // =====================================================
    // ENTITY TYPE VALIDATION
    // =====================================================

    @Test
    void logEvent_rejectsNullEntityType() {

        assertInvalidEvent(
                1L, "UPDATE", null, 1L,
                "summary", null,
                "Entity type is required"
        );
    }

    @Test
    void logEvent_rejectsBlankEntityType() {

        assertInvalidEvent(
                1L, "UPDATE", "   ", 1L,
                "summary", null,
                "Entity type is required"
        );
    }

    @Test
    void logEvent_rejectsEntityTypeOver80Characters() {

        assertInvalidEvent(
                1L, "UPDATE", "A".repeat(81), 1L,
                "summary", null,
                "Entity type cannot exceed 80 characters"
        );
    }

    @Test
    void logEvent_trimsEntityTypeWhitespace() {

        mockSave();

        AuditLog result = auditLogService.logEvent(
                1L,
                "UPDATE",
                "  SERVICE_HISTORY  ",
                1L,
                null,
                null,
                "summary",
                null
        );

        assertEquals(
                "SERVICE_HISTORY",
                result.getEntityType()
        );
    }

    // =====================================================
    // SUMMARY VALIDATION
    // =====================================================

    @Test
    void logEvent_rejectsNullSummary() {

        assertInvalidEvent(
                1L, "UPDATE", "ENTITY", 1L,
                null, null,
                "Summary is required"
        );
    }

    @Test
    void logEvent_rejectsBlankSummary() {

        assertInvalidEvent(
                1L, "UPDATE", "ENTITY", 1L,
                "   ", null,
                "Summary is required"
        );
    }

    @Test
    void logEvent_trimsSummaryWhitespace() {

        mockSave();

        AuditLog result = auditLogService.logEvent(
                1L, "UPDATE", "ENTITY", 1L,
                null, null, "  Updated successfully  ", null
        );

        assertEquals(
                "Updated successfully",
                result.getSummary()
        );
    }

    // =====================================================
    // IP ADDRESS VALIDATION
    // =====================================================

    @Test
    void logEvent_rejectsIpAddressOver50Characters() {

        assertInvalidEvent(
                1L, "UPDATE", "ENTITY", 1L,
                "summary", "1".repeat(51),
                "IP address cannot exceed 50 characters"
        );
    }

    @Test
    void logEvent_acceptsNullIpAddress() {

        mockSave();

        AuditLog result = auditLogService.logEvent(
                1L, "UPDATE", "ENTITY", 1L,
                null, null, "summary", null
        );

        assertNull(result.getIpAddress());
    }

    @Test
    void logEvent_convertsBlankIpAddressToNull() {

        mockSave();

        AuditLog result = auditLogService.logEvent(
                1L, "UPDATE", "ENTITY", 1L,
                null, null, "summary", "   "
        );

        assertNull(result.getIpAddress());
    }

    @Test
    void logEvent_trimsIpAddressWhitespace() {

        mockSave();

        AuditLog result = auditLogService.logEvent(
                1L, "UPDATE", "ENTITY", 1L,
                null, null, "summary", "  192.168.1.1  "
        );

        assertEquals(
                "192.168.1.1",
                result.getIpAddress()
        );
    }

    // =====================================================
    // TIMESTAMP AND OPTIONAL VALUES
    // =====================================================

    @Test
    void logEvent_setsTimestampAutomatically() {

        mockSave();

        LocalDateTime before = LocalDateTime.now();

        AuditLog result = auditLogService.logEvent(
                1L, "UPDATE", "ENTITY", 1L,
                null, null, "summary", null
        );

        LocalDateTime after = LocalDateTime.now();

        assertNotNull(result.getTimestamp());

        assertFalse(
                result.getTimestamp().isBefore(before)
        );

        assertFalse(
                result.getTimestamp().isAfter(after)
        );
    }

    @Test
    void logEvent_acceptsNullOldAndNewValues() {

        mockSave();

        AuditLog result = auditLogService.logEvent(
                1L, "CREATE", "ENTITY", 1L,
                null, null, "Created successfully", null
        );

        assertNull(result.getOldValue());
        assertNull(result.getNewValue());
    }

    @Test
    void logEvent_propagatesRepositoryFailure() {

        when(auditLogRepository.save(any(AuditLog.class)))
                .thenThrow(
                        new IllegalStateException(
                                "Audit persistence failed"
                        )
                );

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> auditLogService.logEvent(
                        1L, "CREATE", "ENTITY", 1L,
                        null, null, "summary", null
                )
        );

        assertEquals(
                "Audit persistence failed",
                exception.getMessage()
        );
    }

    // =====================================================
    // GET ALL AUDIT LOGS
    // =====================================================

    @Test
    void getAllAuditLogs_returnsMappedPage() {

        when(auditLogRepository.findAll(any(Pageable.class)))
                .thenReturn(
                        new PageImpl<>(List.of(sampleLog))
                );

        Page<AuditLogResponse> result =
                auditLogService.getAllAuditLogs(0, 10);

        assertNotNull(result);
        assertEquals(1L, result.getTotalElements());
        assertEquals(1L, result.getContent().getFirst().getId());
        assertEquals(5L, result.getContent().getFirst().getActorUserId());
    }

    @Test
    void getAllAuditLogs_returnsEmptyPage() {

        when(auditLogRepository.findAll(any(Pageable.class)))
                .thenReturn(Page.empty());

        Page<AuditLogResponse> result =
                auditLogService.getAllAuditLogs(0, 10);

        assertTrue(result.isEmpty());
    }

    @Test
    void getAllAuditLogs_usesStableDescendingSorting() {

        when(auditLogRepository.findAll(any(Pageable.class)))
                .thenReturn(Page.empty());

        auditLogService.getAllAuditLogs(2, 25);

        ArgumentCaptor<Pageable> captor =
                ArgumentCaptor.forClass(Pageable.class);

        verify(auditLogRepository).findAll(
                captor.capture()
        );

        Pageable pageable = captor.getValue();

        assertEquals(2, pageable.getPageNumber());
        assertEquals(25, pageable.getPageSize());

        assertEquals(
                Sort.by(
                        Sort.Direction.DESC,
                        "timestamp",
                        "id"
                ),
                pageable.getSort()
        );
    }

    @Test
    void getAllAuditLogs_rejectsNegativePage() {

        assertBadRequest(
                () -> auditLogService.getAllAuditLogs(-1, 10)
        );
    }

    @Test
    void getAllAuditLogs_rejectsZeroSize() {

        assertBadRequest(
                () -> auditLogService.getAllAuditLogs(0, 0)
        );
    }

    @Test
    void getAllAuditLogs_rejectsNegativeSize() {

        assertBadRequest(
                () -> auditLogService.getAllAuditLogs(0, -1)
        );
    }

    @Test
    void getAllAuditLogs_rejectsSizeOver100() {

        assertBadRequest(
                () -> auditLogService.getAllAuditLogs(0, 101)
        );
    }

    @Test
    void getAllAuditLogs_acceptsMaximumPageSize() {

        when(auditLogRepository.findAll(any(Pageable.class)))
                .thenReturn(Page.empty());

        auditLogService.getAllAuditLogs(0, 100);

        verify(auditLogRepository).findAll(
                PageRequest.of(
                        0,
                        100,
                        Sort.by(
                                Sort.Direction.DESC,
                                "timestamp",
                                "id"
                        )
                )
        );
    }

    // =====================================================
    // GET AUDIT LOG BY ID
    // =====================================================

    @Test
    void getAuditLogById_returnsExistingLog() {

        when(auditLogRepository.findById(1L))
                .thenReturn(Optional.of(sampleLog));

        AuditLogResponse result =
                auditLogService.getAuditLogById(1L);

        assertEquals(1L, result.getId());
        assertEquals(5L, result.getActorUserId());
        assertEquals("UPDATE", result.getAction());
    }

    @Test
    void getAuditLogById_rejectsMissingLog() {

        when(auditLogRepository.findById(999L))
                .thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> auditLogService.getAuditLogById(999L)
                );

        assertEquals(
                HttpStatus.NOT_FOUND,
                exception.getStatusCode()
        );

        assertTrue(
                exception.getReason().contains("not found")
        );
    }

    @Test
    void getAuditLogById_rejectsNullId() {

        assertBadRequest(
                () -> auditLogService.getAuditLogById(null)
        );
    }

    @Test
    void getAuditLogById_rejectsZeroId() {

        assertBadRequest(
                () -> auditLogService.getAuditLogById(0L)
        );
    }

    @Test
    void getAuditLogById_rejectsNegativeId() {

        assertBadRequest(
                () -> auditLogService.getAuditLogById(-1L)
        );
    }

    // =====================================================
    // ENTITY FILTER
    // =====================================================

    @Test
    void getAuditLogsByEntity_returnsMatchingLogs() {

        when(auditLogRepository
                .findByEntityTypeAndEntityIdOrderByTimestampDesc(
                        "SERVICE_HISTORY",
                        100L
                ))
                .thenReturn(List.of(sampleLog));

        List<AuditLogResponse> result =
                auditLogService.getAuditLogsByEntity(
                        "SERVICE_HISTORY",
                        100L
                );

        assertEquals(1, result.size());

        assertEquals(
                "SERVICE_HISTORY",
                result.getFirst().getEntityType()
        );

        assertEquals(
                100L,
                result.getFirst().getEntityId()
        );
    }

    @Test
    void getAuditLogsByEntity_trimsEntityType() {

        when(auditLogRepository
                .findByEntityTypeAndEntityIdOrderByTimestampDesc(
                        "SERVICE_HISTORY",
                        100L
                ))
                .thenReturn(List.of(sampleLog));

        auditLogService.getAuditLogsByEntity(
                "  SERVICE_HISTORY  ",
                100L
        );

        verify(auditLogRepository)
                .findByEntityTypeAndEntityIdOrderByTimestampDesc(
                        "SERVICE_HISTORY",
                        100L
                );
    }

    @Test
    void getAuditLogsByEntity_rejectsNullType() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByEntity(
                        null, 100L
                )
        );
    }

    @Test
    void getAuditLogsByEntity_rejectsBlankType() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByEntity(
                        "   ", 100L
                )
        );
    }

    @Test
    void getAuditLogsByEntity_rejectsInvalidId() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByEntity(
                        "SERVICE_HISTORY", -1L
                )
        );
    }

    @Test
    void getAuditLogsByEntity_rejectsLongEntityType() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByEntity(
                        "A".repeat(81), 100L
                )
        );
    }

    // =====================================================
    // ACTOR FILTER
    // =====================================================

    @Test
    void getAuditLogsByActor_returnsMatchingLogs() {

        when(auditLogRepository
                .findByActorUserIdOrderByTimestampDesc(5L))
                .thenReturn(List.of(sampleLog));

        List<AuditLogResponse> result =
                auditLogService.getAuditLogsByActor(5L);

        assertEquals(1, result.size());

        assertEquals(
                5L,
                result.getFirst().getActorUserId()
        );
    }

    @Test
    void getAuditLogsByActor_returnsEmptyList() {

        when(auditLogRepository
                .findByActorUserIdOrderByTimestampDesc(99L))
                .thenReturn(List.of());

        assertTrue(
                auditLogService.getAuditLogsByActor(99L)
                        .isEmpty()
        );
    }

    @Test
    void getAuditLogsByActor_rejectsInvalidActorId() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByActor(0L)
        );
    }

    // =====================================================
    // ACTION FILTER
    // =====================================================

    @Test
    void getAuditLogsByAction_returnsMatchingLogs() {

        when(auditLogRepository
                .findByActionOrderByTimestampDesc("UPDATE"))
                .thenReturn(List.of(sampleLog));

        List<AuditLogResponse> result =
                auditLogService.getAuditLogsByAction("UPDATE");

        assertEquals(1, result.size());
        assertEquals("UPDATE", result.getFirst().getAction());
    }

    @Test
    void getAuditLogsByAction_normalizesAction() {

        when(auditLogRepository
                .findByActionOrderByTimestampDesc("UPDATE"))
                .thenReturn(List.of(sampleLog));

        auditLogService.getAuditLogsByAction("  update  ");

        verify(auditLogRepository)
                .findByActionOrderByTimestampDesc("UPDATE");
    }

    @Test
    void getAuditLogsByAction_rejectsNullAction() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByAction(null)
        );
    }

    @Test
    void getAuditLogsByAction_rejectsBlankAction() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByAction("   ")
        );
    }

    @Test
    void getAuditLogsByAction_rejectsLongAction() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByAction(
                        "A".repeat(81)
                )
        );
    }

    // =====================================================
    // DATE RANGE FILTER
    // =====================================================

    @Test
    void getAuditLogsByDateRange_returnsMatchingLogs() {

        when(auditLogRepository
                .findByTimestampBetweenOrderByTimestampDesc(
                        START, END
                ))
                .thenReturn(List.of(sampleLog));

        List<AuditLogResponse> result =
                auditLogService.getAuditLogsByDateRange(
                        START, END
                );

        assertEquals(1, result.size());

        assertEquals(
                TIMESTAMP,
                result.getFirst().getTimestamp()
        );
    }

    @Test
    void getAuditLogsByDateRange_rejectsNullStart() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByDateRange(
                        null, END
                )
        );
    }

    @Test
    void getAuditLogsByDateRange_rejectsNullEnd() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByDateRange(
                        START, null
                )
        );
    }

    @Test
    void getAuditLogsByDateRange_rejectsReversedDates() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByDateRange(
                        END, START
                )
        );
    }

    @Test
    void getAuditLogsByDateRange_acceptsEqualBoundaries() {

        when(auditLogRepository
                .findByTimestampBetweenOrderByTimestampDesc(
                        TIMESTAMP, TIMESTAMP
                ))
                .thenReturn(List.of(sampleLog));

        List<AuditLogResponse> result =
                auditLogService.getAuditLogsByDateRange(
                        TIMESTAMP, TIMESTAMP
                );

        assertEquals(1, result.size());
    }

    // =====================================================
    // F4 - PAGINATED ENTITY FILTER
    // =====================================================

    @Test
    void getAuditLogsByEntity_paginated_returnsPage() {

        Pageable pageable = expectedPageable(0, 10);

        when(auditLogRepository
                .findByEntityTypeAndEntityIdOrderByTimestampDescIdDesc(
                        "SERVICE_HISTORY",
                        100L,
                        pageable
                ))
                .thenReturn(
                        new PageImpl<>(List.of(sampleLog))
                );

        Page<AuditLogResponse> result =
                auditLogService.getAuditLogsByEntity(
                        "SERVICE_HISTORY",
                        100L,
                        0,
                        10
                );

        assertEquals(1L, result.getTotalElements());

        verify(auditLogRepository)
                .findByEntityTypeAndEntityIdOrderByTimestampDescIdDesc(
                        "SERVICE_HISTORY",
                        100L,
                        pageable
                );
    }

    @Test
    void getAuditLogsByEntity_paginated_rejectsInvalidPage() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByEntity(
                        "SERVICE_HISTORY",
                        100L,
                        -1,
                        10
                )
        );
    }

    // =====================================================
    // F4 - PAGINATED ACTOR FILTER
    // =====================================================

    @Test
    void getAuditLogsByActor_paginated_returnsPage() {

        Pageable pageable = expectedPageable(0, 20);

        when(auditLogRepository
                .findByActorUserIdOrderByTimestampDescIdDesc(
                        5L, pageable
                ))
                .thenReturn(
                        new PageImpl<>(List.of(sampleLog))
                );

        Page<AuditLogResponse> result =
                auditLogService.getAuditLogsByActor(
                        5L, 0, 20
                );

        assertEquals(1L, result.getTotalElements());

        assertEquals(
                5L,
                result.getContent().getFirst().getActorUserId()
        );

        verify(auditLogRepository)
                .findByActorUserIdOrderByTimestampDescIdDesc(
                        5L, pageable
                );
    }

    @Test
    void getAuditLogsByActor_paginated_rejectsInvalidActor() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByActor(
                        0L, 0, 10
                )
        );
    }

    // =====================================================
    // F4 - PAGINATED ACTION FILTER
    // =====================================================

    @Test
    void getAuditLogsByAction_paginated_returnsPage() {

        Pageable pageable = expectedPageable(0, 10);

        when(auditLogRepository
                .findByActionOrderByTimestampDescIdDesc(
                        "UPDATE", pageable
                ))
                .thenReturn(
                        new PageImpl<>(List.of(sampleLog))
                );

        Page<AuditLogResponse> result =
                auditLogService.getAuditLogsByAction(
                        "  update  ", 0, 10
                );

        assertEquals(1L, result.getTotalElements());

        verify(auditLogRepository)
                .findByActionOrderByTimestampDescIdDesc(
                        "UPDATE", pageable
                );
    }

    @Test
    void getAuditLogsByAction_paginated_rejectsInvalidSize() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByAction(
                        "UPDATE", 0, 101
                )
        );
    }

    // =====================================================
    // F4 - PAGINATED DATE RANGE FILTER
    // =====================================================

    @Test
    void getAuditLogsByDateRange_paginated_returnsPage() {

        Pageable pageable = expectedPageable(0, 25);

        when(auditLogRepository
                .findByTimestampBetweenOrderByTimestampDescIdDesc(
                        START, END, pageable
                ))
                .thenReturn(
                        new PageImpl<>(List.of(sampleLog))
                );

        Page<AuditLogResponse> result =
                auditLogService.getAuditLogsByDateRange(
                        START, END, 0, 25
                );

        assertEquals(1L, result.getTotalElements());

        verify(auditLogRepository)
                .findByTimestampBetweenOrderByTimestampDescIdDesc(
                        START, END, pageable
                );
    }

    @Test
    void getAuditLogsByDateRange_paginated_rejectsInvalidRange() {

        assertBadRequest(
                () -> auditLogService.getAuditLogsByDateRange(
                        END, START, 0, 10
                )
        );
    }

    // =====================================================
    // LATEST 100 AUDIT LOGS
    // =====================================================

    @Test
    void getLatestAuditLogs_returnsMappedLogs() {

        when(auditLogRepository
                .findTop100ByOrderByTimestampDescIdDesc())
                .thenReturn(List.of(sampleLog));

        List<AuditLogResponse> result =
                auditLogService.getLatestAuditLogs();

        assertEquals(1, result.size());
        assertEquals(1L, result.getFirst().getId());

        verify(auditLogRepository)
                .findTop100ByOrderByTimestampDescIdDesc();
    }

    @Test
    void getLatestAuditLogs_returnsEmptyList() {

        when(auditLogRepository
                .findTop100ByOrderByTimestampDescIdDesc())
                .thenReturn(List.of());

        assertTrue(
                auditLogService.getLatestAuditLogs()
                        .isEmpty()
        );
    }

    // =====================================================
    // ENTITY TO RESPONSE MAPPING
    // =====================================================

    @Test
    void mapToResponse_mapsAllFields() {

        AuditLogResponse response =
                auditLogService.mapToResponse(sampleLog);

        assertEquals(1L, response.getId());
        assertEquals(5L, response.getActorUserId());
        assertEquals("UPDATE", response.getAction());

        assertEquals(
                "SERVICE_HISTORY",
                response.getEntityType()
        );

        assertEquals(100L, response.getEntityId());

        assertEquals(
                "odometer=50000, summary=Old",
                response.getOldValue()
        );

        assertEquals(
                "odometer=55000, summary=New",
                response.getNewValue()
        );

        assertEquals(
                "Service history updated",
                response.getSummary()
        );

        assertEquals(TIMESTAMP, response.getTimestamp());

        assertEquals(
                "192.168.1.1",
                response.getIpAddress()
        );
    }

    @Test
    void mapToResponse_preservesNullOptionalValues() {

        sampleLog.setOldValue(null);
        sampleLog.setNewValue(null);
        sampleLog.setIpAddress(null);

        AuditLogResponse response =
                auditLogService.mapToResponse(sampleLog);

        assertNull(response.getOldValue());
        assertNull(response.getNewValue());
        assertNull(response.getIpAddress());
    }

    // =====================================================
    // SHARED TEST HELPERS
    // =====================================================

    private Pageable expectedPageable(int page, int size) {

        return PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Direction.DESC,
                        "timestamp",
                        "id"
                )
        );
    }

    private void assertInvalidEvent(
            Long actorId,
            String action,
            String entityType,
            Long entityId,
            String summary,
            String ipAddress,
            String expectedMessage) {

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> auditLogService.logEvent(
                                actorId,
                                action,
                                entityType,
                                entityId,
                                "old",
                                "new",
                                summary,
                                ipAddress
                        )
                );

        assertEquals(
                expectedMessage,
                exception.getMessage()
        );

        verifyNoInteractions(auditLogRepository);
    }

    private void assertBadRequest(
            org.junit.jupiter.api.function.Executable executable) {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        executable
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(auditLogRepository);
    }
}
