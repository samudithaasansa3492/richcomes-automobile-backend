package com.richcomes.garage.report.service;

import com.richcomes.garage.report.enums.ReportPeriod;
import com.richcomes.garage.report.enums.ReportType;

import java.time.LocalDate;
import java.util.UUID;

public interface ReportPdfService {

    byte[] exportPdf(
            ReportType reportType,
            ReportPeriod period,
            LocalDate referenceDate,
            LocalDate startDate,
            LocalDate endDate,
            UUID technicianId,
            Long actorUserId
    );
}
