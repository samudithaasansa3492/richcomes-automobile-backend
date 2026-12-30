package com.richcomes.garage.billing.controller;

import com.richcomes.garage.billing.dto.BillingCatalogueResponses.CustomerOption;
import com.richcomes.garage.billing.dto.BillingCatalogueResponses.ItemOption;
import com.richcomes.garage.billing.dto.BillingCatalogueResponses.VehicleOption;
import com.richcomes.garage.billing.enums.InvoiceItemType;
import com.richcomes.garage.billing.service.BillingCatalogueService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/billing/catalogue")
public class BillingCatalogueController {
    private final BillingCatalogueService catalogue;

    public BillingCatalogueController(BillingCatalogueService catalogue) {
        this.catalogue = catalogue;
    }

    @GetMapping("/customers")
    public List<CustomerOption> customers() { return catalogue.customers(); }

    @GetMapping("/customers/{customerId}/vehicles")
    public List<VehicleOption> vehicles(@PathVariable long customerId) {
        return catalogue.vehicles(customerId);
    }

    @GetMapping("/items")
    public List<ItemOption> items(@RequestParam InvoiceItemType type) {
        return catalogue.items(type);
    }
}
