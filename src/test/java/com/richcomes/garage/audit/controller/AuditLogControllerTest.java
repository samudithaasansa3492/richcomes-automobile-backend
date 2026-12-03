package com.richcomes.garage.audit.controller;

import com.richcomes.garage.audit.dto.AuditLogResponse;
import com.richcomes.garage.audit.service.AuditLogService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AuditLogControllerTest {

    @Mock
    private AuditLogService auditLogService;

    private MockMvc mockMvc;

    private AuditLogResponse sampleLog;

    private static final String BASE_URL =
            "/api/v1/audit-logs";

    private static final LocalDateTime START =
            LocalDateTime.of(2026, 11, 1, 0, 0);

    private static final LocalDateTime END =
            LocalDateTime.of(2026, 11, 30, 23, 59);

    @BeforeEach
    void setUp() {

        AuditLogController controller =
                new AuditLogController(auditLogService);

        mockMvc = MockMvcBuilders
                .standaloneSetup(controller)
                .build();

        sampleLog = createSampleLog();
    }

    // =====================================================
    // TEST DATA
    // =====================================================

    private AuditLogResponse createSampleLog() {

        AuditLogResponse response =
                new AuditLogResponse();

        response.setId(1L);
        response.setActorUserId(5L);
        response.setAction("UPDATE");
        response.setEntityType("SERVICE_HISTORY");
        response.setEntityId(100L);

        response.setOldValue("odometer=50000");
        response.setNewValue("odometer=55000");

        response.setSummary(
                "Service history updated"
        );

        response.setTimestamp(
                LocalDateTime.of(
                        2026, 11, 15, 10, 30
                )
        );

        response.setIpAddress("192.168.1.1");

        return response;
    }

    // =====================================================
    // GET ALL AUDIT LOGS
    // =====================================================

    @Test
    void getAllAuditLogs_returnsOk() throws Exception {

        Page<AuditLogResponse> page =
                new PageImpl<>(List.of(sampleLog), PageRequest.of(0, 10), 1);

        when(auditLogService.getAllAuditLogs(0, 10))
                .thenReturn(page);

        mockMvc.perform(
                        get(BASE_URL)
                                .param("page", "0")
                                .param("size", "10")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1))
                .andExpect(jsonPath("$.content[0].actorUserId").value(5))
                .andExpect(jsonPath("$.content[0].action").value("UPDATE"))
                .andExpect(jsonPath("$.totalElements").value(1));

        verify(auditLogService)
                .getAllAuditLogs(0, 10);
    }

    @Test
    void getAllAuditLogs_usesDefaultPagination()
            throws Exception {

        when(auditLogService.getAllAuditLogs(0, 10))
                .thenReturn(Page.empty(PageRequest.of(0, 10)));

        mockMvc.perform(get(BASE_URL))
                .andExpect(status().isOk());

        verify(auditLogService)
                .getAllAuditLogs(0, 10);
    }

    @Test
    void getAllAuditLogs_returnsEmptyPage()
            throws Exception {

        when(auditLogService.getAllAuditLogs(0, 10))
                .thenReturn(Page.empty(PageRequest.of(0, 10)));

        mockMvc.perform(
                        get(BASE_URL)
                                .param("page", "0")
                                .param("size", "10")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void getAllAuditLogs_rejectsNegativePage()
            throws Exception {

        mockMvc.perform(
                        get(BASE_URL)
                                .param("page", "-1")
                                .param("size", "10")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void getAllAuditLogs_rejectsZeroSize()
            throws Exception {

        mockMvc.perform(
                        get(BASE_URL)
                                .param("page", "0")
                                .param("size", "0")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void getAllAuditLogs_rejectsSizeOver100()
            throws Exception {

        mockMvc.perform(
                        get(BASE_URL)
                                .param("page", "0")
                                .param("size", "101")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void getAllAuditLogs_acceptsMaximumPageSize()
            throws Exception {

        when(auditLogService.getAllAuditLogs(0, 100))
                .thenReturn(Page.empty(PageRequest.of(0, 100)));

        mockMvc.perform(
                        get(BASE_URL)
                                .param("page", "0")
                                .param("size", "100")
                )
                .andExpect(status().isOk());

        verify(auditLogService)
                .getAllAuditLogs(0, 100);
    }

    // =====================================================
    // GET AUDIT LOG BY ID
    // =====================================================

    @Test
    void getAuditLogById_returnsExistingLog()
            throws Exception {

        when(auditLogService.getAuditLogById(1L))
                .thenReturn(sampleLog);

        mockMvc.perform(get(BASE_URL + "/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.actorUserId").value(5))
                .andExpect(jsonPath("$.entityType")
                        .value("SERVICE_HISTORY"))
                .andExpect(jsonPath("$.entityId").value(100))
                .andExpect(jsonPath("$.action").value("UPDATE"));

        verify(auditLogService)
                .getAuditLogById(1L);
    }

    @Test
    void getAuditLogById_returns404WhenMissing()
            throws Exception {

        when(auditLogService.getAuditLogById(999L))
                .thenThrow(
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Audit log not found"
                        )
                );

        mockMvc.perform(get(BASE_URL + "/999"))
                .andExpect(status().isNotFound());

        verify(auditLogService)
                .getAuditLogById(999L);
    }

    @Test
    void getAuditLogById_rejectsZeroId()
            throws Exception {

        mockMvc.perform(get(BASE_URL + "/0"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void getAuditLogById_rejectsNegativeId()
            throws Exception {

        mockMvc.perform(get(BASE_URL + "/-1"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void getAuditLogById_rejectsNonNumericId()
            throws Exception {

        mockMvc.perform(get(BASE_URL + "/abc"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    // =====================================================
    // GET AUDIT LOGS BY ENTITY
    // =====================================================

    @Test
    void getAuditLogsByEntity_returnsMatchingLogs()
            throws Exception {

        when(auditLogService.getAuditLogsByEntity(
                "SERVICE_HISTORY", 100L
        )).thenReturn(List.of(sampleLog));

        mockMvc.perform(
                        get(BASE_URL
                                + "/entity/SERVICE_HISTORY/100")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].entityType")
                        .value("SERVICE_HISTORY"))
                .andExpect(jsonPath("$[0].entityId")
                        .value(100));

        verify(auditLogService)
                .getAuditLogsByEntity(
                        "SERVICE_HISTORY", 100L
                );
    }

    @Test
    void getAuditLogsByEntity_returnsEmptyList()
            throws Exception {

        when(auditLogService.getAuditLogsByEntity(
                "SERVICE_HISTORY", 999L
        )).thenReturn(List.of());

        mockMvc.perform(
                        get(BASE_URL
                                + "/entity/SERVICE_HISTORY/999")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void getAuditLogsByEntity_rejectsInvalidEntityId()
            throws Exception {

        mockMvc.perform(
                        get(BASE_URL
                                + "/entity/SERVICE_HISTORY/0")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    // =====================================================
    // GET AUDIT LOGS BY ACTOR
    // =====================================================

    @Test
    void getAuditLogsByActor_returnsMatchingLogs()
            throws Exception {

        when(auditLogService.getAuditLogsByActor(5L))
                .thenReturn(List.of(sampleLog));

        mockMvc.perform(get(BASE_URL + "/actor/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].actorUserId")
                        .value(5));

        verify(auditLogService)
                .getAuditLogsByActor(5L);
    }

    @Test
    void getAuditLogsByActor_returnsEmptyList()
            throws Exception {

        when(auditLogService.getAuditLogsByActor(999L))
                .thenReturn(List.of());

        mockMvc.perform(get(BASE_URL + "/actor/999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void getAuditLogsByActor_rejectsZeroActorId()
            throws Exception {

        mockMvc.perform(get(BASE_URL + "/actor/0"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void getAuditLogsByActor_rejectsNegativeActorId()
            throws Exception {

        mockMvc.perform(get(BASE_URL + "/actor/-1"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    // =====================================================
    // GET AUDIT LOGS BY ACTION
    // =====================================================

    @Test
    void getAuditLogsByAction_returnsMatchingLogs()
            throws Exception {

        when(auditLogService.getAuditLogsByAction(
                "UPDATE"
        )).thenReturn(List.of(sampleLog));

        mockMvc.perform(get(BASE_URL + "/action/UPDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action")
                        .value("UPDATE"));

        verify(auditLogService)
                .getAuditLogsByAction("UPDATE");
    }

    @Test
    void getAuditLogsByAction_returnsEmptyList()
            throws Exception {

        when(auditLogService.getAuditLogsByAction(
                "DELETE"
        )).thenReturn(List.of());

        mockMvc.perform(get(BASE_URL + "/action/DELETE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    // =====================================================
    // GET AUDIT LOGS BY DATE RANGE
    // =====================================================

    @Test
    void getAuditLogsByDateRange_returnsMatchingLogs()
            throws Exception {

        when(auditLogService.getAuditLogsByDateRange(
                START, END
        )).thenReturn(List.of(sampleLog));

        mockMvc.perform(
                        get(BASE_URL + "/date-range")
                                .param(
                                        "start",
                                        START.toString()
                                )
                                .param(
                                        "end",
                                        END.toString()
                                )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));

        verify(auditLogService)
                .getAuditLogsByDateRange(START, END);
    }

    @Test
    void getAuditLogsByDateRange_rejectsReversedDates()
            throws Exception {

        mockMvc.perform(
                        get(BASE_URL + "/date-range")
                                .param("start", END.toString())
                                .param("end", START.toString())
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void getAuditLogsByDateRange_rejectsMissingStart()
            throws Exception {

        mockMvc.perform(
                        get(BASE_URL + "/date-range")
                                .param("end", END.toString())
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void getAuditLogsByDateRange_rejectsMissingEnd()
            throws Exception {

        mockMvc.perform(
                        get(BASE_URL + "/date-range")
                                .param("start", START.toString())
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void getAuditLogsByDateRange_rejectsInvalidDateFormat()
            throws Exception {

        mockMvc.perform(
                        get(BASE_URL + "/date-range")
                                .param("start", "invalid-date")
                                .param("end", END.toString())
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(auditLogService);
    }

    // =====================================================
    // AUDIT LOGS - READ ONLY API
    // =====================================================

    @Test
    void createAuditLogEndpoint_isNotExposed()
            throws Exception {

        mockMvc.perform(
                        post(BASE_URL)
                                .contentType("application/json")
                                .content("""
                                        {
                                            "actorUserId": 5,
                                            "action": "CREATE",
                                            "entityType": "NOTIFICATION",
                                            "entityId": 10
                                        }
                                        """)
                )
                .andExpect(status().isMethodNotAllowed());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void updateAuditLogEndpoint_isNotExposed()
            throws Exception {

        mockMvc.perform(
                        put(BASE_URL + "/1")
                                .contentType("application/json")
                                .content("""
                                        {
                                            "action": "DELETE"
                                        }
                                        """)
                )
                .andExpect(status().isMethodNotAllowed());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void deleteAuditLogEndpoint_isNotExposed()
            throws Exception {

        mockMvc.perform(delete(BASE_URL + "/1"))
                .andExpect(status().isMethodNotAllowed());

        verifyNoInteractions(auditLogService);
    }
}
