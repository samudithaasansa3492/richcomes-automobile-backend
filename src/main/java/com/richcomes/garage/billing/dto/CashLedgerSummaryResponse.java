package com.richcomes.garage.billing.dto;

import java.math.BigDecimal;

public record CashLedgerSummaryResponse(BigDecimal receivedToday, BigDecimal totalReceived) {}
