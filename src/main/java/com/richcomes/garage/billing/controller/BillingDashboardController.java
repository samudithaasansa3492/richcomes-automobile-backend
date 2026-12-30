package com.richcomes.garage.billing.controller;

import com.richcomes.garage.billing.dto.BillingDashboardSummaryResponse;
import com.richcomes.garage.billing.service.BillingDashboardService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/billing/dashboard")
public class BillingDashboardController {
    private final BillingDashboardService service;

    public BillingDashboardController(BillingDashboardService service) { this.service = service; }

    @GetMapping("/summary")
    public ResponseEntity<BillingDashboardSummaryResponse> summary() {
        return ResponseEntity.ok(service.getSummary());
    }
}
