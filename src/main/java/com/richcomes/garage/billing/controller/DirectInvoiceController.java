package com.richcomes.garage.billing.controller;

import com.richcomes.garage.auth.security.AccountPrincipal;
import com.richcomes.garage.billing.dto.DirectInvoice;
import com.richcomes.garage.billing.dto.InvoiceResponse;
import com.richcomes.garage.billing.service.DirectInvoiceService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/billing/invoices/direct")
public class DirectInvoiceController {
    private final DirectInvoiceService invoices;
    public DirectInvoiceController(DirectInvoiceService invoices) { this.invoices=invoices; }

    @PostMapping
    public InvoiceResponse create(@Valid @RequestBody DirectInvoice input,@AuthenticationPrincipal AccountPrincipal actor) {
        return invoices.save(null,input,actor);
    }

    @PutMapping("/{id}")
    public InvoiceResponse edit(@PathVariable Long id, @Valid @RequestBody DirectInvoice input,
                                @AuthenticationPrincipal AccountPrincipal actor) {
        return invoices.save(id,input,actor);
    }
}
