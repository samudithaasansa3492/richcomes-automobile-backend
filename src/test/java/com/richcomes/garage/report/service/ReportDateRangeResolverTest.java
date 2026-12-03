package com.richcomes.garage.report.service;

import com.richcomes.garage.report.enums.ReportPeriod;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ReportDateRangeResolverTest {

    private final ReportDateRangeResolver resolver =
            new ReportDateRangeResolver();

    @Test
    void resolveMonthly_returnsFirstAndLastDay() {

        var window = resolver.resolve(
                ReportPeriod.MONTHLY,
                LocalDate.of(2026, 11, 15),
                null,
                null
        );

        assertEquals(
                LocalDate.of(2026, 11, 1),
                window.startDate()
        );

        assertEquals(
                LocalDate.of(2026, 11, 30),
                window.endDate()
        );
    }

    @Test
    void resolveMonthly_handlesLeapYear() {

        var window = resolver.resolve(
                ReportPeriod.MONTHLY,
                LocalDate.of(2024, 2, 15),
                null,
                null
        );

        assertEquals(
                LocalDate.of(2024, 2, 1),
                window.startDate()
        );

        assertEquals(
                LocalDate.of(2024, 2, 29),
                window.endDate()
        );
    }

    @Test
    void resolveMonthly_handlesNonLeapYear() {

        var window = resolver.resolve(
                ReportPeriod.MONTHLY,
                LocalDate.of(2026, 2, 15),
                null,
                null
        );

        assertEquals(
                LocalDate.of(2026, 2, 28),
                window.endDate()
        );
    }

    @Test
    void resolveWeekly_returnsMondayToSunday() {

        var window = resolver.resolve(
                ReportPeriod.WEEKLY,
                LocalDate.of(2026, 11, 26),
                null,
                null
        );

        assertEquals(
                LocalDate.of(2026, 11, 23),
                window.startDate()
        );

        assertEquals(
                LocalDate.of(2026, 11, 29),
                window.endDate()
        );
    }

    @Test
    void resolveYearly_returnsEntireYear() {

        var window = resolver.resolve(
                ReportPeriod.YEARLY,
                LocalDate.of(2026, 6, 10),
                null,
                null
        );

        assertEquals(
                LocalDate.of(2026, 1, 1),
                window.startDate()
        );

        assertEquals(
                LocalDate.of(2026, 12, 31),
                window.endDate()
        );
    }

    @Test
    void resolveCustom_returnsProvidedDateRange() {

        LocalDate start = LocalDate.of(2026, 11, 5);
        LocalDate end = LocalDate.of(2026, 11, 20);

        var window = resolver.resolve(
                ReportPeriod.CUSTOM,
                null,
                start,
                end
        );

        assertEquals(start, window.startDate());
        assertEquals(end, window.endDate());
    }

    @Test
    void resolveCustom_acceptsSingleDay() {

        LocalDate date = LocalDate.of(2026, 11, 10);

        var window = resolver.resolve(
                ReportPeriod.CUSTOM,
                null,
                date,
                date
        );

        assertEquals(date, window.startDate());
        assertEquals(date, window.endDate());
    }

    @Test
    void resolveNullPeriod_defaultsToMonthly() {

        var window = resolver.resolve(
                null,
                LocalDate.of(2026, 11, 15),
                null,
                null
        );

        assertEquals(
                LocalDate.of(2026, 11, 1),
                window.startDate()
        );

        assertEquals(
                LocalDate.of(2026, 11, 30),
                window.endDate()
        );
    }

    @Test
    void resolveCustom_rejectsMissingStartDate() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> resolver.resolve(
                                ReportPeriod.CUSTOM,
                                null,
                                null,
                                LocalDate.of(2026, 11, 20)
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    @Test
    void resolveCustom_rejectsMissingEndDate() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> resolver.resolve(
                                ReportPeriod.CUSTOM,
                                null,
                                LocalDate.of(2026, 11, 5),
                                null
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    @Test
    void resolveCustom_rejectsReversedDates() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> resolver.resolve(
                                ReportPeriod.CUSTOM,
                                null,
                                LocalDate.of(2026, 11, 20),
                                LocalDate.of(2026, 11, 5)
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    @Test
    void resolveMonthly_rejectsCustomDates() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> resolver.resolve(
                                ReportPeriod.MONTHLY,
                                null,
                                LocalDate.of(2026, 11, 1),
                                LocalDate.of(2026, 11, 30)
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    @Test
    void resolveCustom_rejectsReferenceDate() {

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> resolver.resolve(
                                ReportPeriod.CUSTOM,
                                LocalDate.of(2026, 11, 10),
                                LocalDate.of(2026, 11, 1),
                                LocalDate.of(2026, 11, 30)
                        )
                );

        assertEquals(
                HttpStatus.BAD_REQUEST,
                exception.getStatusCode()
        );
    }

    @Test
    void dateWindow_returnsCorrectStartInclusive() {

        var window = new ReportDateRangeResolver.DateWindow(
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30)
        );

        assertEquals(
                LocalDate.of(2026, 11, 1).atStartOfDay(),
                window.startInclusive()
        );
    }

    @Test
    void dateWindow_returnsCorrectEndExclusive() {

        var window = new ReportDateRangeResolver.DateWindow(
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30)
        );

        assertEquals(
                LocalDate.of(2026, 12, 1).atStartOfDay(),
                window.endExclusive()
        );
    }

    @Test
    void businessZone_isAsiaColombo() {

        assertEquals(
                "Asia/Colombo",
                ReportDateRangeResolver.BUSINESS_ZONE.getId()
        );
    }
}
