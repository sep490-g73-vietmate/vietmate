package com.vietmate.itinerary.dto;

import com.vietmate.itinerary.entity.ActivityType;
import com.vietmate.itinerary.entity.TripStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** UC041: meal / overnight cards show a price range per person and the totals are split by kind. */
class ItineraryViewSlotTest {

    private static ItineraryView.Item item(long id, ActivityType type, String cost, boolean withPoint) {
        // a generic meal / overnight card has a pending place id until the owner picks a real place
        String placeId = type.isSlot() && !withPoint
                ? (type == ActivityType.MEAL ? "PENDING_MEAL_LUNCH" : "PENDING_LODGING") : null;
        return new ItineraryView.Item(id, (int) id, placeId, "Thẻ " + id, null,
                withPoint ? new BigDecimal("11.94") : null, withPoint ? new BigDecimal("108.43") : null,
                null, null, new BigDecimal(cost), null, null, false, type == ActivityType.CUSTOM, null, type);
    }

    @Test
    void pricesAreSplitIntoTicketsMealsAndLodging() {
        var day = new ItineraryView.Day(1L, 1, null, null, BigDecimal.ZERO, List.of(
                item(1, ActivityType.PLACE, "200000", true),
                item(2, ActivityType.MEAL, "560000", false),
                item(3, ActivityType.STAY, "2880000", false)));
        var it = new ItineraryView(1L, "Đà Lạt", null, "Đà Lạt", null, null, new BigDecimal("8000000"), 4, null, null,
                TripStatus.DRAFT, false, true, new BigDecimal("3640000"), List.of(day));

        assertThat(it.hasSlots()).isTrue();
        assertThat(it.ticketTotal()).isEqualByComparingTo("200000");
        assertThat(it.perPerson(it.mealTotal())).isEqualByComparingTo("140000");
        assertThat(it.perPerson(it.stayTotal())).isEqualByComparingTo("720000");
    }

    @Test
    void mealCardShowsARangePerPersonAndKnowsWhetherAPlaceWasChosen() {
        var generic = item(2, ActivityType.MEAL, "560000", false);
        var chosen = item(3, ActivityType.MEAL, "560000", true);
        var sight = item(1, ActivityType.PLACE, "100000", true);

        assertThat(generic.priceRangePerPerson(4)).isEqualTo("110.000 – 170.000 đ / người");
        assertThat(generic.genericSlot()).isTrue();
        assertThat(chosen.genericSlot()).isFalse();
        assertThat(sight.slot()).isFalse();
        assertThat(item(4, ActivityType.STAY, "0", false).priceRangePerPerson(4)).isNull();
    }
}
