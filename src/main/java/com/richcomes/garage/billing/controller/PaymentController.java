package com.richcomes.garage.billing.controller;

import com.richcomes.garage.billing.dto.PaymentCreateRequest;
import com.richcomes.garage.billing.dto.PaymentResponse;
import com.richcomes.garage.billing.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import com.richcomes.garage.billing.dto.PaymentSummaryResponse;

@RestController
@RequestMapping("/api/v1/billing/invoices")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/{invoiceId}/payments")
    public ResponseEntity<PaymentResponse> recordPayment(
            @PathVariable Long invoiceId,
            @Valid @RequestBody PaymentCreateRequest request,
            @org.springframework.web.bind.annotation.RequestHeader("Idempotency-Key") String key
    ) {
        return ResponseEntity.ok(
                paymentService.recordAuthenticatedPayment(invoiceId, request, key)
        );
    }

    @GetMapping("/{invoiceId}/payments")
    public ResponseEntity<List<PaymentResponse>> getPayments(
            @PathVariable Long invoiceId
    ) {
        return ResponseEntity.ok(
                paymentService.getPayments(invoiceId)
        );
    }

    @GetMapping("/{invoiceId}/payments/summary")
    public ResponseEntity<PaymentSummaryResponse> getPaymentSummary(
            @PathVariable Long invoiceId
    ) {
        return ResponseEntity.ok(
                paymentService.getPaymentSummary(invoiceId)
        );
    }
}