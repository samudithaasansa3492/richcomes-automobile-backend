package com.richcomes.garage.report.service;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;

import com.richcomes.garage.report.dto.*;
import com.richcomes.garage.report.enums.ReportPeriod;
import com.richcomes.garage.report.enums.ReportType;
import com.richcomes.garage.report.service.impl.ReportPdfServiceImpl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReportPdfServiceImplTest {

    private static final UUID TECHNICIAN_ID =
            UUID.fromString("550e8400-e29b-41d4-a716-446655440000");


    @Mock
    private ReportService reportService;

    private ReportPdfServiceImpl pdfService;

    private static final ReportPeriod PERIOD =
            ReportPeriod.MONTHLY;

    private static final LocalDate REFERENCE_DATE =
            LocalDate.of(2026, 11, 15);

    private static final LocalDate START_DATE =
            LocalDate.of(2026, 11, 1);

    private static final LocalDate END_DATE =
            LocalDate.of(2026, 11, 30);

    @BeforeEach
    void setUp() {

        pdfService = new ReportPdfServiceImpl(
                reportService
        );
    }

    // =====================================================
    // OPERATIONAL PDF
    // =====================================================

    @Test
    void exportOperationalPdf_returnsValidPdf()
            throws Exception {

        OperationalReportResponse response =
                createOperationalResponse();

        when(reportService.getOperationalReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        )).thenReturn(response);

        byte[] result = export(ReportType.OPERATIONAL);

        assertValidPdf(result);

        assertTrue(
                extractText(result)
                        .contains("OPERATIONAL ANALYTICS REPORT")
        );

        verify(reportService).getOperationalReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        );
    }

    // =====================================================
    // STOCK PDF
    // =====================================================

    @Test
    void exportStockPdf_returnsValidPdf()
            throws Exception {

        StockReportResponse response =
                createStockResponse();

        when(reportService.getStockReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        )).thenReturn(response);

        byte[] result = export(ReportType.STOCK);

        assertValidPdf(result);

        assertTrue(
                extractText(result)
                        .contains("INVENTORY & STOCK ANALYTICS REPORT")
        );
    }

    // =====================================================
    // FINANCIAL PDF
    // =====================================================

    @Test
    void exportFinancialPdf_returnsValidPdf()
            throws Exception {

        FinancialReportResponse response =
                createFinancialResponse();

        when(reportService.getFinancialReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        )).thenReturn(response);

        byte[] result = export(ReportType.FINANCIAL);

        assertValidPdf(result);

        assertTrue(
                extractText(result)
                        .contains("FINANCIAL ANALYTICS REPORT")
        );
    }

    @Test
    void exportFinancialPdf_containsInvoiceAndPaymentAmounts()
            throws Exception {

        FinancialReportResponse response =
                createFinancialResponse();

        when(reportService.getFinancialReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        )).thenReturn(response);

        byte[] result = export(ReportType.FINANCIAL);

        String text = extractText(result);

        assertTrue(text.contains("125,000.00"));
        assertTrue(text.contains("95,000.00"));
    }

    @Test
    void exportFinancialPdf_displaysUnavailableMetricsAsNA()
            throws Exception {

        FinancialReportResponse response =
                createFinancialResponse();

        response.setTotalOutstandingAmount(null);
        response.setCashInflow(null);
        response.setCashOutflow(null);
        response.setNetCashFlow(null);

        when(reportService.getFinancialReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        )).thenReturn(response);

        byte[] result = export(ReportType.FINANCIAL);

        String text = extractText(result);

        assertTrue(
                text.contains("N/A"),
                "Unavailable financial metrics must display N/A"
        );
    }

    @Test
    void exportFinancialPdf_containsPaymentMethodBreakdown()
            throws Exception {

        FinancialReportResponse response =
                createFinancialResponse();

        response.setPaymentMethodBreakdown(
                List.of(
                        new ChartSeriesDTO.ChartSegment(
                                "CASH",
                                3L,
                                new BigDecimal("95000.00"),
                                new BigDecimal("100.00")
                        )
                )
        );

        when(reportService.getFinancialReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        )).thenReturn(response);

        byte[] result = export(ReportType.FINANCIAL);

        assertTrue(
                extractText(result).contains("CASH")
        );
    }

    // =====================================================
    // PERFORMANCE PDF
    // =====================================================

    @Test
    void exportPerformancePdf_returnsValidPdf()
            throws Exception {

        PerformanceReportResponse response =
                createPerformanceResponse();

        when(reportService.getPerformanceReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null,
                TECHNICIAN_ID,
                99L
        )).thenReturn(response);

        byte[] result = pdfService.exportPdf(
                ReportType.PERFORMANCE,
                PERIOD,
                REFERENCE_DATE,
                null,
                null,
                TECHNICIAN_ID,
                99L
        );

        assertValidPdf(result);

        verify(reportService).getPerformanceReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null,
                TECHNICIAN_ID,
                99L
        );
    }

    @Test
    void exportPerformancePdf_containsActorClassification()
            throws Exception {

        PerformanceReportResponse response =
                createPerformanceResponse();

        PerformanceReportResponse.UserAuditActivityItem actor =
                new PerformanceReportResponse.UserAuditActivityItem();

        actor.setActorUserId(99L);
        actor.setActorType("SYSTEM");
        actor.setTotalActions(10L);
        actor.setLastActivityAt(
                START_DATE.atTime(10, 0)
        );

        response.setUserAuditActivities(
                List.of(actor)
        );

        when(reportService.getPerformanceReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null,
                null,
                null
        )).thenReturn(response);

        byte[] result = export(ReportType.PERFORMANCE);

        assertTrue(
                extractText(result).contains("SYSTEM")
        );
    }

    // =====================================================
    // COMPREHENSIVE PDF
    // =====================================================

    @Test
    void exportComprehensivePdf_containsAllSections()
            throws Exception {

        ComprehensiveReportResponse response =
                createComprehensiveResponse();

        when(reportService.getComprehensiveReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        )).thenReturn(response);

        byte[] result = export(ReportType.COMPREHENSIVE);

        assertValidPdf(result);

        String text = extractText(result);

        assertTrue(
                text.contains("Financial Performance")
        );

        assertTrue(
                text.contains("Operational KPI Summary")
        );

        assertTrue(
                text.contains("Inventory & Stock Valuation")
        );

        assertTrue(
                text.contains("User & Technician Performance")
        );

        PdfReader reader = new PdfReader(result);

        try {
            assertTrue(
                    reader.getNumberOfPages() >= 4
            );
        } finally {
            reader.close();
        }
    }

    @Test
    void exportPdf_nullReportType_defaultsToComprehensive()
            throws Exception {

        when(reportService.getComprehensiveReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        )).thenReturn(createComprehensiveResponse());

        byte[] result = pdfService.exportPdf(
                null,
                PERIOD,
                REFERENCE_DATE,
                null,
                null,
                null,
                null
        );

        assertValidPdf(result);

        verify(reportService).getComprehensiveReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        );
    }

    @Test
    void exportPdf_nullPeriod_defaultsToMonthly()
            throws Exception {

        when(reportService.getFinancialReport(
                ReportPeriod.MONTHLY,
                REFERENCE_DATE,
                null,
                null
        )).thenReturn(createFinancialResponse());

        byte[] result = pdfService.exportPdf(
                ReportType.FINANCIAL,
                null,
                REFERENCE_DATE,
                null,
                null,
                null,
                null
        );

        assertValidPdf(result);
    }

    // =====================================================
    // ERROR HANDLING
    // =====================================================

    @Test
    void exportPdf_preservesResponseStatusException() {

        when(reportService.getFinancialReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        )).thenThrow(
                new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid date range"
                )
        );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> export(ReportType.FINANCIAL)
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    @Test
    void exportPdf_wrapsUnexpectedException() {

        when(reportService.getFinancialReport(
                PERIOD,
                REFERENCE_DATE,
                null,
                null
        )).thenThrow(
                new IllegalStateException(
                        "Test service error"
                )
        );

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> export(ReportType.FINANCIAL)
                );

        assertEquals(
                HttpStatus.INTERNAL_SERVER_ERROR,
                exception.getStatusCode()
        );
    }

    // =====================================================
    // SHARED PDF HELPERS
    // =====================================================

    private byte[] export(ReportType type) {

        return pdfService.exportPdf(
                type,
                PERIOD,
                REFERENCE_DATE,
                null,
                null,
                null,
                null
        );
    }

    private void assertValidPdf(byte[] bytes)
            throws Exception {

        assertNotNull(bytes);
        assertTrue(bytes.length > 5);

        String header = new String(
                bytes,
                0,
                5,
                StandardCharsets.US_ASCII
        );

        assertEquals("%PDF-", header);

        PdfReader reader = new PdfReader(bytes);

        try {
            assertTrue(
                    reader.getNumberOfPages() >= 1
            );
        } finally {
            reader.close();
        }
    }

    private String extractText(byte[] bytes)
            throws Exception {

        PdfReader reader = new PdfReader(bytes);

        try {
            PdfTextExtractor extractor =
                    new PdfTextExtractor(reader);

            StringBuilder text = new StringBuilder();

            for (int page = 1;
                 page <= reader.getNumberOfPages();
                 page++) {

                text.append(
                        extractor.getTextFromPage(page)
                );

                text.append('\n');
            }

            return text.toString();

        } finally {
            reader.close();
        }
    }

    // =====================================================
    // TEST FIXTURES
    // =====================================================

    private ReportMetadata createMetadata(
            ReportType type) {

        return new ReportMetadata(
                type,
                PERIOD,
                START_DATE,
                END_DATE,
                LocalDateTime.of(
                        2026, 11, 30, 12, 0
                ),
                "Asia/Colombo",
                "LKR"
        );
    }

    private OperationalReportResponse
    createOperationalResponse() {

        OperationalReportResponse response =
                new OperationalReportResponse();

        response.setMetadata(
                createMetadata(ReportType.OPERATIONAL)
        );

        response.setTotalAppointments(10L);
        response.setTotalJobs(8L);

        response.setAppointmentCompletionRate(
                new BigDecimal("80.00")
        );

        response.setJobCompletionRate(
                new BigDecimal("75.00")
        );

        response.setAverageJobCompletionHours(
                new BigDecimal("4.50")
        );

        response.setDeliveredNotificationsInPeriod(8L);
        response.setUndeliveredNotificationsInPeriod(1L);
        response.setDeliveryFailedNotificationsInPeriod(0L);
        response.setUnknownDeliveryNotificationsInPeriod(1L);

        response.setNotificationDeliveryStatusDistribution(
                List.of()
        );

        response.setTopServicesPerformed(List.of());
        response.setJobStatusDistribution(List.of());
        response.setAppointmentStatusDistribution(List.of());

        return response;
    }

    private StockReportResponse createStockResponse() {

        StockReportResponse response =
                new StockReportResponse();

        response.setMetadata(
                createMetadata(ReportType.STOCK)
        );

        response.setTotalStockItems(20L);
        response.setActiveStockItems(18L);

        response.setTotalUnitsInStock(
                new BigDecimal("100")
        );

        response.setTotalInventoryCostValue(
                new BigDecimal("50000.00")
        );

        response.setTotalInventorySellingValue(
                new BigDecimal("75000.00")
        );

        response.setStockInQuantity(BigDecimal.ZERO);
        response.setStockOutQuantity(BigDecimal.ZERO);

        response.setMovementTypeDistribution(List.of());
        response.setCategoryBreakdown(List.of());
        response.setSupplierSpendBreakdown(List.of());
        response.setLowStockItems(List.of());

        return response;
    }

    private FinancialReportResponse
    createFinancialResponse() {

        FinancialReportResponse response =
                new FinancialReportResponse();

        response.setMetadata(
                createMetadata(ReportType.FINANCIAL)
        );

        response.setRecordedServiceRevenue(
                new BigDecimal("100000.00")
        );

        response.setTotalInvoicedAmount(
                new BigDecimal("125000.00")
        );

        response.setTotalPaymentsReceived(
                new BigDecimal("95000.00")
        );

        response.setTotalOutstandingAmount(null);
        response.setCashInflow(null);
        response.setCashOutflow(null);
        response.setNetCashFlow(null);

        response.setBillingIntegrationNote(
                "Cash ledger integration is unavailable."
        );

        response.setFinancialTrend(List.of());
        response.setRevenueComposition(List.of());
        response.setPaymentMethodBreakdown(List.of());

        return response;
    }

    private PerformanceReportResponse
    createPerformanceResponse() {

        PerformanceReportResponse response =
                new PerformanceReportResponse();

        response.setMetadata(
                createMetadata(ReportType.PERFORMANCE)
        );

        response.setTotalEmployees(10L);
        response.setActiveEmployees(8L);
        response.setActiveTechniciansTracked(3L);
        response.setSystemActorsTracked(1L);
        response.setTotalAuditEventsInPeriod(10L);

        response.setTechnicianPerformances(List.of());
        response.setUserAuditActivities(List.of());
        response.setEmployeeRoster(List.of());
        response.setEmployeePositionDistribution(List.of());

        return response;
    }

    private ComprehensiveReportResponse
    createComprehensiveResponse() {

        ComprehensiveReportResponse response =
                new ComprehensiveReportResponse();

        response.setMetadata(
                createMetadata(ReportType.COMPREHENSIVE)
        );

        response.setFinancial(
                createFinancialResponse()
        );

        response.setOperational(
                createOperationalResponse()
        );

        response.setStock(
                createStockResponse()
        );

        response.setPerformance(
                createPerformanceResponse()
        );

        return response;
    }
}
