package com.richcomes.garage.billing.dto;

import java.math.BigDecimal;

public record BillingDashboardSummaryResponse(long draftInvoices, BigDecimal outstandingBalance,
        long settledInvoices, BigDecimal receivedToday) {}
