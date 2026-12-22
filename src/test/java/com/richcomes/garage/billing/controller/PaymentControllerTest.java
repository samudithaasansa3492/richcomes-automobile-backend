package com.richcomes.garage.billing.controller;

import com.richcomes.garage.billing.dto.PaymentCreateRequest;
import com.richcomes.garage.billing.dto.PaymentResponse;
import com.richcomes.garage.billing.enums.PaymentMethod;
import com.richcomes.garage.billing.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import com.richcomes.garage.billing.dto.PaymentSummaryResponse;
import com.richcomes.garage.billing.enums.InvoiceStatus;
import java.math.BigDecimal;

class PaymentControllerTest {

    @Test
    void recordsPayment() {
        PaymentService paymentService = mock(PaymentService.class);
        PaymentController controller =
                new PaymentController(paymentService);

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setAmount(new BigDecimal("50.00"));
        request.setPaymentMethod(PaymentMethod.CASH);

        PaymentResponse response = new PaymentResponse();
        response.setId(1L);
        response.setInvoiceId(10L);
        response.setAmount(new BigDecimal("50.00"));

        String key = "00000000-0000-0000-0000-000000000001";
        when(paymentService.recordAuthenticatedPayment(10L, request, key))
                .thenReturn(response);

        ResponseEntity<PaymentResponse> result =
                controller.recordPayment(10L, request, key);

        assertEquals(200, result.getStatusCode().value());
        assertEquals(1L, result.getBody().getId());

        verify(paymentService).recordAuthenticatedPayment(10L, request, key);
    }

    @Test
    void returnsInvoicePayments() {
        PaymentService paymentService = mock(PaymentService.class);
        PaymentController controller =
                new PaymentController(paymentService);

        PaymentResponse response = new PaymentResponse();
        response.setId(1L);
        response.setInvoiceId(10L);

        when(paymentService.getPayments(10L))
                .thenReturn(List.of(response));

        ResponseEntity<List<PaymentResponse>> result =
                controller.getPayments(10L);

        assertEquals(200, result.getStatusCode().value());
        assertEquals(1, result.getBody().size());
        assertEquals(1L, result.getBody().get(0).getId());

        verify(paymentService).getPayments(10L);
    }

    @Test
    void returnsPaymentSummary() {
        PaymentService paymentService = mock(PaymentService.class);
        PaymentController controller =
                new PaymentController(paymentService);

        PaymentSummaryResponse summary = new PaymentSummaryResponse();
        summary.setInvoiceId(10L);
        summary.setInvoiceTotal(new BigDecimal("100.00"));
        summary.setPaidAmount(new BigDecimal("40.00"));
        summary.setOutstandingBalance(new BigDecimal("60.00"));
        summary.setInvoiceStatus(InvoiceStatus.ISSUED);

        when(paymentService.getPaymentSummary(10L))
                .thenReturn(summary);

        ResponseEntity<PaymentSummaryResponse> result =
                controller.getPaymentSummary(10L);

        assertEquals(200, result.getStatusCode().value());
        assertEquals(
                new BigDecimal("60.00"),
                result.getBody().getOutstandingBalance()
        );

        verify(paymentService).getPaymentSummary(10L);
    }
}