package com.vietmate.groupplan.dto;

import java.time.LocalDate;

public record SuggestionDayOptionDto(
        Long id,
        int dayNumber,
        LocalDate date,
        String label
) {
}

