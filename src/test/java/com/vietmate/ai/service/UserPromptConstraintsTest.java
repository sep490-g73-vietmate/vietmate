package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.itinerary.entity.TripTravelStyle;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UserPromptConstraintsTest {

    private static List<CandidatePlace> sampleCandidates() {
        return List.of(
                new CandidatePlace("dl_01", "Chùa Linh Phước", "chùa, đền, nhà thờ", "RELIGIOUS_SITE", "Lâm Đồng",
                        "Trại Mát, Đà Lạt", "Ngôi chùa cổ khảm sành", "07:00-17:30", 11.9442, 108.4998, BigDecimal.ZERO, new BigDecimal("4.7")),
                new CandidatePlace("dl_02", "Quảng trường Lâm Viên", "điểm tham quan", "ATTRACTION", "Lâm Đồng",
                        "Phường 1, Đà Lạt", "Biểu tượng hoa dã quỳ", "06:00-22:00", 11.9404, 108.4368, BigDecimal.ZERO, new BigDecimal("4.6")),
                new CandidatePlace("dl_03", "Vườn hoa Thành phố", "công viên", "PARK", "Lâm Đồng",
                        "Phường 8, Đà Lạt", "Vườn hoa lớn", "07:00-18:00", 11.9488, 108.4480, new BigDecimal("100000"), new BigDecimal("4.5")),
                new CandidatePlace("dl_04", "Nhà hàng Cơm Niêu Hương Việt", "nhà hàng, quán ăn", "RESTAURANT", "Lâm Đồng",
                        "Phường 1, Đà Lạt", "Cơm niêu gia đình", "10:00-21:00", 11.9420, 108.4400, new BigDecimal("150000"), new BigDecimal("4.5")),
                new CandidatePlace("dl_05", "Lẩu gà lá é Tao Ngộ", "nhà hàng, quán ăn", "RESTAURANT", "Lâm Đồng",
                        "Phường 3, Đà Lạt", "Đặc sản Đà Lạt", "10:00-22:00", 11.9390, 108.4450, new BigDecimal("200000"), new BigDecimal("4.7"))
        );
    }

    @Test
    void parseExtractsStart11hEnd16hExclusionAndRelaxedStyle() {
        UserPromptConstraints c = UserPromptConstraints.parse(
                "Tôi muốn bắt đầu lúc 11h, ngày cuối kết thúc trước 16h30, đi thư thả cùng trẻ nhỏ, không đi chùa");

        assertThat(c.earliestStart()).isEqualTo(LocalTime.of(11, 0));
        // "bắt đầu lúc 11h" without a day number means every day (Bắc 26/11); arrival times only Day 1
        assertThat(c.applyStartToAllDays()).isTrue();
        assertThat(c.earliestStartForDay(1, 3, null)).contains(LocalTime.of(11, 0));
        assertThat(c.earliestStartForDay(2, 3, null)).contains(LocalTime.of(11, 0));
        UserPromptConstraints arrival = UserPromptConstraints.parse("Máy bay hạ cánh lúc 13h");
        assertThat(arrival.earliestStartForDay(1, 3, null)).contains(LocalTime.of(13, 0));
        assertThat(arrival.earliestStartForDay(2, 3, null)).isEmpty();
        assertThat(UserPromptConstraints.parse("10 giờ mới bắt đầu").earliestStartForDay(3, 3, null))
                .contains(LocalTime.of(10, 0));
        assertThat(UserPromptConstraints.parse("mỗi ngày 10h mới đi").startSpecificDay()).isNull();
        // On single-day regenerate of Day 2, "bắt đầu lúc 11h" targets Day 2 directly
        assertThat(c.earliestStartForDay(2, 3, 2)).contains(LocalTime.of(11, 0));

        assertThat(c.latestEnd()).isEqualTo(LocalTime.of(16, 30));
        assertThat(c.latestEndForDay(3, 3, null)).contains(LocalTime.of(16, 30));
        assertThat(c.inferredStyle()).isEqualTo(TripTravelStyle.RELAXED);
        assertThat(c.excludedKeywords()).contains("chùa");

        List<CandidatePlace> filtered = c.filterCandidates(sampleCandidates());
        assertThat(filtered).extracting(CandidatePlace::placeId).doesNotContain("dl_01");
    }

    @Test
    void enforceOnPlanShiftsHabitual0800ModelOutputTo1100AndTrimsExcessStops() {
        UserPromptConstraints c = UserPromptConstraints.parse("Tôi muốn bắt đầu lúc 11h và kết thúc trước 17h");

        // Model habitually generated 08:00..20:30 despite prompt
        AiItineraryPlan habitualModelPlan = new AiItineraryPlan(
                "Đà Lạt 1 ngày",
                "Tóm tắt",
                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                        new AiItineraryPlan.PlanActivity("MORNING", "08:00", "09:30", "dl_02", "Quảng trường Lâm Viên", 0L, "Sáng"),
                        new AiItineraryPlan.PlanActivity("AFTERNOON", "11:30", "12:45", "dl_04", "Nhà hàng Cơm Niêu Hương Việt", 300000L, "Trưa"),
                        new AiItineraryPlan.PlanActivity("AFTERNOON", "14:00", "15:45", "dl_03", "Vườn hoa Thành phố", 200000L, "Chiều"),
                        new AiItineraryPlan.PlanActivity("EVENING", "18:30", "20:00", "dl_05", "Lẩu gà lá é Tao Ngộ", 400000L, "Tối")
                ))),
                900000L,
                List.of()
        );

        AiItineraryPlan enforced = c.enforceOnPlan(habitualModelPlan, 1, null, sampleCandidates());
        List<AiItineraryPlan.PlanActivity> acts = enforced.days().get(0).activities();

        assertThat(acts).isNotEmpty();
        LocalTime firstStart = LocalTime.parse(acts.get(0).startTime());
        LocalTime lastEnd = LocalTime.parse(acts.get(acts.size() - 1).endTime());
        assertThat(firstStart).isAfterOrEqualTo(LocalTime.of(11, 0));
        assertThat(lastEnd).isBeforeOrEqualTo(LocalTime.of(17, 0));
    }

    @Test
    void parseEveryDayLateStartAppliesToAllDays() {
        UserPromptConstraints c = UserPromptConstraints.parse("Mỗi ngày dậy muộn bắt đầu từ 10h30");
        assertThat(c.applyStartToAllDays()).isTrue();
        assertThat(c.earliestStartForDay(1, 3, null)).contains(LocalTime.of(10, 30));
        assertThat(c.earliestStartForDay(2, 3, null)).contains(LocalTime.of(10, 30));
        assertThat(c.earliestStartForDay(3, 3, null)).contains(LocalTime.of(10, 30));
    }
}
