
package com.richcomes.garage.service.service.pricing;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class JobPartPricingCalculatorTest {

    @Test
    void calculatesWholeQuantity() {

        var result = JobPartPricingCalculator.calculate(
                new BigDecimal("2"),
                new BigDecimal("1500.00")
        );

        assertEquals(
                new BigDecimal("1500.00"),
                result.unitPrice()
        );

        assertEquals(
                new BigDecimal("3000.00"),
                result.totalAmount()
        );
    }

    @Test
    void calculatesFractionalQuantity() {

        var result = JobPartPricingCalculator.calculate(
                new BigDecimal("2.375"),
                new BigDecimal("1250.50")
        );

        assertEquals(
                new BigDecimal("2969.94"),
                result.totalAmount()
        );
    }

    @Test
    void roundsHalfUpAtBoundary() {

        var result = JobPartPricingCalculator.calculate(
                new BigDecimal("0.005"),
                new BigDecimal("1.00")
        );

        assertEquals(
                new BigDecimal("0.01"),
                result.totalAmount()
        );
    }

    @Test
    void roundsDownBelowHalfBoundary() {

        var result = JobPartPricingCalculator.calculate(
                new BigDecimal("0.004"),
                new BigDecimal("1.00")
        );

        assertEquals(
                new BigDecimal("0.00"),
                result.totalAmount()
        );
    }

    @Test
    void normalizesAcceptedPriceScale() {

        var result = JobPartPricingCalculator.calculate(
                new BigDecimal("2.000"),
                new BigDecimal("1500.000")
        );

        assertEquals(
                new BigDecimal("1500.00"),
                result.unitPrice()
        );
    }

    @Test
    void rejectsNullQuantity() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        null,
                        new BigDecimal("100.00")
                )
        );
    }

    @Test
    void rejectsZeroQuantity() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        BigDecimal.ZERO,
                        new BigDecimal("100.00")
                )
        );
    }

    @Test
    void rejectsNegativeQuantity() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        new BigDecimal("-1"),
                        new BigDecimal("100.00")
                )
        );
    }

    @Test
    void rejectsExcessQuantityPrecision() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        new BigDecimal("1.1234"),
                        new BigDecimal("100.00")
                )
        );
    }

    @Test
    void rejectsQuantityOverflow() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        new BigDecimal("100000000000.000"),
                        new BigDecimal("100.00")
                )
        );
    }

    @Test
    void rejectsNullSellingPrice() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        BigDecimal.ONE,
                        null
                )
        );
    }

    @Test
    void rejectsNegativeSellingPrice() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        BigDecimal.ONE,
                        new BigDecimal("-100.00")
                )
        );
    }

    @Test
    void rejectsExcessPricePrecision() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        BigDecimal.ONE,
                        new BigDecimal("100.001")
                )
        );
    }

    @Test
    void rejectsSellingPriceOverflow() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        BigDecimal.ONE,
                        new BigDecimal("10000000000.00")
                )
        );
    }

    @Test
    void rejectsLineTotalOverflow() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        new BigDecimal("99999999999.999"),
                        new BigDecimal("9999999999.99")
                )
        );
    }

    @Test
    void acceptsMaximumSupportedSellingPrice() {

        var result = JobPartPricingCalculator.calculate(
                BigDecimal.ONE,
                new BigDecimal("9999999999.99")
        );

        assertEquals(
                new BigDecimal("9999999999.99"),
                result.totalAmount()
        );
    }
    @Test
    void rejectsZeroSellingPrice() {

        assertThrows(
                IllegalArgumentException.class,
                () -> JobPartPricingCalculator.calculate(
                        BigDecimal.ONE,
                        BigDecimal.ZERO
                )
        );
    }
}
