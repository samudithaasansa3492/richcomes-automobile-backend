package com.richcomes.garage.billing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record DirectInvoice(
        @NotNull UUID requestId,
        @NotNull @Positive Long customerId,
        @Positive Long vehicleId,
        @Positive Long storeId,
        @NotNull @Pattern(regexp = "NORMAL|VAT|QT|QNT") String invoiceType,
        @NotEmpty @Size(max = 150) List<@NotNull @Valid Line> items,
        boolean issue) {
    public record Line(
            @NotNull @Pattern(regexp = "PART|LABOUR") String itemType,
            @Positive @NotNull Long referenceId,
            @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal quantity,
            @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal discount,
            @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal unitPrice) {}
}
