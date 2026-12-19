package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ActivityType;
import com.vietmate.itinerary.entity.ItineraryDay;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** Defects of the AI test round of 19/12/2026 (DEF-95, 96, 100, 101, 104, 105, 106). */
class AiTestRoundFixesTest {

    private static CandidatePlace place(String id, String name, String type, String hours, double lat) {
        return new CandidatePlace(id, name, "điểm tham quan", type, "Khánh Hòa", "Nha Trang, Khánh Hòa", null, hours,
                lat, 109.19, null, null);
    }

    private static AiItineraryPlan.PlanActivity stop(String from, String to, CandidatePlace p) {
        return new AiItineraryPlan.PlanActivity("MORNING", from, to, p.placeId(), p.name(), 0L, "");
    }

    private static AiItineraryPlan layOut(List<AiItineraryPlan.PlanDay> days, List<CandidatePlace> pool, int nights,
                                          Integer day, String scope, int paceLimit) {
        return FixedSlotScheduleHelper.enforceFixedMealAndLodgingSlots(new AiItineraryPlan("t", "", days, 0L, List.of()),
                "Nha Trang", days.size(), nights, null, day, scope, pool, false, List.of(), paceLimit);
    }

    @Test
    void aDayWithoutNewSightsStaysFreeInsteadOfRepeatingTheSamePlaces() {
        CandidatePlace bay = place("a", "Vịnh Nha Trang", "NATURE", null, 12.24);
        CandidatePlace market = place("b", "Chợ Đầm", "MARKET", "06:00-18:00", 12.25);
        CandidatePlace food = place("r", "Nhà hàng A", "RESTAURANT", null, 12.25);
        List<AiItineraryPlan.PlanDay> days = new ArrayList<>();
        for (int d = 1; d <= 5; d++) {
            days.add(new AiItineraryPlan.PlanDay(d, "", List.of()));
        }
        AiItineraryPlan out = layOut(days, List.of(bay, market, food), 4, null, "ALL_TRIP", 5);

        List<String> sights = out.days().stream().flatMap(d -> d.activities().stream())
                .filter(a -> !a.placeId().startsWith("PENDING_")).map(AiItineraryPlan.PlanActivity::placeName).toList();
        Set<String> once = new HashSet<>(sights);
        assertThat(sights).hasSameSizeAs(once);
    }

    @Test
    void aDayNeverHoldsMoreSightsThanThePaceAllows() {
        List<CandidatePlace> pool = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            pool.add(place("p" + i, "Điểm số " + i, "RELIGIOUS_SITE", null, 12.24 + i * 0.002));
        }
        pool.add(place("r", "Nhà hàng A", "RESTAURANT", null, 12.25));
        List<AiItineraryPlan.PlanDay> days = List.of(
                new AiItineraryPlan.PlanDay(1, "", List.of(stop("07:30", "08:30", pool.get(0)), stop("09:00", "10:00", pool.get(1)),
                        stop("14:00", "15:00", pool.get(2)), stop("15:30", "17:00", pool.get(3)))),
                new AiItineraryPlan.PlanDay(2, "", List.of(stop("09:00", "10:00", pool.get(4)))));
        for (int limit : new int[] {4, 5}) {
            AiItineraryPlan out = layOut(days, pool, 1, null, "ALL_TRIP", limit);
            assertThat(out.days()).allSatisfy(d -> assertThat(d.activities().stream()
                    .filter(a -> !a.placeId().startsWith("PENDING_")).count()).isLessThanOrEqualTo(limit));
        }
    }

    @Test
    void theEveningStaysNearTheLastPlaceOfTheAfternoon() {
        CandidatePlace cave = place("c", "Động Trung Trang", "NATURE", null, 12.60);
        CandidatePlace night = place("n", "Phố đi bộ Nha Trang", "MARKET", null, 12.24);
        CandidatePlace food = place("r", "Nhà hàng A", "RESTAURANT", null, 12.25);
        AiItineraryPlan out = layOut(List.of(new AiItineraryPlan.PlanDay(1, "",
                        List.of(stop("14:00", "16:30", cave), stop("20:00", "21:00", night)))),
                List.of(cave, night, food), 1, null, "ALL_TRIP", 5);
        assertThat(out.days().get(0).activities()).extracting(AiItineraryPlan.PlanActivity::placeId)
                .contains("c").doesNotContain("n");
    }

    @Test
    void aSquareNamedAfterAnIslandIsNotAWholeDay() {
        assertThat(SightTiming.isFullDay(null, "Quảng trường Cát Bà")).isFalse();
        assertThat(SightTiming.isFullDay(null, "Đảo Cát Bà")).isTrue();
        assertThat(SightTiming.isFullDay(null, "Khu du lịch sinh thái Tràng An")).isTrue();
    }

    @Test
    void nightMarketsOnlyGoIntoTheEvening() {
        assertThat(SightTiming.eveningOnly("Chợ Đêm Sơn Trà Đà Nẵng", null)).isTrue();
        assertThat(SightTiming.eveningOnly("Phố đi bộ Huế", "18:00-02:00")).isTrue();
        assertThat(SightTiming.eveningOnly("Chợ Đầm", "06:00-18:00")).isFalse();

        CandidatePlace night = place("n", "Chợ đêm Nha Trang", "MARKET", "17:00-23:00", 12.24);
        CandidatePlace day1 = place("a", "Tháp Bà", "HISTORIC_SITE", null, 12.25);
        CandidatePlace food = place("r", "Nhà hàng A", "RESTAURANT", null, 12.25);
        AiItineraryPlan out = layOut(List.of(new AiItineraryPlan.PlanDay(1, "",
                        List.of(stop("08:00", "09:30", night), stop("10:00", "11:00", day1), stop("14:00", "17:30", day1)))),
                List.of(night, day1, food), 1, null, "ALL_TRIP", 5);
        assertThat(out.days().get(0).activities()).filteredOn(a -> "n".equals(a.placeId()))
                .allSatisfy(a -> assertThat(LocalTime.parse(a.startTime())).isAfterOrEqualTo(LocalTime.of(18, 0)));
    }

    @Test
    void aNightMarketLeftInTheMorningIsRemovedByTheLastCheck() {
        ItineraryDay day = new ItineraryDay(1, LocalDate.of(2027, 1, 9));
        Activity a = new Activity();
        a.setPlaceName("Phố đi bộ Huế");
        a.setPlaceId("x");
        a.setActivityType(ActivityType.PLACE);
        a.setStartTime(LocalTime.of(8, 35));
        a.setEndTime(LocalTime.of(10, 20));
        day.addActivity(a);
        FinalPlanValidator.validateDay(day, null, x -> new FinalPlanValidator.PlaceFacts(null, "18:00-02:00"));
        assertThat(day.getActivities()).isEmpty();
    }

    @Test
    void anEveningReplanBringsAnEveningPlace() {
        CandidatePlace night = place("n", "Chợ đêm Nha Trang", "MARKET", "17:00-23:00", 12.24);
        CandidatePlace food = place("r", "Nhà hàng A", "RESTAURANT", null, 12.25);
        AiItineraryPlan out = layOut(List.of(new AiItineraryPlan.PlanDay(1, "", List.of())),
                List.of(night, food), 1, 1, "EVENING", 5);
        assertThat(out.days().get(0).activities()).extracting(AiItineraryPlan.PlanActivity::placeId).contains("n");
    }

    @Test
    void unknownDestinationIsRefusedBeforeTheAiIsCalled() {
        PlaceCandidateService s = new PlaceCandidateService(mock(PlaceEmbeddingService.class),
                mock(com.vietmate.place.client.PlaceSearchClient.class),
                mock(org.springframework.jdbc.core.JdbcTemplate.class));
        for (String bad : List.of("Paris", "Xyzabc Qwerty", "<script>alert(1)</script>", "")) {
            assertThatThrownBy(() -> s.requireKnownDestination(bad)).isInstanceOf(AiRuleException.class);
        }
        for (String ok : List.of("Đà Lạt", "da lat", "TP Hồ Chí Minh", "Hải Phòng", "Hải Phòng – Cát Bà", "Cần Thơ",
                "Đà Nẵng - Hội An", "Mộc Châu", "Thanh Hóa", "Côn Đảo", "Tam Đảo", "Nghệ An", "Hà Nội, Việt Nam")) {
            assertThatCode(() -> s.requireKnownDestination(ok)).as(ok).doesNotThrowAnyException();
        }
    }

    /** DEF-110: on the server the bundled file is missing and the places table answers; a street name is not a destination. */
    @Test
    void withoutTheBundledFileAStreetNameIsNotADestination() {
        var jdbc = mock(org.springframework.jdbc.core.JdbcTemplate.class);
        org.mockito.Mockito.when(jdbc.queryForList(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.<Object>any(), org.mockito.ArgumentMatchers.<Object>any())).thenReturn(List.of(
                java.util.Map.of("province", "Hồ Chí Minh", "address", "02 Công xã Paris, phường Sài Gòn, TP. Hồ Chí Minh")));
        PlaceCandidateService s = new PlaceCandidateService(mock(PlaceEmbeddingService.class),
                mock(com.vietmate.place.client.PlaceSearchClient.class), jdbc);
        org.springframework.test.util.ReflectionTestUtils.setField(s, "bundledPlacesCache", List.of());
        assertThatThrownBy(() -> s.requireKnownDestination("Paris")).isInstanceOf(AiRuleException.class);
        assertThatCode(() -> s.requireKnownDestination("Sài Gòn")).doesNotThrowAnyException();
    }

    @Test
    void theSameSightUnderTwoNamesIsKeptOnce() {
        List<CandidatePlace> kept = PlanQualityGuard.cleanCandidates(List.of(
                place("a", "Cầu Đi Bộ Gỗ Lim", "ATTRACTION", null, 12.240),
                place("b", "Cầu đi bộ gỗ Lim Sông Hương", "ATTRACTION", null, 12.243),
                place("c", "Chợ Đầm", "MARKET", null, 12.244)), "Huế", 2);
        assertThat(kept).extracting(CandidatePlace::placeId).containsExactly("a", "c");
    }

    @Test
    void wrongFormValuesAreRefusedWithTheirOwnMessage() {
        assertThat(AiFormRules.firstProblem(form(3, 2, 2))).isNull();
        assertThat(AiFormRules.firstProblem(form(2, 5, 2))).contains("Số đêm");
        assertThat(AiFormRules.firstProblem(form(3, 2, 51))).contains("Số người");
        ItineraryForm f = form(3, 2, 2);
        f.setBudgetMinPerPerson(new BigDecimal("5000000"));
        f.setBudgetPerPerson(new BigDecimal("1000000"));
        assertThat(AiFormRules.firstProblem(f)).contains("Ngân sách mỗi người");
        f.setBudgetMinPerPerson(null);
        f.setBudgetPerPerson(new BigDecimal("-5"));
        assertThat(AiFormRules.firstProblem(f)).contains("không được âm");
    }

    private static ItineraryForm form(int days, int nights, int people) {
        ItineraryForm f = new ItineraryForm();
        f.setDestination("Đà Lạt");
        f.setDayCount(days);
        f.setNightCount(nights);
        f.setPartySize(people);
        return f;
    }
}
