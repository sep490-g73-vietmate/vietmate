package com.vietmate.ai.service;

import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ActivityType;
import com.vietmate.itinerary.entity.ItineraryDay;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** UC041 / UC042: the last check of an AI day never pushes a stop past the end of the day. */
class FinalPlanValidatorTest {

    private static Activity act(ItineraryDay d, String placeId, String name, ActivityType type, String start, String end) {
        Activity a = new Activity();
        a.setPlaceId(placeId);
        a.setPlaceName(name);
        a.setActivityType(type);
        a.setStartTime(LocalTime.parse(start));
        a.setEndTime(LocalTime.parse(end));
        a.setSequence((short) (d.getActivities().size() + 1));
        d.addActivity(a);
        return a;
    }

    private static final Map<String, FinalPlanValidator.PlaceFacts> FACTS = Map.of(
            "bana", new FinalPlanValidator.PlaceFacts("TOURIST_AREA", "07:30-17:30"),
            "chodem", new FinalPlanValidator.PlaceFacts("MARKET", "17:00-23:00"),
            "baotang", new FinalPlanValidator.PlaceFacts("MUSEUM", "08:00-17:00"),
            "bien", new FinalPlanValidator.PlaceFacts("BEACH", null));

    private static FinalPlanValidator.PlaceFacts facts(Activity a) {
        return FACTS.getOrDefault(a.getPlaceId(), new FinalPlanValidator.PlaceFacts(null, null));
    }

    @Test
    void daytimeOnlySightInTheEveningIsRemovedAndANightMarketStays() {
        ItineraryDay d = new ItineraryDay(1, LocalDate.of(2026, 12, 1));
        act(d, "bien", "Bãi biển Mỹ Khê", ActivityType.PLACE, "15:00", "17:00");
        act(d, "PENDING_MEAL_DINNER", "Ăn tối (Chưa chọn nhà hàng)", ActivityType.MEAL, "18:30", "19:30");
        act(d, "bana", "Sun World Bà Nà Hills", ActivityType.PLACE, "23:05", "23:55");
        act(d, "chodem", "Chợ đêm Sơn Trà", ActivityType.PLACE, "19:45", "20:45");

        var notes = FinalPlanValidator.validateDay(d, SightTiming.DAY_END, FinalPlanValidatorTest::facts);

        assertThat(d.getActivities()).extracting(Activity::getPlaceName)
                .containsExactly("Bãi biển Mỹ Khê", "Ăn tối (Chưa chọn nhà hàng)", "Chợ đêm Sơn Trà");
        assertThat(notes).singleElement().asString().contains("Bà Nà").contains("ban ngày");
    }

    @Test
    void sightEndingAfterTheDayLimitOrAfterClosingIsRemoved() {
        ItineraryDay d = new ItineraryDay(1, null);
        act(d, "x", "Phố đi bộ", ActivityType.PLACE, "21:00", "22:30");      // night place, but ends after 22:00
        act(d, "baotang", "Bảo tàng Đà Nẵng", ActivityType.PLACE, "17:10", "17:50");   // museum closes at 17:00

        FinalPlanValidator.validateDay(d, SightTiming.DAY_END, FinalPlanValidatorTest::facts);

        assertThat(d.getActivities()).isEmpty();
    }

    @Test
    void sightRunningPastClosingIsCutOrRemovedWhenTooShort() {
        ItineraryDay d = new ItineraryDay(1, null);
        Activity kept = act(d, "baotang", "Bảo tàng tỉnh", ActivityType.PLACE, "15:40", "17:25");   // 80 min before 17:00
        act(d, "baotang", "Bảo tàng Đà Nẵng", ActivityType.PLACE, "16:45", "17:45");              // 15 min only

        var notes = FinalPlanValidator.validateDay(d, SightTiming.DAY_END, FinalPlanValidatorTest::facts);

        assertThat(d.getActivities()).containsExactly(kept);
        assertThat(kept.getEndTime()).isEqualTo(LocalTime.of(17, 0));
        assertThat(notes).singleElement().asString().contains("Bảo tàng Đà Nẵng").contains("đóng cửa lúc 17:00");
    }

    @Test
    void placeWithUnknownHoursIsNotPlacedInTheEvening() {
        ItineraryDay d = new ItineraryDay(1, null);
        act(d, "x", "Hợp tác xã dệt lanh Lùng Tám", ActivityType.PLACE, "20:10", "20:55");

        FinalPlanValidator.validateDay(d, SightTiming.DAY_END, FinalPlanValidatorTest::facts);

        assertThat(d.getActivities()).isEmpty();
        assertThat(SightTiming.eveningOk("CULTURE", "Hợp tác xã dệt lanh Lùng Tám", null)).isFalse();
        assertThat(SightTiming.eveningOk("ATTRACTION", "Điểm cực Bắc Lũng Cú", null)).isFalse();
        assertThat(SightTiming.eveningOk("NATURE", "Hồ Trúc Bạch", null)).isTrue();
        assertThat(SightTiming.eveningOk("CULTURE", "Làng lụa Vạn Phúc", "08:00-22:00")).isTrue();
    }

    @Test
    void daytimeSightStartingLateInTheAfternoonDoesNotRunIntoTheDark() {
        ItineraryDay d = new ItineraryDay(1, null);
        Activity cut = act(d, "bien", "Bãi biển Ông Lang", ActivityType.PLACE, "16:30", "19:00");
        act(d, "x", "Điểm cực Bắc Lũng Cú", ActivityType.PLACE, "17:53", "19:38");

        FinalPlanValidator.validateDay(d, SightTiming.DAY_END, FinalPlanValidatorTest::facts);

        assertThat(d.getActivities()).containsExactly(cut);
        assertThat(cut.getEndTime()).isEqualTo(SightTiming.EVENING_FROM);
    }

    @Test
    void lateNightLimitKeepsTheEveningPlace() {
        ItineraryDay d = new ItineraryDay(1, null);
        act(d, "chodem", "Chợ đêm Sơn Trà", ActivityType.PLACE, "21:30", "22:45");

        FinalPlanValidator.validateDay(d, SightTiming.LATE_NIGHT_END, FinalPlanValidatorTest::facts);

        assertThat(d.getActivities()).hasSize(1);
    }

    @Test
    void genericCardGoesBackToItsWindowAndALongNoonRestIsKept() {
        ItineraryDay d = new ItineraryDay(1, null);
        act(d, "bien", "Bãi biển", ActivityType.PLACE, "08:45", "11:15");
        Activity lunch = act(d, "PENDING_MEAL_LUNCH", "Ăn trưa & nghỉ ngơi (Chưa chọn nhà hàng)", ActivityType.MEAL, "12:00", "14:00");
        Activity dinner = act(d, "PENDING_MEAL_DINNER", "Ăn tối (Chưa chọn nhà hàng)", ActivityType.MEAL, "19:40", "20:40");

        FinalPlanValidator.validateDay(d, SightTiming.DAY_END, FinalPlanValidatorTest::facts);

        assertThat(lunch.getEndTime()).isEqualTo(LocalTime.of(14, 0));
        assertThat(dinner.getStartTime()).isEqualTo(FixedSlotScheduleHelper.DINNER_START);
    }

    @Test
    void overlapIsRemovedByMovingTheLaterActivityAndLockedOnesStay() {
        ItineraryDay d = new ItineraryDay(1, null);
        Activity locked = act(d, "x", "Tour đã đặt", ActivityType.PLACE, "09:00", "11:00");
        locked.setLocked(true);
        Activity later = act(d, "y", "Chùa Linh Ứng", ActivityType.PLACE, "10:30", "11:30");

        FinalPlanValidator.validateDay(d, SightTiming.DAY_END, FinalPlanValidatorTest::facts);

        assertThat(locked.getStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(later.getStartTime()).isEqualTo(LocalTime.of(11, 5));
        assertThat(later.getEndTime()).isEqualTo(LocalTime.of(12, 5));
    }

    @Test
    void timingFactsOfWellKnownPlaces() {
        assertThat(SightTiming.isFullDay("TOURIST_AREA", "Sun World Bà Nà Hills")).isTrue();
        assertThat(SightTiming.eveningOk("ATTRACTION", "Sun World Bà Nà Hills", null)).isFalse();
        assertThat(SightTiming.eveningOk("MARKET", "Chợ đêm Đà Lạt", null)).isTrue();
        assertThat(SightTiming.eveningOk("NATURE", "Thác Datanla", null)).isFalse();
        assertThat(SightTiming.eveningOk("ATTRACTION", "Cầu Rồng", null)).isTrue();
        assertThat(SightTiming.typicalMinutes("RELIGIOUS_SITE", "Chùa Cầu")).isLessThan(SightTiming.typicalMinutes("BEACH", "Bãi biển"));
        assertThat(SightTiming.closingTime("17:00-01:00")).isEqualTo(LocalTime.of(1, 0));
    }

    @Test
    void weeklyMarketOnlyAllowedOnMatchingDayAndNoonBreakIsRespected() {
        // Tuesday 2026-12-01: Chợ phiên Mèo Vạc (Sunday only) and Chợ phiên Quyết Tiến (Saturday only) must be dropped
        ItineraryDay tuesday = new ItineraryDay(1, LocalDate.of(2026, 12, 1));
        act(tuesday, "mv", "Chợ phiên Mèo Vạc", ActivityType.PLACE, "08:45", "10:00");
        act(tuesday, "qt", "Chợ phiên Quyết Tiến", ActivityType.PLACE, "10:15", "11:15");
        Activity museum = act(tuesday, "btld", "Bảo tàng Lâm Đồng", ActivityType.PLACE, "10:30", "12:00");

        FinalPlanValidator.validateDay(tuesday, SightTiming.DAY_END, FinalPlanValidatorTest::facts);

        assertThat(tuesday.getActivities()).extracting(Activity::getPlaceName)
                .containsExactly("Bảo tàng Lâm Đồng");
        assertThat(museum.getEndTime()).isEqualTo(LocalTime.of(11, 30));

        // Sunday 2026-12-06 morning: Chợ phiên Mèo Vạc stays
        ItineraryDay sunday = new ItineraryDay(2, LocalDate.of(2026, 12, 6));
        act(sunday, "mv", "Chợ phiên Mèo Vạc", ActivityType.PLACE, "08:00", "09:30");
        FinalPlanValidator.validateDay(sunday, SightTiming.DAY_END, FinalPlanValidatorTest::facts);
        assertThat(sunday.getActivities()).hasSize(1);
    }
}
