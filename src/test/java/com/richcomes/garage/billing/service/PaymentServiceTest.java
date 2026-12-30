package com.richcomes.garage.billing.service;

import com.richcomes.garage.billing.dto.PaymentCreateRequest;
import com.richcomes.garage.billing.dto.PaymentResponse;
import com.richcomes.garage.billing.entity.Invoice;
import com.richcomes.garage.billing.entity.Payment;
import com.richcomes.garage.billing.enums.InvoiceStatus;
import com.richcomes.garage.billing.enums.PaymentMethod;
import com.richcomes.garage.billing.repository.InvoiceRepository;
import com.richcomes.garage.billing.repository.PaymentRepository;
import com.richcomes.garage.billing.repository.CashLedgerEntryRepository;
import com.richcomes.garage.billing.entity.CashLedgerEntry;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.List;

import com.richcomes.garage.billing.dto.PaymentSummaryResponse;

class PaymentServiceTest {

    @Test
    void successfulPaymentPostsReceiptToCashLedger() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        CashLedgerEntryRepository ledger = mock(CashLedgerEntryRepository.class);
        PaymentService service = new PaymentService(invoices, payments, ledger);
        Invoice invoice = mock(Invoice.class);
        when(invoice.getId()).thenReturn(10L);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.ISSUED);
        when(invoice.getTotalAmount()).thenReturn(new BigDecimal("100.00"));
        when(invoices.findByIdForUpdate(10L)).thenReturn(Optional.of(invoice));
        when(payments.sumAmountByInvoiceId(10L)).thenReturn(new BigDecimal("60.00"));
        when(payments.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setAmount(new BigDecimal("40.00"));
        request.setPaymentMethod(PaymentMethod.CASH);
        request.setReferenceNo("RCPT-10-2");

        PaymentResponse response = service.recordPayment(10L, request, "cashier.one");

        assertEquals(10L, response.getInvoiceId());
        assertEquals(new BigDecimal("40.00"), response.getAmount());
        verify(invoice).markPaid();
        verify(ledger).save(argThat(entry -> entry.getInvoice() == invoice
                && entry.getAmount().equals(new BigDecimal("40.00"))
                && entry.getPaymentMethod() == PaymentMethod.CASH
                && entry.getReferenceNo().equals("RCPT-10-2")
                && entry.getCreatedBy().equals("cashier.one")));
    }

    private PaymentService service(InvoiceRepository invoices, PaymentRepository payments) {
        return new PaymentService(invoices, payments);
    }

    private PaymentService settlementService(
            InvoiceRepository invoices, PaymentRepository payments) {
        when(invoices.findJobAssociations(10)).thenReturn(
                java.util.Collections.singletonList(new Object[]{20, 30}));
        return new PaymentService(invoices, payments);
    }

    @Test
    void returnsFalseWhenJobHasNoActiveInvoice() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        var service = settlementService(invoices, payments);

        when(invoices.findActiveByJobForUpdate(10, InvoiceStatus.CANCELLED))
                .thenReturn(List.of());

        assertEquals(false, service.hasFullyPaidInvoiceForJob(10L));
        verifyNoInteractions(payments);
    }

    @Test
    void returnsFalseForAnIssuedInvoiceWithPartialPayment() {
        assertSettlement(InvoiceStatus.ISSUED, "40.00", false);
    }

    @Test
    void returnsTrueWhenPaidInvoiceMatchesRecordedPayments() {
        assertSettlement(InvoiceStatus.PAID, "100.0", true);
    }

    @Test
    void returnsFalseWhenPaidInvoiceDoesNotMatchRecordedPayments() {
        assertSettlement(InvoiceStatus.PAID, "99.99", false);
    }

    private void assertSettlement(InvoiceStatus status, String paid, boolean expected) {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        var service = settlementService(invoices, payments);
        Invoice invoice = mock(Invoice.class);
        when(invoice.getStatus()).thenReturn(status);
        when(invoice.getServiceJobId()).thenReturn(10);
        when(invoice.getCustomerId()).thenReturn(20L);
        when(invoice.getVehicleId()).thenReturn(30L);
        when(invoice.getInvoiceNo()).thenReturn("INV-42");
        when(invoices.findActiveByJobForUpdate(10, InvoiceStatus.CANCELLED))
                .thenReturn(List.of(invoice));
        when(invoice.getId()).thenReturn(42L);
        when(invoice.getTotalAmount()).thenReturn(new BigDecimal("100.00"));
        when(payments.sumAmountByInvoiceId(42L)).thenReturn(new BigDecimal(paid));

        assertEquals(expected, service.hasFullyPaidInvoiceForJob(10L));
    }

    @Test
    void rejectsDuplicateActiveInvoicesBeforeReconcilingPayments() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        var service = settlementService(invoices, payments);
        when(invoices.findActiveByJobForUpdate(10, InvoiceStatus.CANCELLED))
                .thenReturn(List.of(mock(Invoice.class), mock(Invoice.class)));

        assertEquals(false, service.hasFullyPaidInvoiceForJob(10L));
        verifyNoInteractions(payments);
    }

    @Test
    void rejectsInvoiceWithDifferentCustomer() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        var service = settlementService(invoices, payments);
        Invoice invoice = mock(Invoice.class);
        when(invoice.getServiceJobId()).thenReturn(10);
        when(invoice.getCustomerId()).thenReturn(99L);
        when(invoices.findActiveByJobForUpdate(10, InvoiceStatus.CANCELLED))
                .thenReturn(List.of(invoice));

        assertEquals(false, service.hasFullyPaidInvoiceForJob(10L));
        verifyNoInteractions(payments);
    }

    @Test
    void rejectsInvoiceWithDifferentVehicle() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        var service = settlementService(invoices, payments);
        Invoice invoice = mock(Invoice.class);
        when(invoice.getServiceJobId()).thenReturn(10);
        when(invoice.getCustomerId()).thenReturn(20L);
        when(invoice.getVehicleId()).thenReturn(99L);
        when(invoices.findActiveByJobForUpdate(10, InvoiceStatus.CANCELLED))
                .thenReturn(List.of(invoice));

        assertEquals(false, service.hasFullyPaidInvoiceForJob(10L));
        verifyNoInteractions(payments);
    }

    @Test
    void rejectsMissingJob() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        var service = new PaymentService(invoices, payments);
        when(invoices.findJobAssociations(10)).thenReturn(List.of());

        assertEquals(false, service.hasFullyPaidInvoiceForJob(10L));
        verify(invoices, never()).findActiveByJobForUpdate(any(), any());
        verifyNoInteractions(payments);
    }

    @Test
    void rejectsZeroTotalUntilSettlementPolicyIsApproved() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        var service = settlementService(invoices, payments);
        Invoice invoice = mock(Invoice.class);
        when(invoice.getServiceJobId()).thenReturn(10);
        when(invoice.getCustomerId()).thenReturn(20L);
        when(invoice.getVehicleId()).thenReturn(30L);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.PAID);
        when(invoice.getInvoiceNo()).thenReturn("INV-42");
        when(invoice.getTotalAmount()).thenReturn(BigDecimal.ZERO);
        when(invoices.findActiveByJobForUpdate(10, InvoiceStatus.CANCELLED))
                .thenReturn(List.of(invoice));

        assertEquals(false, service.hasFullyPaidInvoiceForJob(10L));
        verifyNoInteractions(payments);
    }

    @Test
    void recordsPartialPayment() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = service(invoices, payments);

        Invoice invoice = mock(Invoice.class);
        when(invoice.getId()).thenReturn(10L);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.ISSUED);
        when(invoice.getTotalAmount()).thenReturn(new BigDecimal("100.00"));
        when(invoices.findByIdForUpdate(10L))
                .thenReturn(Optional.of(invoice));
        when(payments.sumAmountByInvoiceId(10L))
                .thenReturn(new BigDecimal("40.00"));

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setAmount(new BigDecimal("25.00"));
        request.setPaymentMethod(PaymentMethod.CASH);

        Payment saved = mock(Payment.class);
        when(saved.getId()).thenReturn(1L);
        when(saved.getInvoice()).thenReturn(invoice);
        when(saved.getAmount()).thenReturn(request.getAmount());
        when(saved.getPaymentMethod()).thenReturn(PaymentMethod.CASH);
        when(payments.save(any(Payment.class))).thenReturn(saved);

        PaymentResponse response = service.recordPayment(10L, request);

        assertEquals(1L, response.getId());
        assertEquals(new BigDecimal("25.00"), response.getAmount());
        verify(invoice, never()).markPaid();
        verify(payments).save(any(Payment.class));
    }

    @Test
    void marksInvoicePaidWhenPaymentClosesBalance() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = service(invoices, payments);

        Invoice invoice = mock(Invoice.class);
        when(invoice.getId()).thenReturn(10L);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.ISSUED);
        when(invoice.getTotalAmount()).thenReturn(new BigDecimal("100.00"));
        when(invoices.findByIdForUpdate(10L))
                .thenReturn(Optional.of(invoice));
        when(payments.sumAmountByInvoiceId(10L))
                .thenReturn(new BigDecimal("40.00"));

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setAmount(new BigDecimal("60.00"));
        request.setPaymentMethod(PaymentMethod.CARD);

        Payment saved = mock(Payment.class);
        when(saved.getId()).thenReturn(2L);
        when(saved.getInvoice()).thenReturn(invoice);
        when(saved.getAmount()).thenReturn(request.getAmount());
        when(saved.getPaymentMethod()).thenReturn(PaymentMethod.CARD);
        when(payments.save(any(Payment.class))).thenReturn(saved);

        service.recordPayment(10L, request);

        verify(invoice).markPaid();
    }

    @Test
    void rejectsOverpayment() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = service(invoices, payments);

        Invoice invoice = mock(Invoice.class);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.ISSUED);
        when(invoice.getTotalAmount()).thenReturn(new BigDecimal("100.00"));
        when(invoices.findByIdForUpdate(10L))
                .thenReturn(Optional.of(invoice));
        when(payments.sumAmountByInvoiceId(10L))
                .thenReturn(new BigDecimal("90.00"));

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setAmount(new BigDecimal("20.00"));
        request.setPaymentMethod(PaymentMethod.BANK_TRANSFER);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.recordPayment(10L, request)
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(payments, never()).save(any(Payment.class));
    }

    @Test
    void returnsPaymentsForInvoice() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = service(invoices, payments);

        when(invoices.existsById(10L)).thenReturn(true);

        Payment payment = mock(Payment.class);
        when(payment.getId()).thenReturn(1L);
        when(payment.getInvoice()).thenReturn(mock(Invoice.class));
        when(payment.getAmount()).thenReturn(new BigDecimal("25.00"));
        when(payment.getPaymentMethod()).thenReturn(PaymentMethod.CASH);

        when(payments.findByInvoice_IdOrderByPaymentDateAscIdAsc(10L))
                .thenReturn(List.of(payment));

        List<PaymentResponse> result = service.getPayments(10L);

        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getId());
        assertEquals(new BigDecimal("25.00"), result.get(0).getAmount());
    }

    @Test
    void rejectsPaymentForUnknownInvoice() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = service(invoices, payments);

        when(invoices.findByIdForUpdate(10L))
                .thenReturn(Optional.empty());

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setAmount(new BigDecimal("25.00"));
        request.setPaymentMethod(PaymentMethod.CASH);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.recordPayment(10L, request)
        );

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        verify(payments, never()).save(any(Payment.class));
    }

    @Test
    void rejectsPaymentForCancelledInvoice() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = service(invoices, payments);

        Invoice invoice = mock(Invoice.class);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.CANCELLED);
        when(invoices.findByIdForUpdate(10L))
                .thenReturn(Optional.of(invoice));

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setAmount(new BigDecimal("25.00"));
        request.setPaymentMethod(PaymentMethod.CASH);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.recordPayment(10L, request)
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(payments, never()).save(any(Payment.class));
    }

    @Test
    void rejectsPaymentForDraftInvoice() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = service(invoices, payments);

        Invoice invoice = mock(Invoice.class);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.DRAFT);
        when(invoices.findByIdForUpdate(10L))
                .thenReturn(Optional.of(invoice));

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setAmount(new BigDecimal("25.00"));
        request.setPaymentMethod(PaymentMethod.CASH);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.recordPayment(10L, request)
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(payments, never()).save(any(Payment.class));
    }

    @Test
    void rejectsZeroPayment() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = service(invoices, payments);

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setAmount(BigDecimal.ZERO);
        request.setPaymentMethod(PaymentMethod.CASH);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.recordPayment(10L, request)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verifyNoInteractions(invoices, payments);
    }

    @Test
    void returnsPartialPaymentSummary() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = service(invoices, payments);

        Invoice invoice = mock(Invoice.class);
        when(invoice.getId()).thenReturn(10L);
        when(invoice.getTotalAmount()).thenReturn(new BigDecimal("100.00"));
        when(invoice.getStatus()).thenReturn(InvoiceStatus.ISSUED);

        when(invoices.findByIdForUpdate(10L))
                .thenReturn(Optional.of(invoice));
        when(payments.sumAmountByInvoiceId(10L))
                .thenReturn(new BigDecimal("40.00"));

        PaymentSummaryResponse response =
                service.getPaymentSummary(10L);

        assertEquals(10L, response.getInvoiceId());
        assertEquals(
                new BigDecimal("100.00"),
                response.getInvoiceTotal()
        );
        assertEquals(
                new BigDecimal("40.00"),
                response.getPaidAmount()
        );
        assertEquals(
                new BigDecimal("60.00"),
                response.getOutstandingBalance()
        );
        assertEquals(InvoiceStatus.ISSUED, response.getInvoiceStatus());

        verify(invoices).findByIdForUpdate(10L);
    }

    @Test
    void rejectsDuplicatePaymentReference() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = service(invoices, payments);

        Invoice invoice = mock(Invoice.class);
        when(invoice.getId()).thenReturn(10L);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.ISSUED);
        when(invoice.getTotalAmount()).thenReturn(new BigDecimal("100.00"));

        when(invoices.findByIdForUpdate(10L))
                .thenReturn(Optional.of(invoice));
        when(payments.existsByInvoice_IdAndReferenceNo(
                10L,
                "PAY-001"
        )).thenReturn(true);

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setAmount(new BigDecimal("25.00"));
        request.setPaymentMethod(PaymentMethod.CASH);
        request.setReferenceNo("PAY-001");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.recordPayment(10L, request)
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(payments, never()).save(any(Payment.class));
    }
}
