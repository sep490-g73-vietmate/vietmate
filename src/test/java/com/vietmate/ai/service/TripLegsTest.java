package com.vietmate.ai.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** UC041: two destinations / nearby day split into legs. */
class TripLegsTest {

    @Test
    void oneDestinationIsOneLegWithAllNights() {
        List<TripLegs.Leg> legs = TripLegs.split("Đà Lạt", null, null, false, 3, 2);
        assertThat(legs).containsExactly(new TripLegs.Leg("Đà Lạt", 1, 3, 2));
    }

    @Test
    void secondDestinationTakesTheLastDaysAndTheNightsFollowTheDays() {
        // 4 days 3 nights, 2 days in Ninh Bình: nights 1, 2 in Hà Nội, night 3 in Ninh Bình, day 4 no night
        List<TripLegs.Leg> legs = TripLegs.split("Hà Nội", "Ninh Bình", 2, false, 4, 3);
        assertThat(legs).containsExactly(
                new TripLegs.Leg("Hà Nội", 1, 2, 2),
                new TripLegs.Leg("Ninh Bình", 3, 4, 1));
        assertThat(TripLegs.label(legs)).isEqualTo("Hà Nội – Ninh Bình");
    }

    @Test
    void secondDaysDefaultsToHalfOfTheTrip() {
        List<TripLegs.Leg> legs = TripLegs.split("Đà Nẵng", "Huế", null, false, 5, 4);
        assertThat(legs.get(1)).isEqualTo(new TripLegs.Leg("Huế", 4, 5, 1));
    }

    @Test
    void wrongSecondDestinationsAreRefused() {
        assertThatThrownBy(() -> TripLegs.split("Hà Nội", "ha noi", null, false, 3, 2))
                .isInstanceOf(AiRuleException.class).hasMessageContaining("khác điểm đến thứ nhất");
        assertThatThrownBy(() -> TripLegs.split("Hà Nội", "Ninh Bình", null, false, 1, 0))
                .isInstanceOf(AiRuleException.class).hasMessageContaining("ít nhất 2 ngày");
        assertThatThrownBy(() -> TripLegs.split("Hà Nội", "Ninh Bình", 3, false, 3, 2))
                .isInstanceOf(AiRuleException.class).hasMessageContaining("từ 1 đến 2");
    }

    @Test
    void nearbyDayGoesToTheNearestKnownDestinationOnTheLastDay() {
        assertThat(TripLegs.nearestNeighbour("Hà Nội")).contains("Ninh Bình");
        // Hội An is only ~25 km away (same area), so the nearby day from Đà Nẵng is Huế
        assertThat(TripLegs.nearestNeighbour("Đà Nẵng")).contains("Huế");
        assertThat(TripLegs.nearestNeighbour("Phú Quốc")).isEmpty();
        assertThat(TripLegs.nearestNeighbour("Nơi không có trong danh sách")).isEmpty();

        List<TripLegs.Leg> legs = TripLegs.split("Hà Nội", null, null, true, 3, 2);
        assertThat(legs).containsExactly(
                new TripLegs.Leg("Hà Nội", 1, 2, 2),
                new TripLegs.Leg("Ninh Bình", 3, 3, 0));
    }

    @Test
    void nearbyDayNeedsThreeDaysAndIsIgnoredWhenASecondDestinationIsTyped() {
        assertThat(TripLegs.split("Hà Nội", null, null, true, 2, 1)).hasSize(1);
        assertThat(TripLegs.split("Hà Nội", "Hạ Long", 1, true, 3, 2).get(1).destination()).isEqualTo("Hạ Long");
    }
}
