package com.richcomes.garage.history.dto;

import java.time.LocalDate;

public record CustomerServiceHistoryResponse(
        Long id,
        LocalDate serviceDate,
        String summary,
        LocalDate nextServiceDate) {
}