package com.richcomes.garage.billing.dto;

import com.richcomes.garage.billing.enums.InvoiceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class InvoiceCreateRequest {

    // Optional for billing-created invoices. The legacy job draft endpoint still
    // accepts the service job ID separately.
    private Long serviceJobId;
    @NotNull(message = "Invoice type is required")
    private InvoiceType invoiceType = InvoiceType.VAT;
    @Positive(message = "Customer ID must be positive")
    private Long customerId;
    @Positive(message = "Vehicle ID must be positive")
    private Long vehicleId;
    private LocalDate invoiceDate;
    @PositiveOrZero(message = "Invoice discount cannot be negative")
    private BigDecimal discountAmount = BigDecimal.ZERO;
    @Size(max = 200, message = "Invoice cannot contain more than 200 items")
    @Valid
    private List<InvoiceItemRequest> items;

    public InvoiceCreateRequest() {
    }

    public Long getServiceJobId() {
        return serviceJobId;
    }

    public void setServiceJobId(Long serviceJobId) {
        this.serviceJobId = serviceJobId;
    }

    public InvoiceType getInvoiceType() { return invoiceType; }
    public void setInvoiceType(InvoiceType invoiceType) { this.invoiceType = invoiceType; }
    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }
    public Long getVehicleId() { return vehicleId; }
    public void setVehicleId(Long vehicleId) { this.vehicleId = vehicleId; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public void setInvoiceDate(LocalDate invoiceDate) { this.invoiceDate = invoiceDate; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
    public List<InvoiceItemRequest> getItems() { return items; }
    public void setItems(List<InvoiceItemRequest> items) { this.items = items; }
}
