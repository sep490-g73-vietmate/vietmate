package com.vietmate.ai.dto;

import java.math.BigDecimal;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/** One semantic-search hit from the vietmate_places collection. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlaceSearchResult(
        long placeId,
        double score,
        String name,
        String province,
        String placeType,
        String address,
        String description,
        BigDecimal ticketPrice,
        BigDecimal rating,
        Map<String, Object> debug) {

    public PlaceSearchResult(long placeId, double score, String name, String province,
                             String placeType, String address, String description,
                             BigDecimal ticketPrice, BigDecimal rating) {
        this(placeId, score, name, province, placeType, address, description, ticketPrice, rating, null);
    }
}
