package com.richcomes.garage.billing.controller;

import com.richcomes.garage.billing.dto.CashLedgerEntryResponse;
import com.richcomes.garage.billing.dto.CashLedgerSummaryResponse;
import com.richcomes.garage.billing.service.CashLedgerService;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/billing/cash-ledger")
public class CashLedgerController {
    private final CashLedgerService service;

    public CashLedgerController(CashLedgerService service) { this.service = service; }

    @GetMapping("/summary")
    public ResponseEntity<CashLedgerSummaryResponse> summary() {
        return ResponseEntity.ok(service.summary());
    }

    @GetMapping
    public ResponseEntity<Page<CashLedgerEntryResponse>> search(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(service.search(search, customerId, from, to, page, size));
    }
}
