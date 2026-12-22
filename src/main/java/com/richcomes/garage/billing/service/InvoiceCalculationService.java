package com.richcomes.garage.billing.service;

import com.richcomes.garage.billing.dto.InvoiceItemRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
public class InvoiceCalculationService {

    private static final int MONEY_SCALE = 2;
    private static final int MAX_WHOLE_DIGITS = 17; // NUMERIC(19, 2)

    public BigDecimal calculateLineAmount(
            BigDecimal quantity,
            BigDecimal unitPrice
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

        BigDecimal amount = quantity.multiply(unitPrice)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        requireMoneyRange(amount);
        return amount;
    }

    public BigDecimal calculateSubtotal(List<InvoiceItemRequest> items) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException(
                    "Invoice must contain at least one item"
            );
        }

        BigDecimal subtotal = BigDecimal.ZERO.setScale(MONEY_SCALE);

        for (InvoiceItemRequest item : items) {
            if (item == null) {
                throw new IllegalArgumentException(
                        "Invoice item cannot be null"
                );
            }

            subtotal = subtotal.add(calculateLineAmount(
                    item.getQuantity(),
                    item.getUnitPrice()
            ));
            requireMoneyRange(subtotal);
        }

        return subtotal;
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