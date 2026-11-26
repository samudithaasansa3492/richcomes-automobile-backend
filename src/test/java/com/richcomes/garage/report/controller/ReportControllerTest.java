package com.richcomes.garage.report.controller;

import com.richcomes.garage.report.dto.*;
import com.richcomes.garage.report.enums.ReportPeriod;
import com.richcomes.garage.report.enums.ReportType;
import com.richcomes.garage.report.service.ReportService;
import com.richcomes.garage.report.service.ReportPdfService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReportControllerTest {

    @Mock
    private ReportService reportService;

    @Mock
    private ReportPdfService reportPdfService;

    private ReportController controller;

    private static final ReportPeriod PERIOD =
            ReportPeriod.MONTHLY;

    private static final LocalDate REFERENCE_DATE =
            LocalDate.of(2026, 11, 15);

    @BeforeEach
    void setUp() {

        controller = new ReportController(
                reportService,
                reportPdfService
        );
    }

    @Test
    void getDashboardReport_returnsOk() {

        DashboardReportResponse expected =
                new DashboardReportResponse();

        when(reportService.getDashboardReport(
                PERIOD, REFERENCE_DATE, null, null
        )).thenReturn(expected);

        ResponseEntity<DashboardReportResponse> result =
                controller.getDashboardReport(
                        PERIOD, REFERENCE_DATE, null, null
                );

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertSame(expected, result.getBody());
    }

    @Test
    void getOperationalReport_returnsOk() {

        OperationalReportResponse expected =
                new OperationalReportResponse();

        when(reportService.getOperationalReport(
                PERIOD, REFERENCE_DATE, null, null
        )).thenReturn(expected);

        var result = controller.getOperationalReport(
                PERIOD, REFERENCE_DATE, null, null
        );

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertSame(expected, result.getBody());
    }

    @Test
    void getStockReport_returnsOk() {

        StockReportResponse expected =
                new StockReportResponse();

        when(reportService.getStockReport(
                PERIOD, REFERENCE_DATE, null, null
        )).thenReturn(expected);

        var result = controller.getStockReport(
                PERIOD, REFERENCE_DATE, null, null
        );

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertSame(expected, result.getBody());
    }

    @Test
    void getFinancialReport_returnsOk() {

        FinancialReportResponse expected =
                new FinancialReportResponse();

        when(reportService.getFinancialReport(
                PERIOD, REFERENCE_DATE, null, null
        )).thenReturn(expected);

        var result = controller.getFinancialReport(
                PERIOD, REFERENCE_DATE, null, null
        );

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertSame(expected, result.getBody());
    }

    @Test
    void getPerformanceReport_passesFilters() {

        PerformanceReportResponse expected =
                new PerformanceReportResponse();

        when(reportService.getPerformanceReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null,
                10L,
                20L
        )).thenReturn(expected);

        var result = controller.getPerformanceReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null,
                10L,
                20L
        );

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertSame(expected, result.getBody());

        verify(reportService).getPerformanceReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null,
                10L,
                20L
        );
    }

    @Test
    void getComprehensiveReport_returnsOk() {

        ComprehensiveReportResponse expected =
                new ComprehensiveReportResponse();

        when(reportService.getComprehensiveReport(
                PERIOD, REFERENCE_DATE, null, null
        )).thenReturn(expected);

        var result = controller.getComprehensiveReport(
                PERIOD, REFERENCE_DATE, null, null
        );

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertSame(expected, result.getBody());
    }

    @Test
    void getPerformanceReport_rejectsZeroTechnicianId() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> controller.getPerformanceReport(
                                PERIOD,
                                REFERENCE_DATE,
                                null,
                                null,
                                0L,
                                null
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(reportService);
    }

    @Test
    void getPerformanceReport_rejectsNegativeActorId() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> controller.getPerformanceReport(
                                PERIOD,
                                REFERENCE_DATE,
                                null,
                                null,
                                null,
                                -1L
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(reportService);
    }

    @Test
    void exportFinancialPdf_returnsPdfHeaders() {

        byte[] expected =
                "%PDF-test".getBytes(StandardCharsets.US_ASCII);

        when(reportPdfService.exportPdf(
                ReportType.FINANCIAL,
                PERIOD,
                REFERENCE_DATE,
                null,
                null,
                null,
                null
        )).thenReturn(expected);

        ResponseEntity<byte[]> result =
                controller.exportFinancialPdf(
                        PERIOD,
                        REFERENCE_DATE,
                        null,
                        null
                );

        assertEquals(HttpStatus.OK, result.getStatusCode());

        assertEquals(
                MediaType.APPLICATION_PDF,
                result.getHeaders().getContentType()
        );

        assertEquals(
                expected.length,
                result.getHeaders().getContentLength()
        );

        assertEquals(
                "richcomes-financial-monthly-report.pdf",
                result.getHeaders()
                        .getContentDisposition()
                        .getFilename()
        );

        assertArrayEquals(expected, result.getBody());
    }

    @Test
    void exportPerformancePdf_rejectsInvalidActorId() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> controller.exportPerformancePdf(
                                PERIOD,
                                REFERENCE_DATE,
                                null,
                                null,
                                null,
                                -10L
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );

        verifyNoInteractions(reportPdfService);
    }
}
