package com.vietmate.place.client;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** A Geoapify (OpenStreetMap) place with a lifecycle tag or a closed mark is never offered as open. */
class OsmStatusTest {

    @Test
    void lifecycleTagsAndClosedHoursMeanClosed() {
        assertThat(PlaceSearchClient.osmStatus("Quán Bún Bò", Map.of("disused:amenity", "restaurant")))
                .isEqualTo("CLOSED_PERMANENTLY");
        assertThat(PlaceSearchClient.osmStatus("Le Cercle", Map.of("opening_hours", "closed")))
                .isEqualTo("CLOSED_PERMANENTLY");
        assertThat(PlaceSearchClient.osmStatus("Cơm Hến (đã đóng cửa)", Map.of()))
                .isEqualTo("CLOSED_PERMANENTLY");
    }

    @Test
    void ordinaryPlaceStaysOperational() {
        assertThat(PlaceSearchClient.osmStatus("Bánh canh Nam Phổ",
                Map.of("amenity", "restaurant", "opening_hours", "Mo-Su 06:00-21:00"))).isEqualTo("OPERATIONAL");
        assertThat(PlaceSearchClient.osmStatus("Le Cercle", null)).isEqualTo("OPERATIONAL");
    }
}
