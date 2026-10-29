package com.vietmate.ai.dto;

import java.math.BigDecimal;

/** One semantic-search hit from the vietmate_places collection. */
public record PlaceSearchResult(
        long placeId,
        double score,
        String name,
        String province,
        String placeType,
        String address,
        String description,
        BigDecimal ticketPrice,
        BigDecimal rating) {
}
