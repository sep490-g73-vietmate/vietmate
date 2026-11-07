package com.vietmate.ai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * One AI fix suggestion or alternative place (UC044, UC045, GBR-19).
 * Includes name, rating, distance from the previous stop, estimated cost, and the AI's reason.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FixSuggestion(
        String id,
        Long activityId,
        Integer dayNumber,
        String currentPlaceName,
        String issueRule,
        String actionType,
        String suggestedPlaceId,
        String suggestedPlaceName,
        String suggestedAddress,
        Double latitude,
        Double longitude,
        Double rating,
        Double distanceKmFromPrev,
        String suggestedStartTime,
        String suggestedEndTime,
        BigDecimal suggestedCost,
        String reason
) {

    public boolean isReplacePlace() {
        return "REPLACE_PLACE".equalsIgnoreCase(actionType);
    }

    public boolean isAdjustTime() {
        return "ADJUST_TIME".equalsIgnoreCase(actionType);
    }

    public String title() {
        if (isReplacePlace()) {
            return (currentPlaceName != null ? "Thay \"" + currentPlaceName + "\" bằng: " : "Đổi sang: ")
                    + (suggestedPlaceName != null ? suggestedPlaceName : "");
        }
        if (isAdjustTime()) {
            return "Đổi giờ \"" + (currentPlaceName != null ? currentPlaceName : "hoạt động")
                    + "\" sang " + suggestedStartTime + " – " + suggestedEndTime;
        }
        return "Điều chỉnh chi phí \"" + (currentPlaceName != null ? currentPlaceName : "hoạt động") + "\"";
    }

    public String distanceText() {
        return formattedDistance();
    }

    public BigDecimal newEstimatedCost() {
        return suggestedCost;
    }

    public String newStartTime() {
        return suggestedStartTime;
    }

    public String newEndTime() {
        return suggestedEndTime;
    }

    public String newAddress() {
        return suggestedAddress;
    }

    public String formattedDistance() {
        if (distanceKmFromPrev == null || distanceKmFromPrev <= 0) {
            return null;
        }
        return String.format(Locale.forLanguageTag("vi-VN"), "%.1f km từ điểm trước", distanceKmFromPrev);
    }

    public String formattedRating() {
        if (rating == null || rating <= 0) {
            return null;
        }
        return String.format(Locale.ROOT, "★ %.1f", rating);
    }
}
