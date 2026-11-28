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

        when(paymentService.recordPayment(10L, request))
                .thenReturn(response);

        ResponseEntity<PaymentResponse> result =
                controller.recordPayment(10L, request);

        assertEquals(200, result.getStatusCode().value());
        assertEquals(1L, result.getBody().getId());

        verify(paymentService).recordPayment(10L, request);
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
}