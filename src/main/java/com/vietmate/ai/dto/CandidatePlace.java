package com.vietmate.ai.dto;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One candidate place passed into the fine-tuned AI itinerary prompt (GBR-04, API-01).
 * Matches {@code candidate_view(p)} in {@code experiments/itinerary-finetune/common.py}.
 */
public record CandidatePlace(
        String placeId,
        String name,
        String typeLabel,
        String placeTypeCode,
        String province,
        String address,
        String description,
        String openHours,
        Double latitude,
        Double longitude,
        BigDecimal ticketPrice,
        BigDecimal rating
) {

    public static final Map<String, String> TYPE_LABELS = Map.ofEntries(
            Map.entry("MUSEUM", "bảo tàng"),
            Map.entry("PARK", "công viên"),
            Map.entry("RELIGIOUS_SITE", "chùa, đền, nhà thờ"),
            Map.entry("HISTORIC_SITE", "di tích lịch sử"),
            Map.entry("BEACH", "biển"),
            Map.entry("NATURE", "thiên nhiên"),
            Map.entry("SPORTS", "thể thao"),
            Map.entry("CULTURE", "văn hóa"),
            Map.entry("TOURIST_AREA", "khu du lịch"),
            Map.entry("ATTRACTION", "điểm tham quan"),
            Map.entry("RESTAURANT", "nhà hàng, quán ăn"),
            Map.entry("FOOD", "nhà hàng, quán ăn"),
            Map.entry("CAFE", "quán cà phê"),
            Map.entry("HOTEL", "khách sạn, lưu trú"),
            Map.entry("MARKET", "chợ, mua sắm")
    );

    public static String toTypeLabel(String placeTypeCode) {
        if (placeTypeCode == null || placeTypeCode.isBlank()) {
            return "điểm tham quan";
        }
        return TYPE_LABELS.getOrDefault(placeTypeCode.trim().toUpperCase(), "điểm tham quan");
    }

    public boolean isRestaurant() {
        return "RESTAURANT".equalsIgnoreCase(placeTypeCode) || "FOOD".equalsIgnoreCase(placeTypeCode)
                || (typeLabel != null && typeLabel.contains("nhà hàng"));
    }

    /**
     * Exact JSON shape expected by the fine-tuned model in {@code common.py::candidate_view}.
     */
    public Map<String, Object> toPromptMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("place_id", placeId);
        map.put("name", name);
        map.put("type", typeLabel != null ? typeLabel : toTypeLabel(placeTypeCode));
        map.put("address", truncate(address, 120));
        map.put("description", truncate(normalizeSpaces(description), 220));
        if (openHours != null && !openHours.isBlank()) {
            map.put("open_hours", openHours.trim());
        }
        return map;
    }

    private static String normalizeSpaces(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}

