package com.richcomes.garage.billing.dto;

import com.richcomes.garage.billing.enums.InvoiceType;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SettlementInvoiceResponse(Long id, String invoiceNo, InvoiceType invoiceType,
        Long customerId, String customerName, LocalDateTime invoiceDate,
        BigDecimal invoiceTotal, BigDecimal paidAmount, BigDecimal outstandingBalance) {}
