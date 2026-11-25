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
        return "ADJUST_TIME".equalsIgnoreCase(actionType) || "SHORTEN_DURATION".equalsIgnoreCase(actionType);
    }

    public boolean isRemoveActivity() {
        return "REMOVE_ACTIVITY".equalsIgnoreCase(actionType);
    }

    public boolean isMoveNextDay() {
        return "MOVE_NEXT_DAY".equalsIgnoreCase(actionType);
    }

    public String title() {
        String name = currentPlaceName != null ? currentPlaceName : "hoạt động";
        if (isReplacePlace()) {
            return (currentPlaceName != null ? "Thay \"" + currentPlaceName + "\" bằng: " : "Đổi sang: ")
                    + (suggestedPlaceName != null ? suggestedPlaceName : "");
        }
        if ("SHORTEN_DURATION".equalsIgnoreCase(actionType)) {
            return "Rút ngắn thời lượng \"" + name + "\" còn " + suggestedStartTime + " – " + suggestedEndTime;
        }
        if (isAdjustTime()) {
            return "Đổi giờ \"" + name + "\" sang " + suggestedStartTime + " – " + suggestedEndTime;
        }
        if (isMoveNextDay()) {
            return "Chuyển \"" + name + "\" sang ngày tiếp theo (" + suggestedStartTime + " – " + suggestedEndTime + ")";
        }
        if (isRemoveActivity()) {
            return "Bỏ hoạt động \"" + name + "\" khỏi Ngày " + (dayNumber != null ? dayNumber : "");
        }
        return "Điều chỉnh chi phí \"" + name + "\"";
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
