package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** An idle session is filled with the nearest place within 5 km, else within 10 km, never farther. */
class IdleFillRadiusTest {

    private static CandidatePlace sight(String id, String name, double lat, double lng) {
        return new CandidatePlace(id, name, "điểm tham quan", "ATTRACTION", "Lâm Đồng", name, "", null, lat, lng,
                BigDecimal.ZERO, null);
    }

    private static List<AiItineraryPlan.PlanActivity> lakeMorning() {
        List<AiItineraryPlan.PlanActivity> s = new ArrayList<>();
        s.add(new AiItineraryPlan.PlanActivity("MORNING", "07:30", "09:00", "lake", "Hồ Tuyền Lâm", 0L, "",
                null, "ATTRACTION", 11.891, 108.425));
        return s;
    }

    @Test
    void widensToTenKilometresWhenNothingIsWithinFive() {
        List<AiItineraryPlan.PlanActivity> session = lakeMorning();
        // ~6.3 km and ~25 km away
        List<CandidatePlace> candidates = List.of(
                sight("market", "Chợ Đà Lạt", 11.943, 108.437),
                sight("far", "Đồi chè Cầu Đất", 11.830, 108.560));
        FixedSlotScheduleHelper.fillIdleWindow(session, 255, candidates, new HashSet<>(), "Đà Lạt");
        assertThat(session).extracting(AiItineraryPlan.PlanActivity::placeName).contains("Chợ Đà Lạt")
                .doesNotContain("Đồi chè Cầu Đất");
    }

    @Test
    void keepsTheFiveKilometreLimitWhenACloserPlaceExists() {
        List<AiItineraryPlan.PlanActivity> session = lakeMorning();
        List<CandidatePlace> candidates = List.of(
                sight("near", "Thiền viện Trúc Lâm", 11.900, 108.433),
                sight("market", "Chợ Đà Lạt", 11.943, 108.437));
        FixedSlotScheduleHelper.fillIdleWindow(session, 200, candidates, new HashSet<>(), "Đà Lạt");
        assertThat(session.get(1).placeName()).isEqualTo("Thiền viện Trúc Lâm");
    }
}
