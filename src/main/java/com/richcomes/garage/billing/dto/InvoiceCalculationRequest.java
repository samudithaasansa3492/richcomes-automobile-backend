package com.richcomes.garage.billing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import com.richcomes.garage.billing.enums.InvoiceType;

import java.util.List;
import java.math.BigDecimal;
import jakarta.validation.constraints.PositiveOrZero;

public class InvoiceCalculationRequest {

    @NotEmpty(message = "Invoice must contain at least one item")
    @Valid
    private List<
            @NotNull(message = "Invoice item cannot be null")
                    InvoiceItemRequest> items;
    private InvoiceType invoiceType = InvoiceType.VAT;
    @PositiveOrZero(message = "Invoice discount cannot be negative")
    private BigDecimal discountAmount = BigDecimal.ZERO;

    public InvoiceCalculationRequest() {
    }

    public List<InvoiceItemRequest> getItems() {
        return items;
    }

    public void setItems(List<InvoiceItemRequest> items) {
        this.items = items;
    }

    public InvoiceType getInvoiceType() { return invoiceType; }
    public void setInvoiceType(InvoiceType invoiceType) { this.invoiceType = invoiceType; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
}
