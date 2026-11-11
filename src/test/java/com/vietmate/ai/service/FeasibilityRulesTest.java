package com.vietmate.ai.service;

import com.vietmate.ai.dto.FeasibilityIssue;
import com.vietmate.ai.dto.FeasibilityResult;
import com.vietmate.ai.service.FeasibilityRules.Day;
import com.vietmate.ai.service.FeasibilityRules.Plan;
import com.vietmate.ai.service.FeasibilityRules.Stop;
import com.vietmate.ai.service.FeasibilityRules.StopKind;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.place.dto.OpeningPeriod;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** UC043, GBR-01 (W10 2.2): every rule with one plan that breaks it and one that does not. */
class FeasibilityRulesTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    // ------------------------------------------------------------------ builders

    /** A stop on the map that answered, with no hours known, no cost and no travel time. */
    private static Stop stop(long id, String name, String from, String to, StopKind kind) {
        return new Stop(id, name, LocalTime.parse(from), LocalTime.parse(to), BigDecimal.ZERO, kind,
                false, false, true, List.of(), null, null, true);
    }

    private static Stop withTravel(Stop s, Integer minutes, boolean answered) {
        return new Stop(s.activityId(), s.name(), s.start(), s.end(), s.cost(), s.kind(), s.custom(), s.closed(),
                s.placeChecked(), s.periods(), s.hoursLabel(), minutes, answered);
    }

    private static Stop withCost(Stop s, long cost) {
        return new Stop(s.activityId(), s.name(), s.start(), s.end(), BigDecimal.valueOf(cost), s.kind(), s.custom(),
                s.closed(), s.placeChecked(), s.periods(), s.hoursLabel(), s.travelMinutes(), s.travelChecked());
    }

    private static Stop withPlace(Stop s, boolean closed, boolean placeChecked, List<OpeningPeriod> periods, String hours) {
        return new Stop(s.activityId(), s.name(), s.start(), s.end(), s.cost(), s.kind(), s.custom(), closed,
                placeChecked, periods, hours, s.travelMinutes(), s.travelChecked());
    }

    private static Stop custom(Stop s) {
        return new Stop(s.activityId(), s.name(), s.start(), s.end(), s.cost(), s.kind(), true, false, true,
                List.of(), null, s.travelMinutes(), s.travelChecked());
    }

    /** Breakfast and dinner around the given stops, so the meal rule stays quiet. */
    private static List<Stop> withMeals(Stop... middle) {
        List<Stop> stops = new ArrayList<>();
        stops.add(stop(90, "Phở sáng", "06:00", "06:30", StopKind.MEAL));
        stops.addAll(List.of(middle));
        stops.add(stop(91, "Nhà hàng tối", "20:00", "21:00", StopKind.MEAL));
        return stops;
    }

    private static FeasibilityResult run(List<Stop> stops) {
        return run(null, TripTravelStyle.BALANCED, stops);
    }

    private static FeasibilityResult run(Long budget, TripTravelStyle pace, List<Stop> stops) {
        return FeasibilityRules.evaluate(new Plan(budget == null ? null : BigDecimal.valueOf(budget), pace,
                List.of(new Day(1, MONDAY, stops))));
    }

    private static List<String> codes(FeasibilityResult r) {
        return r.issues().stream().map(FeasibilityIssue::code).toList();
    }

    // ------------------------------------------------------------------ ERROR rules

    @Nested
    @DisplayName("ERROR rules")
    class Errors {

        @Test
        @DisplayName("TIME_OVERLAP: the next activity starts before the previous one ends")
        void overlap() {
            FeasibilityResult bad = run(withMeals(stop(1, "Chợ Đà Lạt", "08:00", "10:00", StopKind.SIGHT),
                    stop(2, "Hồ Xuân Hương", "09:30", "11:00", StopKind.SIGHT)));
            assertThat(codes(bad)).containsExactly(FeasibilityRules.TIME_OVERLAP);
            assertThat(bad.issues().get(0).activityId()).isEqualTo(2L);
            assertThat(bad.issues().get(0).level()).isEqualTo("ERROR");

            FeasibilityResult ok = run(withMeals(stop(1, "Chợ Đà Lạt", "08:00", "10:00", StopKind.SIGHT),
                    stop(2, "Hồ Xuân Hương", "10:00", "11:00", StopKind.SIGHT)));
            assertThat(ok.feasible()).isTrue();
        }

        @Test
        @DisplayName("TRAVEL_TIME: the gap is shorter than the travel time; an equal gap is fine")
        void travelTime() {
            Stop a = stop(1, "Chợ Đà Lạt", "08:00", "09:00", StopKind.SIGHT);
            Stop b = stop(2, "Đồi chè Cầu Đất", "09:20", "11:00", StopKind.SIGHT);

            FeasibilityResult bad = run(withMeals(a, withTravel(b, 45, true)));
            assertThat(codes(bad)).containsExactly(FeasibilityRules.TRAVEL_TIME);
            assertThat(bad.issues().get(0).message()).contains("20 phút").contains("45 phút");

            assertThat(run(withMeals(a, withTravel(b, 20, true))).feasible()).isTrue();
        }

        @Test
        @DisplayName("OPENING_HOURS: outside the opening period of that weekday, or of the cached HH:mm-HH:mm hours")
        void openingHours() {
            Stop museum = stop(1, "Bảo tàng Lâm Đồng", "07:00", "08:30", StopKind.SIGHT);
            List<OpeningPeriod> mondayFrom8 = List.of(
                    new OpeningPeriod(DayOfWeek.MONDAY, LocalTime.of(8, 0), DayOfWeek.MONDAY, LocalTime.of(17, 0)));

            FeasibilityResult bad = run(withMeals(withPlace(museum, false, true, mondayFrom8, null)));
            assertThat(codes(bad)).containsExactly(FeasibilityRules.OPENING_HOURS);
            assertThat(codes(run(withMeals(withPlace(museum, false, true, List.of(), "08:00-17:00")))))
                    .containsExactly(FeasibilityRules.OPENING_HOURS);

            Stop inHours = stop(1, "Bảo tàng Lâm Đồng", "09:00", "10:30", StopKind.SIGHT);
            assertThat(run(withMeals(withPlace(inHours, false, true, mondayFrom8, null))).feasible()).isTrue();
            // hours unknown: nothing to check, not an error
            assertThat(run(withMeals(museum)).feasible()).isTrue();
        }

        @Test
        @DisplayName("PLACE_CLOSED: the map service says the place is closed")
        void closed() {
            Stop s = stop(1, "Thiền viện Trúc Lâm", "09:00", "10:00", StopKind.SIGHT);
            assertThat(codes(run(withMeals(withPlace(s, true, true, List.of(), null)))))
                    .containsExactly(FeasibilityRules.PLACE_CLOSED);
            assertThat(run(withMeals(withPlace(s, false, true, List.of(), null))).feasible()).isTrue();
        }

        @Test
        @DisplayName("OVER_BUDGET: the total of all days is above the budget; equal or no budget is fine")
        void budget() {
            List<Stop> stops = withMeals(withCost(stop(1, "Vé cáp treo", "09:00", "10:00", StopKind.SIGHT), 600_000),
                    withCost(stop(2, "Vườn dâu", "11:00", "12:00", StopKind.SIGHT), 500_000));

            FeasibilityResult bad = run(1_000_000L, TripTravelStyle.BALANCED, stops);
            assertThat(codes(bad)).containsExactly(FeasibilityRules.OVER_BUDGET);
            assertThat(bad.issues().get(0).activityId()).isNull();

            assertThat(run(1_100_000L, TripTravelStyle.BALANCED, stops).feasible()).isTrue();
            assertThat(run(null, TripTravelStyle.BALANCED, stops).feasible()).isTrue();
        }
    }

    // ------------------------------------------------------------------ WARNING rules

    @Nested
    @DisplayName("WARNING rules")
    class Warnings {

        @Test
        @DisplayName("CUSTOM_PLACE: a place the user typed in, not on the map")
        void customPlace() {
            Stop s = stop(1, "Nhà bà ngoại", "09:00", "10:00", StopKind.SIGHT);
            FeasibilityResult bad = run(withMeals(custom(s)));
            assertThat(codes(bad)).containsExactly(FeasibilityRules.CUSTOM_PLACE);
            assertThat(bad.issues().get(0).level()).isEqualTo("WARNING");

            assertThat(run(withMeals(s)).feasible()).isTrue();
        }

        @ParameterizedTest(name = "{0}: {1} activities are fine, {2} are too many")
        @CsvSource({"RELAXED, 4, 5", "BALANCED, 5, 6", "ADVENTUROUS, 6, 7"})
        @DisplayName("PACE_DENSITY: more than 4 / 5 / 6 activities a day for a slow / medium / fast pace")
        void pace(TripTravelStyle pace, int allowed, int tooMany) {
            assertThat(run(null, pace, sights(allowed)).feasible()).isTrue();
            assertThat(codes(run(null, pace, sights(tooMany)))).containsExactly(FeasibilityRules.PACE_DENSITY);
        }

        @Test
        @DisplayName("PACE_DENSITY does not count meals and rest")
        void paceIgnoresMealsAndRest() {
            List<Stop> stops = new ArrayList<>(sights(4));
            stops.add(stops.size() - 1, stop(50, "Ăn trưa", "13:00", "13:30", StopKind.MEAL));
            stops.add(stops.size() - 1, stop(51, "Nghỉ ở khách sạn", "14:00", "15:00", StopKind.REST));
            assertThat(run(null, TripTravelStyle.RELAXED, stops).feasible()).isTrue();
        }

        @Test
        @DisplayName("MISSING_MEALS: fewer than 2 meals in a day")
        void meals() {
            List<Stop> oneMeal = List.of(stop(1, "Phở sáng", "07:00", "07:30", StopKind.MEAL),
                    stop(2, "Hồ Xuân Hương", "08:00", "09:00", StopKind.SIGHT));
            FeasibilityResult bad = run(oneMeal);
            assertThat(codes(bad)).containsExactly(FeasibilityRules.MISSING_MEALS);
            assertThat(bad.issues().get(0).dayNumber()).isEqualTo(1);

            assertThat(run(withMeals(stop(2, "Hồ Xuân Hương", "08:00", "09:00", StopKind.SIGHT))).feasible()).isTrue();
        }

        /** {@code n} sightseeing activities plus breakfast and dinner. */
        private List<Stop> sights(int n) {
            Stop[] s = new Stop[n];
            for (int i = 0; i < n; i++) {
                s[i] = stop(i + 1, "Điểm " + (i + 1), String.format("%02d:00", 7 + i), String.format("%02d:45", 7 + i), StopKind.SIGHT);
            }
            return withMeals(s);
        }
    }

    // ------------------------------------------------------------------ map service down, score, messages

    @Nested
    @DisplayName("map service down, score and messages")
    class ScoreAndMaps {

        @Test
        @DisplayName("map service down: travel time and hours are skipped with MSG72 on those activities; overlap, budget and pace still checked")
        void mapsDown() {
            Stop a = withCost(stop(1, "Chợ Đà Lạt", "08:00", "09:00", StopKind.SIGHT), 300_000);
            Stop b = withTravel(withPlace(withCost(stop(2, "Đồi chè Cầu Đất", "09:05", "11:00", StopKind.SIGHT), 300_000),
                    false, false, List.of(), null), null, false);
            Stop c = stop(3, "Vườn hoa", "10:30", "11:30", StopKind.SIGHT);

            FeasibilityResult r = run(500_000L, TripTravelStyle.BALANCED, withMeals(a, b, c));

            assertThat(codes(r)).containsExactlyInAnyOrder(FeasibilityRules.MAPS_UNAVAILABLE, FeasibilityRules.TIME_OVERLAP,
                    FeasibilityRules.OVER_BUDGET);
            FeasibilityIssue note = r.issuesFor(2L).get(0);
            assertThat(note.level()).isEqualTo(FeasibilityRules.INFO);
            assertThat(note.message()).isEqualTo(FeasibilityRules.MSG72_MAPS_UNAVAILABLE);
            assertThat(r.checkedWithMaps()).isFalse();
            assertThat(r.errorCount()).isEqualTo(2);
            assertThat(r.warningCount()).isZero();
            assertThat(r.score()).isEqualTo(70);   // MSG72 notes cost no points
        }

        @Test
        @DisplayName("score: 2 errors + 1 warning = 100 - 30 - 5 = 65")
        void score65() {
            Stop a = stop(1, "Chợ Đà Lạt", "08:00", "10:00", StopKind.SIGHT);
            Stop b = stop(2, "Hồ Xuân Hương", "09:30", "11:00", StopKind.SIGHT);            // ERROR overlap
            Stop c = withPlace(stop(3, "Thiền viện", "12:00", "13:00", StopKind.SIGHT), true, true, List.of(), null); // ERROR closed
            Stop d = custom(stop(4, "Nhà bạn", "14:00", "15:00", StopKind.SIGHT));             // WARNING custom

            FeasibilityResult r = run(withMeals(a, b, c, d));

            assertThat(r.errorCount()).isEqualTo(2);
            assertThat(r.warningCount()).isEqualTo(1);
            assertThat(r.score()).isEqualTo(65);
            assertThat(r.passes()).isFalse();
        }

        @Test
        @DisplayName("score never goes below 0")
        void scoreFloor() {
            assertThat(FeasibilityRules.score(7, 0)).isZero();
            assertThat(FeasibilityRules.score(0, 0)).isEqualTo(100);
        }

        @Test
        @DisplayName("MSG71 without issues, MSG70 with issues, MSG73 when the map service failed twice")
        void messages() {
            assertThat(FeasibilityRules.summary(0, 0, false)).isEqualTo(FeasibilityRules.MSG71_FEASIBLE);
            assertThat(FeasibilityRules.summary(2, 1, false)).isEqualTo(String.format(FeasibilityRules.MSG70_HAS_ISSUES, 2, 1));
            assertThat(FeasibilityRules.summary(0, 0, true)).isEqualTo(FeasibilityRules.MSG73_MAPS_DOWN);
        }

        @Test
        @DisplayName("the same plan always gives the same result; empty days are skipped")
        void deterministic() {
            Plan plan = new Plan(BigDecimal.valueOf(100), TripTravelStyle.RELAXED, List.of(
                    new Day(1, MONDAY, withMeals(stop(1, "A", "08:00", "10:00", StopKind.SIGHT), stop(2, "B", "09:00", "11:00", StopKind.SIGHT))),
                    new Day(2, MONDAY.plusDays(1), List.of())));
            assertThat(FeasibilityRules.evaluate(plan)).isEqualTo(FeasibilityRules.evaluate(plan));
            assertThat(FeasibilityRules.evaluate(plan).issues()).noneMatch(i -> Integer.valueOf(2).equals(i.dayNumber()));
        }
    }
}
