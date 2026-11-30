package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.AiItineraryPlan.PlanActivity;
import com.vietmate.ai.dto.CandidatePlace;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PlanQualityGuardTest {

    private static CandidatePlace sight(String id, String name, double lat, double lng) {
        return new CandidatePlace(id, name, "điểm tham quan", "ATTRACTION", "Lâm Đồng", "Phường 1, Đà Lạt", "",
                "07:00-17:00", lat, lng, BigDecimal.ZERO, null);
    }

    private static CandidatePlace food(String id, String name, double lat, double lng) {
        return new CandidatePlace(id, name, "nhà hàng, quán ăn", "RESTAURANT", "Lâm Đồng", "Phường 2, Đà Lạt", "",
                "10:00-22:00", lat, lng, new BigDecimal("150000"), null);
    }

    private static CandidatePlace hotel(String id, String name, double lat, double lng) {
        return new CandidatePlace(id, name, "khách sạn, nhà nghỉ", "HOTEL", "Lâm Đồng", "Phường 3, Đà Lạt", "",
                "00:00-23:59", lat, lng, BigDecimal.ZERO, null);
    }

    private static PlanActivity act(String start, String end, CandidatePlace c) {
        return new PlanActivity("X", start, end, c.placeId(), c.name(), 0L, "r");
    }

    private static List<String> names(AiItineraryPlan plan, int day) {
        return plan.days().get(day).activities().stream().map(PlanActivity::placeName).toList();
    }

    @Test
    void administrativeNamesAreRecognisedButEateriesAreNot() {
        assertThat(PlanQualityGuard.isAdministrativeName("Thành phố Đà Lạt", "Lâm Đồng")).isTrue();
        assertThat(PlanQualityGuard.isAdministrativeName("Đà Lạt", "Đà Lạt")).isTrue();
        assertThat(PlanQualityGuard.isAdministrativeName("Quận Sơn Trà", "Đà Nẵng")).isTrue();
        assertThat(PlanQualityGuard.isAdministrativeName("Quán Bà Tú Lan", "Hà Giang")).isFalse();
        assertThat(PlanQualityGuard.isAdministrativeName("Hồ Xuân Hương", "Đà Lạt")).isFalse();
        assertThat(PlanQualityGuard.isGenericStay("Khách sạn / Nhà nghỉ khu vực Thành phố Đà Nẵng")).isTrue();
    }

    @Test
    void duplicateNameKeepsTheCopyWithOpeningHours() {
        CandidatePlace oldSeed = new CandidatePlace("seed-place-nha-vuong", "Dinh thự họ Vương", "bảo tàng", "MUSEUM",
                "Hà Giang", "Sà Phìn, Đồng Văn", "", null, null, null, new BigDecimal("20000"), null);
        CandidatePlace checked = new CandidatePlace("VNT-DEST-184", "Dinh thự họ Vương", "di tích lịch sử", "HISTORIC_SITE",
                "Hà Giang", "Sà Phìn, Đồng Văn", "", "07:00-17:00", 23.2207, 105.2532, new BigDecimal("30000"), null);

        List<CandidatePlace> out = PlanQualityGuard.cleanCandidates(List.of(oldSeed, checked), "Hà Giang", 1);

        assertThat(out).singleElement().extracting(CandidatePlace::placeId).isEqualTo("VNT-DEST-184");
    }

    @Test
    void cleanCandidatesDropsCityNamesPlaceholdersDuplicateNamesAndSharedPoints() {
        List<CandidatePlace> in = List.of(
                sight("c1", "Thành phố Đà Lạt", 11.94, 108.45),
                sight("s1", "Làng rau Trà Quế", 15.880, 108.332),
                sight("s2", "Làng ẩm thực Trà Quế", 15.8801, 108.3321),
                sight("s3", "Làng rau Trà Quế", 15.90, 108.30),
                hotel("h0", "Khách sạn / Nhà nghỉ khu vực Hội An", 15.88, 108.33),
                food("f1", "Quán Bà Tú Lan", 15.881, 108.332));

        List<CandidatePlace> out = PlanQualityGuard.cleanCandidates(in, "Hội An", 3);

        assertThat(out).extracting(CandidatePlace::placeId).containsExactly("s1", "f1");
    }

    @Test
    void repeatedSightIsReplacedByTheNearestUnusedSight() {
        CandidatePlace a = sight("s1", "Hồ Tuyền Lâm", 11.89, 108.42);
        CandidatePlace b = sight("s2", "Thác Datanla", 11.90, 108.45);
        CandidatePlace c = sight("s3", "Đồi chè Cầu Đất", 11.80, 108.55);
        AiItineraryPlan plan = new AiItineraryPlan("t", "s", List.of(
                new AiItineraryPlan.PlanDay(1, "d1", List.of(act("08:00", "10:00", a))),
                new AiItineraryPlan.PlanDay(2, "d2", List.of(act("08:00", "10:00", b), act("10:30", "12:00", a)))),
                0L, List.of());

        AiItineraryPlan out = PlanQualityGuard.enforce(plan, List.of(a, b, c), "Đà Lạt", List.of());

        assertThat(names(out, 1)).containsExactly("Thác Datanla", "Đồi chè Cầu Đất");
    }

    @Test
    void restaurantsOnlyInMealSlotsWithoutRepeatsAndHotelsNotAsDaytimeStops() {
        CandidatePlace s1 = sight("s1", "Hồ Tuyền Lâm", 11.89, 108.42);
        CandidatePlace s2 = sight("s2", "Thác Datanla", 11.90, 108.45);
        CandidatePlace f1 = food("f1", "Quán nướng ngói Cu Đức", 11.95, 108.43);
        CandidatePlace f2 = food("f2", "Lẩu gà lá é Tao Ngộ", 11.94, 108.44);
        CandidatePlace h1 = hotel("h1", "Evelyn Hotel", 11.94, 108.44);
        AiItineraryPlan plan = new AiItineraryPlan("t", "s", List.of(
                new AiItineraryPlan.PlanDay(1, "d1", List.of(
                        act("09:00", "10:30", h1),
                        act("12:00", "15:00", f1),
                        act("15:30", "17:30", f1),
                        act("18:30", "20:00", f1)))),
                0L, List.of());

        AiItineraryPlan out = PlanQualityGuard.enforce(plan, List.of(s1, s2, f1, f2, h1), "Đà Lạt", List.of());

        List<PlanActivity> acts = out.days().get(0).activities();
        assertThat(acts).extracting(PlanActivity::placeName)
                .containsExactly("Hồ Tuyền Lâm", "Quán nướng ngói Cu Đức", "Thác Datanla", "Lẩu gà lá é Tao Ngộ");
        // the 3-hour lunch is cut to 90 minutes
        assertThat(acts.get(1).endTime()).isEqualTo("13:30");
    }

    @Test
    void mealWindows() {
        assertThat(PlanQualityGuard.inMealWindow(LocalTime.of(7, 0))).isTrue();
        assertThat(PlanQualityGuard.inMealWindow(LocalTime.of(12, 0))).isTrue();
        assertThat(PlanQualityGuard.inMealWindow(LocalTime.of(15, 30))).isFalse();
        assertThat(PlanQualityGuard.inMealWindow(LocalTime.of(18, 30))).isTrue();
    }
}
