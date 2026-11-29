package com.richcomes.garage.report.integration;

import com.richcomes.garage.billing.enums.InvoiceStatus;
import com.richcomes.garage.billing.repository.InvoiceRepository;
import com.richcomes.garage.billing.repository.PaymentRepository;
import com.richcomes.garage.report.dto.ChartSeriesDTO;
import com.richcomes.garage.report.service.ReportDateRangeResolver;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BillingReportAdapterTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private InvoiceRepository invoiceRepository;

    private BillingReportAdapter adapter;

    private ReportDateRangeResolver.DateWindow window;

    private static final List<InvoiceStatus> VALID_STATUSES =
            List.of(
                    InvoiceStatus.ISSUED,
                    InvoiceStatus.PAID
            );

    @BeforeEach
    void setUp() {

        adapter = new BillingReportAdapter(
                paymentRepository,
                invoiceRepository
        );

        window = new ReportDateRangeResolver.DateWindow(
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30)
        );
    }

    // =====================================================
    // INVOICE REPORTING
    // =====================================================

    @Test
    void getTotalInvoicedAmount_returnsCorrectAmount() {

        when(invoiceRepository.sumInvoicesForPeriod(
                window.startInclusive(),
                window.endExclusive(),
                VALID_STATUSES
        )).thenReturn(new BigDecimal("150000"));

        BigDecimal result =
                adapter.getTotalInvoicedAmount(window);

        assertEquals(
                new BigDecimal("150000.00"),
                result
        );
    }

    @Test
    void getTotalInvoicedAmount_returnsZeroWhenNull() {

        when(invoiceRepository.sumInvoicesForPeriod(
                window.startInclusive(),
                window.endExclusive(),
                VALID_STATUSES
        )).thenReturn(null);

        assertEquals(
                new BigDecimal("0.00"),
                adapter.getTotalInvoicedAmount(window)
        );
    }

    @Test
    void getTotalInvoicedAmount_roundsToTwoDecimals() {

        when(invoiceRepository.sumInvoicesForPeriod(
                window.startInclusive(),
                window.endExclusive(),
                VALID_STATUSES
        )).thenReturn(new BigDecimal("5000.125"));

        assertEquals(
                new BigDecimal("5000.13"),
                adapter.getTotalInvoicedAmount(window)
        );
    }

    @Test
    void getTotalInvoicedAmount_usesEligibleStatuses() {

        when(invoiceRepository.sumInvoicesForPeriod(
                window.startInclusive(),
                window.endExclusive(),
                VALID_STATUSES
        )).thenReturn(BigDecimal.ZERO);

        adapter.getTotalInvoicedAmount(window);

        verify(invoiceRepository).sumInvoicesForPeriod(
                window.startInclusive(),
                window.endExclusive(),
                List.of(
                        InvoiceStatus.ISSUED,
                        InvoiceStatus.PAID
                )
        );
    }

    @Test
    void getTotalInvoicedAmount_rejectsNullWindow() {

        assertThrows(
                NullPointerException.class,
                () -> adapter.getTotalInvoicedAmount(null)
        );

        verifyNoInteractions(invoiceRepository);
    }

    @Test
    void getInvoiceCount_returnsEligibleCount() {

        when(invoiceRepository.countInvoicesForPeriod(
                window.startInclusive(),
                window.endExclusive(),
                VALID_STATUSES
        )).thenReturn(12L);

        assertEquals(
                12L,
                adapter.getInvoiceCount(window)
        );
    }

    @Test
    void getInvoiceCount_returnsZeroWhenEmpty() {

        when(invoiceRepository.countInvoicesForPeriod(
                window.startInclusive(),
                window.endExclusive(),
                VALID_STATUSES
        )).thenReturn(0L);

        assertEquals(
                0L,
                adapter.getInvoiceCount(window)
        );
    }

    @Test
    void getInvoiceCount_rejectsNullWindow() {

        assertThrows(
                NullPointerException.class,
                () -> adapter.getInvoiceCount(null)
        );

        verifyNoInteractions(invoiceRepository);
    }

    // =====================================================
    // PAYMENT REPORTING
    // =====================================================

    @Test
    void getPaymentsReceived_returnsCorrectAmount() {

        when(paymentRepository.sumPaymentsForPeriod(
                window.startInclusive(),
                window.endExclusive()
        )).thenReturn(new BigDecimal("90000"));

        assertEquals(
                new BigDecimal("90000.00"),
                adapter.getPaymentsReceived(window)
        );
    }

    @Test
    void getPaymentsReceived_returnsZeroWhenNull() {

        when(paymentRepository.sumPaymentsForPeriod(
                window.startInclusive(),
                window.endExclusive()
        )).thenReturn(null);

        assertEquals(
                new BigDecimal("0.00"),
                adapter.getPaymentsReceived(window)
        );
    }

    @Test
    void getPaymentsReceived_rejectsNullWindow() {

        assertThrows(
                NullPointerException.class,
                () -> adapter.getPaymentsReceived(null)
        );

        verifyNoInteractions(paymentRepository);
    }

    // =====================================================
    // PAYMENT METHOD BREAKDOWN
    // =====================================================

    @Test
    void getPaymentMethodBreakdown_calculatesPercentages() {

        List<Object[]> rows = List.of(
                new Object[]{
                        "CASH",
                        3L,
                        new BigDecimal("7500")
                },
                new Object[]{
                        "CARD",
                        2L,
                        new BigDecimal("2500")
                }
        );

        when(paymentRepository.summarizePaymentsByMethod(
                window.startInclusive(),
                window.endExclusive()
        )).thenReturn(rows);

        List<ChartSeriesDTO.ChartSegment> result =
                adapter.getPaymentMethodBreakdown(window);

        assertEquals(2, result.size());

        ChartSeriesDTO.ChartSegment cash = result.get(0);
        ChartSeriesDTO.ChartSegment card = result.get(1);

        assertEquals("CASH", cash.getLabel());
        assertEquals(3L, cash.getCount());
        assertEquals(
                new BigDecimal("7500.00"),
                cash.getValue()
        );
        assertEquals(
                new BigDecimal("75.00"),
                cash.getPercentage()
        );

        assertEquals("CARD", card.getLabel());
        assertEquals(2L, card.getCount());
        assertEquals(
                new BigDecimal("2500.00"),
                card.getValue()
        );
        assertEquals(
                new BigDecimal("25.00"),
                card.getPercentage()
        );
    }

    @Test
    void getPaymentMethodBreakdown_sortsByAmountDescending() {

        List<Object[]> rows = List.of(
                new Object[]{
                        "CARD",
                        1L,
                        new BigDecimal("2000")
                },
                new Object[]{
                        "CASH",
                        2L,
                        new BigDecimal("8000")
                }
        );

        when(paymentRepository.summarizePaymentsByMethod(
                window.startInclusive(),
                window.endExclusive()
        )).thenReturn(rows);

        var result =
                adapter.getPaymentMethodBreakdown(window);

        assertEquals(
                "CASH",
                result.get(0).getLabel()
        );

        assertEquals(
                "CARD",
                result.get(1).getLabel()
        );
    }

    @Test
    void getPaymentMethodBreakdown_returnsEmptyList() {

        when(paymentRepository.summarizePaymentsByMethod(
                window.startInclusive(),
                window.endExclusive()
        )).thenReturn(List.of());

        var result =
                adapter.getPaymentMethodBreakdown(window);

        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void getPaymentMethodBreakdown_handlesZeroAmount() {

        List<Object[]> rows = List.<Object[]>of(
                new Object[]{
                        "CASH",
                        1L,
                        BigDecimal.ZERO
                }
        );

        when(paymentRepository.summarizePaymentsByMethod(
                window.startInclusive(),
                window.endExclusive()
        )).thenReturn(rows);

        var result =
                adapter.getPaymentMethodBreakdown(window);

        assertEquals(
                new BigDecimal("0.00"),
                result.get(0).getPercentage()
        );
    }

    @Test
    void getPaymentMethodBreakdown_handlesUnknownMethod() {

        List<Object[]> rows = List.<Object[]>of(
                new Object[]{
                        null,
                        1L,
                        new BigDecimal("1000")
                }
        );

        when(paymentRepository.summarizePaymentsByMethod(
                window.startInclusive(),
                window.endExclusive()
        )).thenReturn(rows);

        var result =
                adapter.getPaymentMethodBreakdown(window);

        assertEquals(
                "UNKNOWN",
                result.get(0).getLabel()
        );
    }

    @Test
    void getPaymentMethodBreakdown_handlesNullAmount() {

        List<Object[]> rows = List.<Object[]>of(
                new Object[]{
                        "CASH",
                        1L,
                        null
                }
        );

        when(paymentRepository.summarizePaymentsByMethod(
                window.startInclusive(),
                window.endExclusive()
        )).thenReturn(rows);

        var result =
                adapter.getPaymentMethodBreakdown(window);

        assertEquals(
                new BigDecimal("0.00"),
                result.get(0).getValue()
        );

        assertEquals(
                new BigDecimal("0.00"),
                result.get(0).getPercentage()
        );
    }

    @Test
    void getPaymentMethodBreakdown_rejectsNullWindow() {

        assertThrows(
                NullPointerException.class,
                () -> adapter.getPaymentMethodBreakdown(null)
        );

        verifyNoInteractions(paymentRepository);
    }

    // =====================================================
    // UNAVAILABLE FINANCIAL METRICS
    // =====================================================

    @Test
    void getCurrentOutstandingAmount_returnsNull() {

        assertNull(
                adapter.getCurrentOutstandingAmount()
        );
    }

    @Test
    void getCashInflow_returnsNullWithoutLedger() {

        assertNull(
                adapter.getCashInflow(window)
        );
    }

    @Test
    void getCashOutflow_returnsNullWithoutLedger() {

        assertNull(
                adapter.getCashOutflow(window)
        );
    }

    @Test
    void getNetCashFlow_returnsNullWithoutLedger() {

        assertNull(
                adapter.getNetCashFlow(window)
        );

        verifyNoInteractions(
                paymentRepository,
                invoiceRepository
        );
    }
}
