package com.richcomes.garage.billing.dto;

import com.richcomes.garage.billing.enums.InvoiceItemType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public class InvoiceItemRequest {

    @NotNull(message = "Item type is required")
    private InvoiceItemType itemType;

    @Positive(message = "Item reference ID must be positive")
    private Long itemReferenceId;

    @Size(max = 60, message = "Item code cannot exceed 60 characters")
    private String itemCode;

    @Size(max = 255, message = "Description cannot exceed 255 characters")
    private String description;

    @NotNull(message = "Quantity is required")
    @Positive(message = "Quantity must be greater than zero")
    private BigDecimal quantity;

    @PositiveOrZero(message = "Unit price cannot be negative")
    private BigDecimal unitPrice;

    @jakarta.validation.constraints.NotNull(message = "Discount amount is required")
    @PositiveOrZero(message = "Discount amount cannot be negative")
    private BigDecimal discountAmount = BigDecimal.ZERO;

    public InvoiceItemRequest() {
    }

    public InvoiceItemType getItemType() {
        return itemType;
    }

    public void setItemType(InvoiceItemType itemType) {
        this.itemType = itemType;
    }

    public Long getItemReferenceId() {
        return itemReferenceId;
    }

    public void setItemReferenceId(Long itemReferenceId) {
        this.itemReferenceId = itemReferenceId;
    }

    public String getItemCode() { return itemCode; }
    public void setItemCode(String itemCode) { this.itemCode = itemCode; }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public void setQuantity(BigDecimal quantity) {
        this.quantity = quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public void setUnitPrice(BigDecimal unitPrice) {
        this.unitPrice = unitPrice;
    }

    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
}
