package com.richcomes.garage.billing.dto;

import java.math.BigDecimal;

public class InvoiceCalculationResponse {

    private BigDecimal subtotal;
    private BigDecimal grossTotal;
    private BigDecimal discountAmount;
    private BigDecimal vatRate;
    private BigDecimal vatAmount;
    private BigDecimal totalAmount;

    public InvoiceCalculationResponse() {
    }

    public InvoiceCalculationResponse(BigDecimal subtotal) {
        this.subtotal = subtotal;
        this.grossTotal = subtotal;
        this.discountAmount = BigDecimal.ZERO;
        this.vatRate = BigDecimal.ZERO;
        this.vatAmount = BigDecimal.ZERO;
        this.totalAmount = subtotal;
    }

    public InvoiceCalculationResponse(BigDecimal grossTotal, BigDecimal discountAmount,
            BigDecimal subtotal, BigDecimal vatRate, BigDecimal vatAmount, BigDecimal totalAmount) {
        this.subtotal = subtotal;
        this.grossTotal = grossTotal;
        this.discountAmount = discountAmount;
        this.vatRate = vatRate;
        this.vatAmount = vatAmount;
        this.totalAmount = totalAmount;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public void setSubtotal(BigDecimal subtotal) {
        this.subtotal = subtotal;
    }

    public BigDecimal getGrossTotal() { return grossTotal; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public BigDecimal getVatRate() { return vatRate; }
    public BigDecimal getVatAmount() { return vatAmount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
}
