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
import org.springframework.web.bind.annotation.RequestParam;
import java.time.LocalDate;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;

import java.util.List;

import com.richcomes.garage.billing.dto.PaymentSummaryResponse;

@RestController
@RequestMapping("/api/v1/billing")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/invoices/{invoiceId}/payments")
    public ResponseEntity<PaymentResponse> recordPayment(
            @PathVariable Long invoiceId,
            @Valid @RequestBody PaymentCreateRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                paymentService.recordPayment(invoiceId, request,
                        authentication == null ? null : authentication.getName())
        );
    }

    /** Compatibility entry point retained for existing direct controller tests. */
    public ResponseEntity<PaymentResponse> recordPayment(
            Long invoiceId, PaymentCreateRequest request) {
        return ResponseEntity.ok(paymentService.recordPayment(invoiceId, request));
    }

    @GetMapping("/invoices/{invoiceId}/payments")
    public ResponseEntity<List<PaymentResponse>> getPayments(
            @PathVariable Long invoiceId
    ) {
        return ResponseEntity.ok(
                paymentService.getPayments(invoiceId)
        );
    }

    @GetMapping("/invoices/{invoiceId}/payments/summary")
    public ResponseEntity<PaymentSummaryResponse> getPaymentSummary(
            @PathVariable Long invoiceId
    ) {
        return ResponseEntity.ok(
                paymentService.getPaymentSummary(invoiceId)
        );
    }

    @GetMapping("/payments")
    public ResponseEntity<Page<PaymentResponse>> searchPayments(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) Long invoiceId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(paymentService.searchPayments(search, customerId,
                invoiceId, from, to, page, size));
    }

    @GetMapping("/settlements")
    public ResponseEntity<Page<com.richcomes.garage.billing.dto.SettlementInvoiceResponse>>
    searchOutstandingInvoices(@RequestParam(required = false) String search,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(paymentService.searchOutstandingInvoices(search, customerId,
                from, to, page, size));
    }

    @GetMapping("/settlements/records")
    public ResponseEntity<Page<PaymentResponse>> searchSettlements(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(paymentService.searchPayments(search, customerId,
                null, from, to, page, size));
    }
}
