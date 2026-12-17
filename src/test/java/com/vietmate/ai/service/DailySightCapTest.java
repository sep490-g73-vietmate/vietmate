package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** DEF-91: the idle-session filler respects the daily sight limit of the special requests. */
class DailySightCapTest {

    private static CandidatePlace sight(String id, String name, double lat, double lng) {
        return new CandidatePlace(id, name, "điểm tham quan", "ATTRACTION", "Lâm Đồng", name, "", null, lat, lng,
                BigDecimal.ZERO, null);
    }

    private static AiItineraryPlan.PlanActivity stop(String id, String name) {
        return new AiItineraryPlan.PlanActivity("MORNING", "07:30", "09:00", id, name, 0L, "",
                null, "ATTRACTION", 11.941, 108.437);
    }

    private static List<CandidatePlace> nearby() {
        return List.of(sight("a", "Nhà thờ Đà Lạt", 11.936, 108.437), sight("b", "Vườn hoa Đà Lạt", 11.948, 108.448),
                sight("c", "Quảng trường Lâm Viên", 11.938, 108.444), sight("d", "Ga Đà Lạt", 11.942, 108.455));
    }

    @Test
    void dailyLimitFollowsTheSpecialRequests() {
        assertThat(SpecialRequestCatalog.maxSightsPerDay(List.of())).isEqualTo(6);
        assertThat(SpecialRequestCatalog.maxSightsPerDay(List.of("elderly", "nature"))).isEqualTo(3);
        assertThat(SpecialRequestCatalog.maxSightsPerDay(List.of("elderly", "relaxed_pace"))).isEqualTo(2);
    }

    @Test
    void elderlyDayKeepsAtMostThreeSightsWhenSessionsAreFilled() {
        List<AiItineraryPlan.PlanActivity> morning = new ArrayList<>(List.of(stop("x", "Hồ Xuân Hương")));
        List<AiItineraryPlan.PlanActivity> afternoon = new ArrayList<>(List.of(stop("y", "Dinh III Bảo Đại")));
        int cap = SpecialRequestCatalog.maxSightsPerDay(List.of("elderly"));
        var used = new HashSet<String>();

        FixedSlotScheduleHelper.fillIdleWindow(morning, 255, nearby(), used, "Đà Lạt",
                FixedSlotScheduleHelper.roomLeft(morning, cap, morning, afternoon));
        FixedSlotScheduleHelper.fillIdleWindow(afternoon, 300, nearby(), used, "Đà Lạt",
                FixedSlotScheduleHelper.roomLeft(afternoon, cap, morning, afternoon));

        assertThat(morning.size() + afternoon.size()).isEqualTo(3);
    }

    @Test
    void theEveningSightCountsTowardsTheDailyLimit() {
        List<AiItineraryPlan.PlanActivity> morning = new ArrayList<>(List.of(stop("x", "Hồ Xuân Hương")));
        List<AiItineraryPlan.PlanActivity> afternoon = new ArrayList<>(List.of(stop("y", "Vườn hoa Đà Lạt")));
        List<AiItineraryPlan.PlanActivity> evening = List.of(stop("z", "Chợ đêm Đà Lạt"));
        int cap = SpecialRequestCatalog.maxSightsPerDay(List.of("elderly"));
        FixedSlotScheduleHelper.fillIdleWindow(morning, 255, nearby(), new HashSet<>(), "Đà Lạt",
                FixedSlotScheduleHelper.roomLeft(morning, cap, morning, afternoon, evening));
        assertThat(morning).hasSize(1);
    }

    @Test
    void withoutLimitingRequestsEachSessionStillFillsUpToThree() {
        List<AiItineraryPlan.PlanActivity> morning = new ArrayList<>(List.of(stop("x", "Hồ Xuân Hương")));
        FixedSlotScheduleHelper.fillIdleWindow(morning, 400, nearby(), new HashSet<>(), "Đà Lạt",
                FixedSlotScheduleHelper.roomLeft(morning, 6, morning));
        assertThat(morning.size()).isEqualTo(3);
    }
}
