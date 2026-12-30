package com.richcomes.garage.billing.dto;

import com.richcomes.garage.billing.enums.InvoiceItemType;
import java.math.BigDecimal;

public final class BillingCatalogueResponses {
    private BillingCatalogueResponses() {}

    public record CustomerOption(Long id, String name, String customerType,
                                 String address, String mobile, String city) {}

    public record VehicleOption(Long id, Long customerId, String vehicleNumber,
                                String model, String engineNumber, String chassisNumber) {}

    public record ItemOption(Long id, InvoiceItemType itemType, String code,
                             String description, BigDecimal unitPrice) {}
}
