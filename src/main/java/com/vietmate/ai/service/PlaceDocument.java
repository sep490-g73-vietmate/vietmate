package com.vietmate.ai.service;

import com.vietmate.ai.dto.CandidatePlace;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Structured RAG document representing one place with explicit vs inferred metadata (Requirement 2.1).
 *
 * <p>Data integrity contract:
 * <ul>
 *   <li>Missing fields in the source database/JSON remain {@code null} or empty — never fabricated.</li>
 *   <li>Attributes derived heuristically from {@code placeType}, {@code name}, or {@code description} are stored
 *       separately in {@link #inferredAttributes} (and {@link #inferredDurationMinutes}) and explicitly tagged
 *       with {@code attribute_source = "INFERRED"}.</li>
 * </ul>
 */
public record PlaceDocument(
        String placeId,
        String name,
        String province,
        String cityOrDistrict,
        String placeType,
        Double latitude,
        Double longitude,
        String openHours,
        Integer suggestedDurationMinutes,
        Integer inferredDurationMinutes,
        BigDecimal ticketPrice,
        String priceTier,
        BigDecimal rating,
        Set<String> explicitAttributes,
        Set<String> inferredAttributes,
        CandidatePlace candidate
) {

    public PlaceDocument {
        explicitAttributes = explicitAttributes == null ? Set.of() : Set.copyOf(explicitAttributes);
        inferredAttributes = inferredAttributes == null ? Set.of() : Set.copyOf(inferredAttributes);
    }

    public boolean hasAttribute(String attr) {
        return explicitAttributes.contains(attr) || inferredAttributes.contains(attr);
    }

    public boolean isAttributeInferred(String attr) {
        return !explicitAttributes.contains(attr) && inferredAttributes.contains(attr);
    }

    /** Returns explicit suggested duration if present in source data, otherwise the inferred duration. */
    public Integer effectiveDurationMinutes() {
        return suggestedDurationMinutes != null ? suggestedDurationMinutes : inferredDurationMinutes;
    }

    /**
     * Serializes non-null structured metadata for Qdrant payload indexing without fabricating missing fields.
     */
    public Map<String, Object> toStructuredPayload() {
        Map<String, Object> m = new LinkedHashMap<>();
        putIfNonBlank(m, "google_place_id", placeId);
        putIfNonBlank(m, "name", name);
        putIfNonBlank(m, "province", province);
        putIfNonBlank(m, "city_district", cityOrDistrict);
        putIfNonBlank(m, "place_type", placeType);
        putIfNonBlank(m, "open_hours", openHours);
        if (latitude != null && longitude != null) {
            m.put("latitude", latitude);
            m.put("longitude", longitude);
        }
        if (suggestedDurationMinutes != null) {
            m.put("suggested_duration_minutes", suggestedDurationMinutes);
        } else if (inferredDurationMinutes != null) {
            m.put("inferred_duration_minutes", inferredDurationMinutes);
        }
        if (ticketPrice != null) {
            m.put("ticket_price", ticketPrice.doubleValue());
        }
        putIfNonBlank(m, "price_tier", priceTier);
        if (rating != null) {
            m.put("rating", rating.doubleValue());
        }
        if (!explicitAttributes.isEmpty()) {
            m.put("explicit_attributes", List.copyOf(explicitAttributes));
        }
        if (!inferredAttributes.isEmpty()) {
            m.put("inferred_attributes", List.copyOf(inferredAttributes));
            m.put("attribute_source", "INFERRED");
        }
        return m;
    }

    private static void putIfNonBlank(Map<String, Object> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value.trim());
        }
    }
}
