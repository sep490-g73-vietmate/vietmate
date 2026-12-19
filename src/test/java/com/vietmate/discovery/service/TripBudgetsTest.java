package com.vietmate.discovery.service;

import com.vietmate.discovery.service.impl.TripBudgets;
import com.vietmate.itinerary.entity.Trip;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** W11-3.4: budget range of one person of a trip (UC027, DR-11), used by the discover cards and BR-21. */
class TripBudgetsTest {

    private static Trip trip(Long min, Long max, Long total, int party) {
        Trip t = new Trip();
        t.setBudgetMin(min == null ? null : BigDecimal.valueOf(min));
        t.setBudgetMax(max == null ? null : BigDecimal.valueOf(max));
        t.setBudget(total == null ? null : BigDecimal.valueOf(total));
        t.setPartySize((byte) party);
        return t;
    }

    @Test
    @DisplayName("a trip with a range per person keeps it")
    void range() {
        Trip t = trip(1_500_000L, 2_000_000L, 8_000_000L, 4);
        assertThat(TripBudgets.min(t)).isEqualByComparingTo("1500000");
        assertThat(TripBudgets.max(t)).isEqualByComparingTo("2000000");
    }

    @Test
    @DisplayName("an old trip with only the group total: both ends are the total divided by the party size")
    void oldTrip() {
        Trip t = trip(null, null, 6_000_000L, 4);
        assertThat(TripBudgets.min(t)).isEqualByComparingTo("1500000");
        assertThat(TripBudgets.max(t)).isEqualByComparingTo("1500000");
    }

    @Test
    @DisplayName("only an upper value: [max, max]; no budget at all: no range")
    void partial() {
        Trip onlyMax = trip(null, 2_000_000L, null, 3);
        assertThat(TripBudgets.min(onlyMax)).isEqualByComparingTo("2000000");
        assertThat(TripBudgets.range(trip(null, null, null, 2))).isNull();
        assertThat(TripBudgets.range(null)).isNull();
    }
}
