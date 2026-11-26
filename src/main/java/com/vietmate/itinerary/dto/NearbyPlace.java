package com.vietmate.itinerary.dto;

import java.math.BigDecimal;

/**
 * A real restaurant or hotel suggested for a meal / overnight card (UC044). The card keeps its estimated price
 * range; this place only adds the name and the position.
 *
 * @param typeLabel  e.g. "Quán ăn", "Quán chay", "Khách sạn", "Homestay"
 * @param distanceKm distance from the anchor stop
 * @param rating     0 – 5, or null when unknown
 */
public record NearbyPlace(String placeId, String name, String address, BigDecimal latitude, BigDecimal longitude,
                          String typeLabel, double distanceKm, BigDecimal rating) {
}
