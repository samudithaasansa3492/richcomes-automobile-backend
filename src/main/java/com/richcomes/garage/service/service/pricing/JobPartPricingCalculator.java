
package com.richcomes.garage.service.service.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class JobPartPricingCalculator {

    private static final BigDecimal MAX_QUANTITY =
            new BigDecimal("99999999999.999");

    private static final BigDecimal MAX_SELLING_PRICE =
            new BigDecimal("9999999999.99");

    private static final BigDecimal MAX_LINE_TOTAL =
            new BigDecimal("99999999999999999.99");

    private JobPartPricingCalculator() {
    }

    public record PricingResult(
            BigDecimal unitPrice,
            BigDecimal totalAmount
    ) {
    }

    public static PricingResult calculate(
            BigDecimal quantity,
            BigDecimal sellingPrice
    ) {

        validateQuantity(quantity);
        validateSellingPrice(sellingPrice);

        BigDecimal acceptedPrice =
                sellingPrice.setScale(
                        2,
                        RoundingMode.UNNECESSARY
                );

        BigDecimal totalAmount =
                quantity.multiply(acceptedPrice)
                        .setScale(
                                2,
                                RoundingMode.HALF_UP
                        );

        if (totalAmount.compareTo(MAX_LINE_TOTAL) > 0) {
            throw new IllegalArgumentException(
                    "Part total amount exceeds the supported monetary limit"
            );
        }

        return new PricingResult(
                acceptedPrice,
                totalAmount
        );
    }

    private static void validateQuantity(
            BigDecimal quantity
    ) {

        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Part quantity must be greater than zero"
            );
        }

        if (quantity.compareTo(MAX_QUANTITY) > 0) {
            throw new IllegalArgumentException(
                    "Part quantity exceeds the supported limit"
            );
        }

        if (quantity.stripTrailingZeros().scale() > 3) {
            throw new IllegalArgumentException(
                    "Part quantity supports up to 3 decimal places"
            );
        }
    }

    private static void validateSellingPrice(
            BigDecimal sellingPrice
    ) {

        if (sellingPrice == null) {
            throw new IllegalArgumentException(
                    "Stock item selling price is required"
            );
        }

        if (sellingPrice.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Stock item selling price must be greater than zero"
            );
        }

        if (sellingPrice.compareTo(MAX_SELLING_PRICE) > 0) {
            throw new IllegalArgumentException(
                    "Stock item selling price exceeds the supported limit"
            );
        }

        if (sellingPrice.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException(
                    "Stock item selling price supports up to 2 decimal places"
            );
        }
    }
}
