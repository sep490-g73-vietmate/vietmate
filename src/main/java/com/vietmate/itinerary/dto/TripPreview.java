package com.vietmate.itinerary.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * What a person who received an invitation sees about the trip before answering (UC020, SCR-18):
 * budget range per person and a short day-by-day itinerary ("Ngày 1: Hồ Xuân Hương, Chợ Đà Lạt").
 */
public record TripPreview(BigDecimal budgetMin, BigDecimal budgetMax, List<String> dayLines) {
}
