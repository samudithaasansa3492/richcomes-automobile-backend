package com.richcomes.garage.billing.service;

import com.richcomes.garage.billing.dto.PaymentCreateRequest;
import com.richcomes.garage.billing.dto.PaymentResponse;
import com.richcomes.garage.billing.entity.Invoice;
import com.richcomes.garage.billing.entity.Payment;
import com.richcomes.garage.billing.enums.InvoiceStatus;
import com.richcomes.garage.billing.enums.PaymentMethod;
import com.richcomes.garage.billing.repository.InvoiceRepository;
import com.richcomes.garage.billing.repository.PaymentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PaymentServiceTest {

    @Test
    void recordsPartialPayment() {
        InvoiceRepository invoices = mock(InvoiceRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentService service = new PaymentService(invoices, payments);

        Invoice invoice = mock(Invoice.class);
        when(invoice.getId()).thenReturn(10L);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.ISSUED);
        when(invoice.getTotalAmount()).thenReturn(new BigDecimal("100.00"));
        when(invoices.findById(10L)).thenReturn(Optional.of(invoice));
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
        PaymentService service = new PaymentService(invoices, payments);

        Invoice invoice = mock(Invoice.class);
        when(invoice.getId()).thenReturn(10L);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.ISSUED);
        when(invoice.getTotalAmount()).thenReturn(new BigDecimal("100.00"));
        when(invoices.findById(10L)).thenReturn(Optional.of(invoice));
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
        PaymentService service = new PaymentService(invoices, payments);

        Invoice invoice = mock(Invoice.class);
        when(invoice.getStatus()).thenReturn(InvoiceStatus.ISSUED);
        when(invoice.getTotalAmount()).thenReturn(new BigDecimal("100.00"));
        when(invoices.findById(10L)).thenReturn(Optional.of(invoice));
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
}
