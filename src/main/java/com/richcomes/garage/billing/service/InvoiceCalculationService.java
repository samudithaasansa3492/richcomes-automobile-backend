package com.richcomes.garage.billing.service;

import com.richcomes.garage.billing.dto.InvoiceItemRequest;
import com.richcomes.garage.billing.enums.InvoiceType;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
public class InvoiceCalculationService {

    public record Totals(BigDecimal grossTotal, BigDecimal discountAmount,
                         BigDecimal subtotal, BigDecimal vatRate,
                         BigDecimal vatAmount, BigDecimal totalAmount) {}

    private static final int MONEY_SCALE = 2;
    private static final int MAX_WHOLE_DIGITS = 17; // NUMERIC(19, 2)

    public BigDecimal calculateLineAmount(
            BigDecimal quantity,
            BigDecimal unitPrice
    ) {
        return calculateLineAmount(quantity, unitPrice, BigDecimal.ZERO);
    }

    public BigDecimal calculateLineAmount(
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal discountAmount
    ) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Quantity must be greater than zero"
            );
        }
        if (unitPrice == null || unitPrice.signum() < 0) {
            throw new IllegalArgumentException(
                    "Unit price cannot be negative"
            );
        }

        requireMoneyRange(unitPrice);
        if (discountAmount == null || discountAmount.signum() < 0) {
            throw new IllegalArgumentException("Discount cannot be negative");
        }
        requireMoneyRange(discountAmount);

        BigDecimal gross = quantity.multiply(unitPrice)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        requireMoneyRange(gross);
        if (discountAmount.compareTo(gross) > 0) {
            throw new IllegalArgumentException("Discount cannot exceed the line amount");
        }
        BigDecimal amount = gross.subtract(discountAmount).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        requireMoneyRange(amount);
        return amount;
    }

    public BigDecimal calculateSubtotal(List<InvoiceItemRequest> items) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException(
                    "Invoice must contain at least one item"
            );
        }

        return calculateTotals(InvoiceType.NORMAL, items).subtotal();
    }

    public Totals calculateTotals(InvoiceType type, List<InvoiceItemRequest> items) {
        return calculateTotals(type, items, BigDecimal.ZERO);
    }

    public Totals calculateTotals(InvoiceType type, List<InvoiceItemRequest> items,
            BigDecimal invoiceDiscount) {
        if (type == null) throw new IllegalArgumentException("Invoice type is required");
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Invoice must contain at least one item");
        }
        if (invoiceDiscount == null || invoiceDiscount.signum() < 0) {
            throw new IllegalArgumentException("Invoice discount cannot be negative");
        }
        requireMoneyRange(invoiceDiscount);

        BigDecimal grossTotal = BigDecimal.ZERO.setScale(MONEY_SCALE);
        BigDecimal lineDiscountTotal = BigDecimal.ZERO.setScale(MONEY_SCALE);

        for (InvoiceItemRequest item : items) {
            if (item == null) {
                throw new IllegalArgumentException(
                        "Invoice item cannot be null"
                );
            }

            BigDecimal discount = item.getDiscountAmount() == null ? BigDecimal.ZERO : item.getDiscountAmount();
            calculateLineAmount(item.getQuantity(), item.getUnitPrice(), discount);
            BigDecimal gross = item.getQuantity().multiply(item.getUnitPrice())
                    .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
            grossTotal = grossTotal.add(gross).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
            lineDiscountTotal = lineDiscountTotal.add(discount).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
            requireMoneyRange(grossTotal);
            requireMoneyRange(lineDiscountTotal);
        }

        BigDecimal discountTotal = lineDiscountTotal.add(invoiceDiscount)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        if (discountTotal.compareTo(grossTotal) > 0) {
            throw new IllegalArgumentException("Total discount cannot exceed invoice gross total");
        }
        BigDecimal subtotal = grossTotal.subtract(discountTotal)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        requireMoneyRange(discountTotal);
        requireMoneyRange(subtotal);

        BigDecimal vatRate = type == InvoiceType.VAT ? new BigDecimal("0.18") : BigDecimal.ZERO;
        BigDecimal vatAmount = subtotal.multiply(vatRate).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal totalAmount = subtotal.add(vatAmount).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        requireMoneyRange(vatAmount);
        requireMoneyRange(totalAmount);
        return new Totals(grossTotal, discountTotal, subtotal, vatRate, vatAmount, totalAmount);
    }

    private void requireMoneyRange(BigDecimal value) {
        BigDecimal normalized = value.stripTrailingZeros();
        int wholeDigits = normalized.precision() - normalized.scale();

        if (normalized.scale() > MONEY_SCALE
                || wholeDigits > MAX_WHOLE_DIGITS) {
            throw new IllegalArgumentException(
                    "Monetary value must fit NUMERIC(19,2)"
            );
        }
    }
}
