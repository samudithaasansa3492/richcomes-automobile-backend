package com.richcomes.garage.report.controller;

import com.richcomes.garage.report.dto.ComprehensiveReportResponse;
import com.richcomes.garage.report.dto.DashboardReportResponse;
import com.richcomes.garage.report.dto.FinancialReportResponse;
import com.richcomes.garage.report.dto.OperationalReportResponse;
import com.richcomes.garage.report.dto.PerformanceReportResponse;
import com.richcomes.garage.report.dto.StockReportResponse;

import com.richcomes.garage.report.enums.ReportPeriod;
import com.richcomes.garage.report.enums.ReportType;

import com.richcomes.garage.report.service.ReportPdfService;
import com.richcomes.garage.report.service.ReportService;

import org.springframework.format.annotation.DateTimeFormat;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Locale;

/**
 * Member 06 - Reports and Analytics.
 *
 * F3 Integration:
 * Billing, invoices, payments and financial reporting.
 *
 * Supports JSON reports and PDF exports.
 */
@RestController
@RequestMapping("/api/v1/reports")
public class ReportController {

    private final ReportService reportService;

    private final ReportPdfService reportPdfService;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public ReportController(
            ReportService reportService,
            ReportPdfService reportPdfService) {

        this.reportService = reportService;
        this.reportPdfService = reportPdfService;
    }

    // =====================================================
    // DASHBOARD REPORT
    // =====================================================

    @GetMapping("/dashboard")
    public ResponseEntity<DashboardReportResponse>
    getDashboardReport(

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate) {

        validateDateRange(startDate, endDate);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        reportService.getDashboardReport(
                                period,
                                referenceDate,
                                startDate,
                                endDate
                        )
                );
    }

    // =====================================================
    // OPERATIONAL REPORT
    // =====================================================

    @GetMapping("/operational")
    public ResponseEntity<OperationalReportResponse>
    getOperationalReport(

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate) {

        validateDateRange(startDate, endDate);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        reportService.getOperationalReport(
                                period,
                                referenceDate,
                                startDate,
                                endDate
                        )
                );
    }

    // =====================================================
    // STOCK REPORT
    // =====================================================

    @GetMapping("/stock")
    public ResponseEntity<StockReportResponse>
    getStockReport(

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate) {

        validateDateRange(startDate, endDate);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        reportService.getStockReport(
                                period,
                                referenceDate,
                                startDate,
                                endDate
                        )
                );
    }

    // =====================================================
    // F3 - FINANCIAL REPORT
    // =====================================================

    @GetMapping("/financial")
    public ResponseEntity<FinancialReportResponse>
    getFinancialReport(

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate) {

        validateDateRange(startDate, endDate);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        reportService.getFinancialReport(
                                period,
                                referenceDate,
                                startDate,
                                endDate
                        )
                );
    }

    // =====================================================
    // PERFORMANCE REPORT
    // =====================================================

    @GetMapping("/performance")
    public ResponseEntity<PerformanceReportResponse>
    getPerformanceReport(

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate,

            @RequestParam(required = false)
            Long technicianId,

            @RequestParam(required = false)
            Long actorUserId) {

        validateDateRange(startDate, endDate);

        validatePositiveId(
                technicianId,
                "technicianId"
        );

        validatePositiveId(
                actorUserId,
                "actorUserId"
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        reportService.getPerformanceReport(
                                period,
                                referenceDate,
                                startDate,
                                endDate,
                                technicianId,
                                actorUserId
                        )
                );
    }

    // =====================================================
    // COMPREHENSIVE REPORT
    // =====================================================

    @GetMapping("/comprehensive")
    public ResponseEntity<ComprehensiveReportResponse>
    getComprehensiveReport(

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate) {

        validateDateRange(startDate, endDate);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        reportService.getComprehensiveReport(
                                period,
                                referenceDate,
                                startDate,
                                endDate
                        )
                );
    }

    // =====================================================
    // GENERAL PDF EXPORT
    // =====================================================

    @GetMapping(
            value = "/export/pdf",
            produces = MediaType.APPLICATION_PDF_VALUE
    )
    public ResponseEntity<byte[]> exportReportPdf(

            @RequestParam(defaultValue = "COMPREHENSIVE")
            ReportType reportType,

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate,

            @RequestParam(required = false)
            Long technicianId,

            @RequestParam(required = false)
            Long actorUserId) {

        validateDateRange(startDate, endDate);

        validatePositiveId(
                technicianId,
                "technicianId"
        );

        validatePositiveId(
                actorUserId,
                "actorUserId"
        );

        if (reportType == null || period == null) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Report type and period are required"
            );
        }

        byte[] pdfBytes =
                reportPdfService.exportPdf(
                        reportType,
                        period,
                        referenceDate,
                        startDate,
                        endDate,
                        technicianId,
                        actorUserId
                );

        return buildPdfResponse(
                pdfBytes,
                reportType,
                period
        );
    }

    // =====================================================
    // OPERATIONAL PDF
    // =====================================================

    @GetMapping(
            value = "/operational/pdf",
            produces = MediaType.APPLICATION_PDF_VALUE
    )
    public ResponseEntity<byte[]> exportOperationalPdf(

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate) {

        return exportReportPdf(
                ReportType.OPERATIONAL,
                period,
                referenceDate,
                startDate,
                endDate,
                null,
                null
        );
    }

    // =====================================================
    // STOCK PDF
    // =====================================================

    @GetMapping(
            value = "/stock/pdf",
            produces = MediaType.APPLICATION_PDF_VALUE
    )
    public ResponseEntity<byte[]> exportStockPdf(

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate) {

        return exportReportPdf(
                ReportType.STOCK,
                period,
                referenceDate,
                startDate,
                endDate,
                null,
                null
        );
    }

    // =====================================================
    // FINANCIAL PDF
    // =====================================================

    @GetMapping(
            value = "/financial/pdf",
            produces = MediaType.APPLICATION_PDF_VALUE
    )
    public ResponseEntity<byte[]> exportFinancialPdf(

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate) {

        return exportReportPdf(
                ReportType.FINANCIAL,
                period,
                referenceDate,
                startDate,
                endDate,
                null,
                null
        );
    }

    // =====================================================
    // PERFORMANCE PDF
    // =====================================================

    @GetMapping(
            value = "/performance/pdf",
            produces = MediaType.APPLICATION_PDF_VALUE
    )
    public ResponseEntity<byte[]> exportPerformancePdf(

            @RequestParam(defaultValue = "MONTHLY")
            ReportPeriod period,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate referenceDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate endDate,

            @RequestParam(required = false)
            Long technicianId,

            @RequestParam(required = false)
            Long actorUserId) {

        return exportReportPdf(
                ReportType.PERFORMANCE,
                period,
                referenceDate,
                startDate,
                endDate,
                technicianId,
                actorUserId
        );
    }

    // =====================================================
    // DATE RANGE VALIDATION
    // =====================================================

    private void validateDateRange(
            LocalDate startDate,
            LocalDate endDate) {

        if (startDate != null
                && endDate != null
                && startDate.isAfter(endDate)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Start date cannot be after end date"
            );
        }
    }

    // =====================================================
    // OPTIONAL POSITIVE ID VALIDATION
    // =====================================================

    private void validatePositiveId(
            Long id,
            String fieldName) {

        if (id != null && id <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    fieldName + " must be a positive number"
            );
        }
    }

    // =====================================================
    // BUILD PDF RESPONSE
    // =====================================================

    private ResponseEntity<byte[]> buildPdfResponse(

            byte[] pdfBytes,

            ReportType reportType,

            ReportPeriod period) {

        if (pdfBytes == null || pdfBytes.length == 0) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Report PDF generation failed"
            );
        }

        String filename = String.format(
                Locale.ROOT,
                "richcomes-%s-%s-report.pdf",
                reportType.name().toLowerCase(Locale.ROOT),
                period.name().toLowerCase(Locale.ROOT)
        );

        HttpHeaders headers = new HttpHeaders();

        headers.setContentType(
                MediaType.APPLICATION_PDF
        );

        headers.setContentDisposition(
                ContentDisposition.attachment()
                        .filename(filename)
                        .build()
        );

        headers.setContentLength(
                pdfBytes.length
        );

        return ResponseEntity.ok()
                .headers(headers)
                .cacheControl(CacheControl.noStore())
                .body(pdfBytes);
    }
}
