package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.ai.dto.RegenerateScope;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class AiPromptBuilderTest {

    private List<CandidatePlace> sampleCandidates() {
        return List.of(
                new CandidatePlace("dl_01", "Quảng trường Lâm Viên", "điểm tham quan", "ATTRACTION", "Lâm Đồng",
                        "Đà Lạt", "Biểu tượng hoa dã quỳ", "06:00-22:00", 11.9404, 108.4368, BigDecimal.ZERO, new BigDecimal("4.6")),
                new CandidatePlace("dl_02", "Vườn hoa Thành phố", "công viên", "PARK", "Lâm Đồng",
                        "Đà Lạt", "Vườn hoa lớn", "07:00-18:00", 11.9488, 108.4480, new BigDecimal("100000"), new BigDecimal("4.5")),
                new CandidatePlace("dl_03", "Nhà hàng Cơm Niêu Hương Việt", "nhà hàng, quán ăn", "RESTAURANT", "Lâm Đồng",
                        "Đà Lạt", "Cơm niêu gia đình", "10:00-21:00", 11.9420, 108.4400, new BigDecimal("150000"), new BigDecimal("4.4")),
                new CandidatePlace("dl_04", "Lẩu gà lá é Tao Ngộ", "nhà hàng, quán ăn", "RESTAURANT", "Lâm Đồng",
                        "Đà Lạt", "Đặc sản Đà Lạt", "10:00-22:00", 11.9390, 108.4450, new BigDecimal("200000"), new BigDecimal("4.7"))
        );
    }

    @Test
    void buildUserPromptMatchesFinetuneFormat() {
        String prompt = AiPromptBuilder.buildUserPrompt(
                "Chuyến Đà Lạt 1 ngày cho 2 người", 1, 2000000L, sampleCandidates());

        assertThat(prompt)
                .contains("Yêu cầu của khách: Chuyến Đà Lạt 1 ngày cho 2 người")
                .contains("Số ngày: 1. Ngân sách: 2000000 VND")
                .contains("Danh sách địa điểm ứng viên (JSON):")
                .contains("\"place_id\":\"dl_01\"");
    }

    @Test
    void validatePlanAcceptsValidGroundedPlan() {
        AiItineraryPlan plan = new AiItineraryPlan(
                "Đà Lạt 1 ngày",
                "Lịch trình 1 ngày khám phá Đà Lạt",
                List.of(new AiItineraryPlan.PlanDay(1, "Trung tâm Đà Lạt", List.of(
                        new AiItineraryPlan.PlanActivity("MORNING", "08:00", "09:30", "dl_01", "Quảng trường Lâm Viên", 0L, "Check-in buổi sáng"),
                        new AiItineraryPlan.PlanActivity("AFTERNOON", "12:00", "13:15", "dl_03", "Nhà hàng Cơm Niêu Hương Việt", 300000L, "Ăn trưa"),
                        new AiItineraryPlan.PlanActivity("AFTERNOON", "14:00", "16:00", "dl_02", "Vườn hoa Thành phố", 200000L, "Tham quan chiều"),
                        new AiItineraryPlan.PlanActivity("EVENING", "18:00", "19:30", "dl_04", "Lẩu gà lá é Tao Ngộ", 400000L, "Ăn tối")
                ))),
                900000L,
                List.of("Mang áo ấm")
        );

        List<String> errors = AiPromptBuilder.validatePlan(plan, 1, 2000000L, "NORMAL", sampleCandidates());
        assertThat(errors).isEmpty();
    }

    @Test
    void validatePlanDetectsUngroundedPlaceAndTimeOverlapAndOverBudget() {
        AiItineraryPlan plan = new AiItineraryPlan(
                "Đà Lạt lỗi",
                "Summary",
                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                        new AiItineraryPlan.PlanActivity("MORNING", "09:00", "11:00", "dl_01", "Quảng trường Lâm Viên", 600000L, "Sáng"),
                        new AiItineraryPlan.PlanActivity("MORNING", "10:00", "11:15", "dl_02", "Vườn hoa Thành phố", 600000L, "Trùng giờ"),
                        new AiItineraryPlan.PlanActivity("AFTERNOON", "13:00", "14:00", "fake_id", "Địa điểm bịa", 600000L, "Bịa")
                ))),
                1200000L,
                List.of()
        );

        List<String> errors = AiPromptBuilder.validatePlan(plan, 1, 800000L, "RELAXED", sampleCandidates());
        assertThat(errors).anyMatch(e -> e.contains("not a candidate"));
        assertThat(errors).anyMatch(e -> e.contains("overlaps the previous activity"));
        assertThat(errors).anyMatch(e -> e.contains("over budget"));
    }

    @Test
    void enrichWithCandidatesFillsCoordinatesAndRecalculatesTotal() {
        AiItineraryPlan raw = new AiItineraryPlan(
                "Đà Lạt", "Tóm tắt",
                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                        new AiItineraryPlan.PlanActivity("MORNING", "08:00", "09:30", "dl_02", "Vườn hoa Thành phố", 200000L, "Tham quan")
                ))),
                0L, List.of()
        );

        AiItineraryPlan enriched = AiPromptBuilder.enrichWithCandidates(raw, sampleCandidates());
        AiItineraryPlan.PlanActivity act = enriched.days().get(0).activities().get(0);
        assertThat(act.placeName()).isEqualTo("Vườn hoa Thành phố");
        assertThat(act.latitude()).isEqualTo(11.9488);
        assertThat(act.longitude()).isEqualTo(108.4480);
        assertThat(act.estimatedCost()).isEqualTo(200000L);
        assertThat(enriched.totalEstimatedCost()).isEqualTo(200000L);
    }

    @Test
    void buildRegeneratePromptIncludesLockedActivitiesAndScope() {
        String prompt = AiPromptBuilder.buildRegeneratePrompt(
                "Đà Lạt", 2, RegenerateScope.MORNING.name(), RegenerateScope.MORNING.label(),
                500000L, "BALANCED", "Cà phê", "Tránh nắng",
                List.of("07:30-08:30 Quảng trường Lâm Viên"), sampleCandidates());

        assertThat(prompt)
                .contains("Ngày 2 tại Đà Lạt")
                .contains("MORNING")
                .contains("07:30-08:30 Quảng trường Lâm Viên");
    }

    @Test
    void fallbackPlanPrioritizesRealWorldTrainDraftsFrom561OnwardsThenEarlierDraftsThenHeuristic() {
        // 1. Tier 1 (>= 561.json real-world tours): Hà Nội 1-day should match scenario 561+ (e.g. Văn Miếu / Hồ Hoàn Kiếm)
        Set<String> realTourPlaceIds = TrainDraftFallbackCatalog.realTourEntries().stream()
                .filter(e -> "ha noi".equals(TrainDraftFallbackCatalog.stripPlain(e.province())))
                .flatMap(e -> e.plan().days().stream())
                .flatMap(d -> d.activities().stream())
                .map(AiItineraryPlan.PlanActivity::placeId)
                .collect(java.util.stream.Collectors.toSet());
        assertThat(realTourPlaceIds).isNotEmpty();

        AiItineraryPlan hnPlan = AiPromptBuilder.buildGroundedFallbackPlan(
                "Đi Hà Nội 1 ngày khám phá lịch sử và ẩm thực", "Hà Nội", 1, 3_000_000L, "NORMAL", sampleCandidates());
        assertThat(hnPlan.days()).hasSize(1);
        assertThat(hnPlan.days().get(0).activities()).isNotEmpty();
        assertThat(hnPlan.days().get(0).activities().get(0).placeId()).isIn(realTourPlaceIds);

        // 2. Tier 2 (< 561.json curated drafts): Điện Biên has drafts in 1..560 but none in 561+
        AiItineraryPlan dbPlan = AiPromptBuilder.buildGroundedFallbackPlan(
                "Đi Điện Biên 2 ngày tìm hiểu lịch sử", "Điện Biên", 2, 5_000_000L, "NORMAL", sampleCandidates());
        assertThat(dbPlan.days()).hasSize(2);
        assertThat(dbPlan.days().get(0).activities()).isNotEmpty();
        assertThat(dbPlan.days().get(0).activities().get(0).placeId()).startsWith("VNT-");

        // 3. Tier 3 (Heuristic fallback): synthetic destination absent from train-draft uses candidates without 20:30 daytime sights
        AiItineraryPlan customPlan = AiPromptBuilder.buildGroundedFallbackPlan(
                "Đi Đảo Xa 1 ngày", "Đảo Xa Lạ", 1, 2_000_000L, "ADVENTUROUS", sampleCandidates());
        assertThat(customPlan.days()).hasSize(1);
        assertThat(customPlan.days().get(0).activities()).allSatisfy(a -> {
            if ("dl_01".equals(a.placeId()) || "dl_02".equals(a.placeId())) {
                assertThat(AiPromptBuilder.minutes(a.endTime())).isLessThanOrEqualTo(17 * 60 + 30);
            }
        });
    }
}
