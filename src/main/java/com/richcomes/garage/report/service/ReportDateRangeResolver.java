package com.richcomes.garage.report.service;

import com.richcomes.garage.report.enums.ReportPeriod;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

/**
 * Member 06 - Report Date Range Resolver.
 *
 * Resolves reporting periods using the
 * Sri Lankan business timezone.
 *
 * Supports F3 financial reporting date boundaries.
 */
@Component
public class ReportDateRangeResolver {

    public static final ZoneId BUSINESS_ZONE =
            ZoneId.of("Asia/Colombo");

    // =====================================================
    // REPORT DATE WINDOW
    // =====================================================

    public record DateWindow(
            LocalDate startDate,
            LocalDate endDate) {

        public DateWindow {

            if (startDate == null || endDate == null) {

                throw new IllegalArgumentException(
                        "Start date and end date are required"
                );
            }

            if (startDate.isAfter(endDate)) {

                throw new IllegalArgumentException(
                        "Start date cannot be after end date"
                );
            }

            if (endDate.equals(LocalDate.MAX)) {

                throw new IllegalArgumentException(
                        "End date exceeds supported query range"
                );
            }
        }

        /**
         * Inclusive beginning of the reporting period.
         */
        public LocalDateTime startInclusive() {

            return startDate.atStartOfDay();
        }

        /**
         * Exclusive ending of the reporting period.
         */
        public LocalDateTime endExclusive() {

            return endDate.plusDays(1).atStartOfDay();
        }
    }

    // =====================================================
    // RESOLVE REPORT PERIOD
    // =====================================================

    public DateWindow resolve(
            ReportPeriod period,
            LocalDate referenceDate,
            LocalDate startDate,
            LocalDate endDate) {

        ReportPeriod effectivePeriod =
                period != null
                        ? period
                        : ReportPeriod.MONTHLY;

        validateParameters(
                effectivePeriod,
                referenceDate,
                startDate,
                endDate
        );

        LocalDate anchor =
                referenceDate != null
                        ? referenceDate
                        : LocalDate.now(BUSINESS_ZONE);

        try {

            return switch (effectivePeriod) {

                case WEEKLY -> new DateWindow(

                        anchor.with(
                                TemporalAdjusters.previousOrSame(
                                        DayOfWeek.MONDAY
                                )
                        ),

                        anchor.with(
                                TemporalAdjusters.nextOrSame(
                                        DayOfWeek.SUNDAY
                                )
                        )
                );

                case MONTHLY -> new DateWindow(

                        anchor.withDayOfMonth(1),

                        anchor.withDayOfMonth(
                                anchor.lengthOfMonth()
                        )
                );

                case YEARLY -> new DateWindow(

                        anchor.withDayOfYear(1),

                        anchor.withDayOfYear(
                                anchor.lengthOfYear()
                        )
                );

                case CUSTOM -> new DateWindow(
                        startDate,
                        endDate
                );
            };

        } catch (java.time.DateTimeException |
                 IllegalArgumentException exception) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid or unsupported reporting date range"
            );
        }
    }

    // =====================================================
    // VALIDATE REPORT PARAMETERS
    // =====================================================

    private void validateParameters(
            ReportPeriod period,
            LocalDate referenceDate,
            LocalDate startDate,
            LocalDate endDate) {

        // Standard periods cannot accept custom dates.

        if (period != ReportPeriod.CUSTOM
                && (startDate != null || endDate != null)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "startDate and endDate can only be "
                            + "used when period is CUSTOM"
            );
        }

        // Custom period validation.

        if (period == ReportPeriod.CUSTOM) {

            if (referenceDate != null) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "referenceDate cannot be used "
                                + "when period is CUSTOM"
                );
            }

            if (startDate == null || endDate == null) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "startDate and endDate are required "
                                + "when period is CUSTOM"
                );
            }

            if (startDate.isAfter(endDate)) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "startDate cannot be after endDate"
                );
            }
        }
    }
}
