package com.richcomes.garage.billing.dto;

import com.richcomes.garage.billing.enums.PaymentMethod;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CashLedgerEntryResponse(Long id, Long paymentId, Long invoiceId,
        String invoiceNo, Long customerId, String customerName, String entryType,
        BigDecimal amount, PaymentMethod paymentMethod, String referenceNo,
        LocalDateTime createdAt, String createdBy, String notes) {}
