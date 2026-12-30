package com.richcomes.garage.billing.service;

import com.richcomes.garage.billing.dto.BillingDashboardSummaryResponse;
import com.richcomes.garage.billing.enums.InvoiceStatus;
import com.richcomes.garage.billing.repository.InvoiceRepository;
import com.richcomes.garage.billing.repository.PaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
public class BillingDashboardService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Colombo");
    private final InvoiceRepository invoices;
    private final PaymentRepository payments;

    public BillingDashboardService(InvoiceRepository invoices, PaymentRepository payments) {
        this.invoices = invoices;
        this.payments = payments;
    }

    @Transactional(readOnly = true)
    public BillingDashboardSummaryResponse getSummary() {
        long drafts = invoices.countByStatus(InvoiceStatus.DRAFT);
        long settled = invoices.countByStatus(InvoiceStatus.PAID);
        BigDecimal outstanding = invoices.findByStatusIn(List.of(InvoiceStatus.ISSUED)).stream()
                .map(invoice -> {
                    BigDecimal received = payments.sumAmountByInvoiceId(invoice.getId());
                    return invoice.getTotalAmount().subtract(received == null ? BigDecimal.ZERO : received);
                }).reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        BigDecimal receivedToday = payments.sumPaymentsForPeriod(
                today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        return new BillingDashboardSummaryResponse(drafts, outstanding, settled,
                receivedToday == null ? BigDecimal.ZERO : receivedToday);
    }
}
