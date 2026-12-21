package com.richcomes.garage.report.integration;

import com.richcomes.garage.billing.enums.InvoiceStatus;
import com.richcomes.garage.billing.repository.InvoiceRepository;
import com.richcomes.garage.billing.repository.PaymentRepository;
import com.richcomes.garage.report.dto.ChartSeriesDTO;
import com.richcomes.garage.report.service.ReportDateRangeResolver;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Member 06 - F3 Billing Report Integration.
 *
 * Integrates Member 05 invoice and payment data
 * into the reporting module.
 */
@Component
@Transactional(readOnly = true)
public class BillingReportAdapter {

    private static final List<InvoiceStatus>
            ELIGIBLE_INVOICE_STATUSES = List.of(
                    InvoiceStatus.ISSUED,
                    InvoiceStatus.PAID
            );

    private final PaymentRepository paymentRepository;
    private final InvoiceRepository invoiceRepository;
    @org.springframework.beans.factory.annotation.Value("${richcomes.independent.billing.enabled:false}")
    private boolean independentBillingEnabled;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public BillingReportAdapter(
            PaymentRepository paymentRepository,
            InvoiceRepository invoiceRepository) {

        this.paymentRepository = paymentRepository;
        this.invoiceRepository = invoiceRepository;
    }

    // =====================================================
    // TOTAL INVOICED AMOUNT
    // =====================================================

    public BigDecimal getTotalInvoicedAmount(
            ReportDateRangeResolver.DateWindow window) {

        Objects.requireNonNull(
                window,
                "Reporting date window is required"
        );

        BigDecimal total =
                invoiceRepository.sumInvoicesForPeriod(
                        window.startInclusive(),
                        window.endExclusive(),
                        ELIGIBLE_INVOICE_STATUSES
                );

        return scale2(total);
    }

    // =====================================================
    // TOTAL RECORDED PAYMENTS
    // =====================================================

    public BigDecimal getPaymentsReceived(
            ReportDateRangeResolver.DateWindow window) {

        Objects.requireNonNull(
                window,
                "Reporting date window is required"
        );

        BigDecimal total =
                paymentRepository.sumPaymentsForPeriod(
                        window.startInclusive(),
                        window.endExclusive()
                );

        return scale2(total);
    }

    // =====================================================
    // TOTAL ELIGIBLE INVOICE COUNT
    // =====================================================

    public long getInvoiceCount(
            ReportDateRangeResolver.DateWindow window) {

        Objects.requireNonNull(
                window,
                "Reporting date window is required"
        );

        return invoiceRepository.countInvoicesForPeriod(
                window.startInclusive(),
                window.endExclusive(),
                ELIGIBLE_INVOICE_STATUSES
        );
    }

    // =====================================================
    // PAYMENT METHOD BREAKDOWN
    // =====================================================

    public List<ChartSeriesDTO.ChartSegment>
    getPaymentMethodBreakdown(
            ReportDateRangeResolver.DateWindow window) {

        Objects.requireNonNull(
                window,
                "Reporting date window is required"
        );

        List<Object[]> rows =
                paymentRepository.summarizePaymentsByMethod(
                        window.startInclusive(),
                        window.endExclusive()
                );

        BigDecimal totalPayments = rows.stream()
                .map(row -> safeAmount((BigDecimal) row[2]))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<ChartSeriesDTO.ChartSegment> segments =
                new ArrayList<>();

        for (Object[] row : rows) {

            String paymentMethod =
                    row[0] != null
                            ? row[0].toString()
                            : "UNKNOWN";

            long count = ((Number) row[1]).longValue();

            BigDecimal amount =
                    safeAmount((BigDecimal) row[2]);

            segments.add(
                    new ChartSeriesDTO.ChartSegment(
                            paymentMethod,
                            count,
                            scale2(amount),
                            percentage(amount, totalPayments)
                    )
            );
        }

        segments.sort(
                Comparator.comparing(
                        ChartSeriesDTO.ChartSegment::getValue
                ).reversed()
        );

        return segments;
    }

    // =====================================================
    // OUTSTANDING BALANCE
    // =====================================================

    public BigDecimal getCurrentOutstandingAmount() {

        return independentBillingEnabled ? scale2(invoiceRepository.sumCurrentOutstanding()) : null;
    }

    // =====================================================
    // CASH LEDGER INTEGRATION
    // =====================================================

    public BigDecimal getCashInflow(
            ReportDateRangeResolver.DateWindow window) {

        if (!independentBillingEnabled) return null;
        Objects.requireNonNull(window, "Reporting date window is required");
        return scale2(jdbc.queryForObject("""
                SELECT COALESCE(SUM(l.amount),0) FROM garage.cash_ledger_entries l
                JOIN garage.payments p ON p.id=l.payment_id
                WHERE l.entry_type='RECEIPT' AND l.payment_method='CASH'
                AND p.payment_date >= ? AND p.payment_date < ?
                """, BigDecimal.class, window.startInclusive(), window.endExclusive()));
    }

    public BigDecimal getCashOutflow(
            ReportDateRangeResolver.DateWindow window) {

        // Cash ledger dependency is unavailable.

        return null;
    }

    public BigDecimal getNetCashFlow(
            ReportDateRangeResolver.DateWindow window) {

        BigDecimal inflow = getCashInflow(window);
        BigDecimal outflow = getCashOutflow(window);

        if (inflow == null || outflow == null) {
            return null;
        }

        return scale2(inflow.subtract(outflow));
    }

    // =====================================================
    // SHARED HELPERS
    // =====================================================

    private BigDecimal safeAmount(BigDecimal value) {

        return value != null
                ? value
                : BigDecimal.ZERO;
    }

    private BigDecimal scale2(BigDecimal value) {

        return safeAmount(value)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal percentage(
            BigDecimal part,
            BigDecimal total) {

        if (part == null
                || total == null
                || total.signum() <= 0) {

            return BigDecimal.ZERO.setScale(2);
        }

        return part
                .multiply(BigDecimal.valueOf(100))
                .divide(
                        total,
                        2,
                        RoundingMode.HALF_UP
                );
    }
}
