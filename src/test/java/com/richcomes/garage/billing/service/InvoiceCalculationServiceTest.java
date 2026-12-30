package com.richcomes.garage.billing.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.richcomes.garage.billing.dto.InvoiceItemRequest;
import com.richcomes.garage.billing.enums.InvoiceType;
import java.util.List;

class InvoiceCalculationServiceTest {

    private final InvoiceCalculationService service =
            new InvoiceCalculationService();

    @Test
    void calculatesFractionalQuantityCorrectly() {
        BigDecimal result = service.calculateLineAmount(
                new BigDecimal("2.5"),
                new BigDecimal("1000.00")
        );

        assertEquals(0, new BigDecimal("2500.00").compareTo(result));
    }

    @Test
    void allowsZeroPrice() {
        BigDecimal result = service.calculateLineAmount(
                BigDecimal.ONE,
                BigDecimal.ZERO
        );

        assertEquals(0, BigDecimal.ZERO.compareTo(result));
    }

    @Test
    void rejectsInvalidQuantities() {
        assertThrows(IllegalArgumentException.class,
                () -> service.calculateLineAmount(null, BigDecimal.ONE));

        assertThrows(IllegalArgumentException.class,
                () -> service.calculateLineAmount(
                        BigDecimal.ZERO, BigDecimal.ONE));

        assertThrows(IllegalArgumentException.class,
                () -> service.calculateLineAmount(
                        new BigDecimal("-1"), BigDecimal.ONE));
    }

    @Test
    void rejectsInvalidPrices() {
        assertThrows(IllegalArgumentException.class,
                () -> service.calculateLineAmount(BigDecimal.ONE, null));

        assertThrows(IllegalArgumentException.class,
                () -> service.calculateLineAmount(
                        BigDecimal.ONE, new BigDecimal("-1")));
    }

    @Test
    void calculatesSubtotalForMultipleItems() {
        InvoiceItemRequest labour = new InvoiceItemRequest();
        labour.setQuantity(new BigDecimal("1"));
        labour.setUnitPrice(new BigDecimal("1500.00"));

        InvoiceItemRequest oil = new InvoiceItemRequest();
        oil.setQuantity(new BigDecimal("2.5"));
        oil.setUnitPrice(new BigDecimal("2000.00"));

        BigDecimal result = service.calculateSubtotal(
                List.of(labour, oil)
        );

        assertEquals(0, new BigDecimal("6500.00").compareTo(result));
    }

    @Test
    void roundsEachLineHalfUpBeforeSumming() {
        InvoiceItemRequest first = new InvoiceItemRequest();
        first.setQuantity(new BigDecimal("0.5"));
        first.setUnitPrice(new BigDecimal("0.01"));

        InvoiceItemRequest second = new InvoiceItemRequest();
        second.setQuantity(new BigDecimal("0.5"));
        second.setUnitPrice(new BigDecimal("0.01"));

        assertEquals(
                0,
                new BigDecimal("0.02").compareTo(
                        service.calculateSubtotal(List.of(first, second))
                )
        );
    }

    @Test
    void rejectsExcessPricePrecision() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.calculateLineAmount(
                        BigDecimal.ONE,
                        new BigDecimal("1.001")
                )
        );
    }

    @Test
    void rejectsLineAmountOverflow() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.calculateLineAmount(
                        new BigDecimal("2"),
                        new BigDecimal("99999999999999999.99")
                )
        );
    }

    @Test
    void calculatesVatAndNonVatInvoiceTotalsAfterDiscounts() {
        InvoiceItemRequest line = new InvoiceItemRequest();
        line.setQuantity(BigDecimal.ONE);
        line.setUnitPrice(new BigDecimal("10000.00"));
        line.setDiscountAmount(new BigDecimal("500.00"));

        var vat = service.calculateTotals(InvoiceType.VAT, List.of(line),
                new BigDecimal("500.00"));
        var normal = service.calculateTotals(InvoiceType.NORMAL, List.of(line),
                new BigDecimal("500.00"));

        assertEquals(new BigDecimal("10000.00"), vat.grossTotal());
        assertEquals(new BigDecimal("1000.00"), vat.discountAmount());
        assertEquals(new BigDecimal("9000.00"), vat.subtotal());
        assertEquals(new BigDecimal("0.18"), vat.vatRate());
        assertEquals(new BigDecimal("1620.00"), vat.vatAmount());
        assertEquals(new BigDecimal("10620.00"), vat.totalAmount());
        assertEquals(BigDecimal.ZERO, normal.vatRate());
        assertEquals(BigDecimal.ZERO.setScale(2), normal.vatAmount());
        assertEquals(new BigDecimal("9000.00"), normal.totalAmount());
    }

    @Test
    void rejectsInvoiceDiscountGreaterThanGrossTotal() {
        InvoiceItemRequest line = new InvoiceItemRequest();
        line.setQuantity(BigDecimal.ONE);
        line.setUnitPrice(new BigDecimal("100.00"));

        assertThrows(IllegalArgumentException.class,
                () -> service.calculateTotals(InvoiceType.NORMAL, List.of(line),
                        new BigDecimal("100.01")));
    }
}
