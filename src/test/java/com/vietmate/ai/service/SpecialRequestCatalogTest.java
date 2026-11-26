package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.itinerary.entity.TripTravelStyle;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for Việc 1 (SpecialRequestCatalog: fixed codes, conflict blocking, AI prompt,
 * RAG pre-filtering/ranking, and post-AI consecutive-stairs & grounding enforcement)
 * and Việc 2 metadata/normalization components.
 */
class SpecialRequestCatalogTest {

    @Test
    void validateAndNormalizeAcceptsValidCodesAndRejectsUnknownCode() {
        List<String> valid = SpecialRequestCatalog.validateAndNormalize(
                List.of("elderly", "kids", "vegetarian", "elderly", "  indoor_rain  "));
        assertThat(valid).containsExactly("elderly", "kids", "vegetarian", "indoor_rain");

        assertThatThrownBy(() -> SpecialRequestCatalog.validateAndNormalize(List.of("elderly", "unknown_magic_code")))
                .isInstanceOf(AiRuleException.class)
                .hasMessageContaining("Mã yêu cầu đặc biệt không hợp lệ");
    }

    @Test
    void validateAndNormalizeBlocksMutuallyExclusiveBudgetAndWheelchairMotorbike() {
        assertThatThrownBy(() -> SpecialRequestCatalog.validateAndNormalize(List.of("budget_saving", "budget_luxury")))
                .isInstanceOf(AiRuleException.class)
                .hasMessageContaining("mâu thuẫn");

        assertThatThrownBy(() -> SpecialRequestCatalog.validateAndNormalize(List.of("wheelchair", "motorbike")))
                .isInstanceOf(AiRuleException.class)
                .hasMessageContaining("mâu thuẫn");

        // Soft warning (elderly + nightlife) is allowed with warning message
        List<String> soft = SpecialRequestCatalog.validateAndNormalize(List.of("elderly", "nightlife"));
        assertThat(soft).containsExactly("elderly", "nightlife");
        assertThat(SpecialRequestCatalog.detectWarnings(soft)).isNotEmpty();
    }

    @Test
    void toPromptDirectiveAndInferredStyleReflectSelectedCodes() {
        List<String> codes = List.of("elderly", "vegetarian", "long_noon_rest");
        String directive = SpecialRequestCatalog.toPromptDirective(codes);

        assertThat(directive)
                .contains("Có người già")
                .contains("Ăn chay")
                .contains("12:00–14:00");
        assertThat(SpecialRequestCatalog.inferredTravelStyle(codes)).isEqualTo(TripTravelStyle.RELAXED);
        assertThat(SpecialRequestCatalog.hasLongNoonRest(codes)).isTrue();
    }

    @Test
    void passesRagPreFilterFiltersSteepForWheelchairAndSeafoodForAllergy() {
        CandidatePlace steepCave = new CandidatePlace(
                "p_cave", "Động Huyền Không Ngũ Hành Sơn", "thiên nhiên", "NATURE", "Đà Nẵng",
                "Ngũ Hành Sơn, Đà Nẵng", "Hang động leo bậc thang đá cao", "07:00-17:30",
                16.003, 108.263, new BigDecimal("40000"), new BigDecimal("4.6"));
        CandidatePlace cableCarPark = new CandidatePlace(
                "p_bana", "Khu du lịch Sun World Bà Nà Hills", "khu du lịch", "TOURIST_AREA", "Đà Nẵng",
                "Hòa Vang, Đà Nẵng", "Khu du lịch có cáp treo hiện đại", "07:00-21:00",
                15.997, 107.988, new BigDecimal("850000"), new BigDecimal("4.8"));
        CandidatePlace flatMuseum = new CandidatePlace(
                "p_museum", "Bảo tàng Điêu khắc Chăm Đà Nẵng", "bảo tàng", "MUSEUM", "Đà Nẵng",
                "Hải Châu, Đà Nẵng", "Bảo tàng trung tâm bằng phẳng", "07:30-17:00",
                16.060, 108.223, new BigDecimal("60000"), new BigDecimal("4.7"));
        CandidatePlace seafoodRest = new CandidatePlace(
                "r_seafood", "Nhà hàng Hải sản Bé Mặn", "nhà hàng, quán ăn", "RESTAURANT", "Đà Nẵng",
                "Sơn Trà, Đà Nẵng", "Hải sản tươi sống", "09:00-22:30",
                16.070, 108.245, BigDecimal.ZERO, new BigDecimal("4.5"));

        // Wheelchair rejects steep cave without cable car, keeps museum & cable-car resort
        assertThat(SpecialRequestCatalog.passesRagPreFilter(steepCave, null, List.of("wheelchair"))).isFalse();
        assertThat(SpecialRequestCatalog.passesRagPreFilter(cableCarPark, null, List.of("wheelchair"))).isTrue();
        assertThat(SpecialRequestCatalog.passesRagPreFilter(flatMuseum, null, List.of("wheelchair"))).isTrue();

        // Budget saving rejects > 500k ticket venue
        assertThat(SpecialRequestCatalog.passesRagPreFilter(cableCarPark, null, List.of("budget_saving"))).isFalse();
        assertThat(SpecialRequestCatalog.passesRagPreFilter(flatMuseum, null, List.of("budget_saving"))).isTrue();

        // Seafood allergy rejects dedicated seafood restaurant
        assertThat(SpecialRequestCatalog.passesRagPreFilter(seafoodRest, null, List.of("allergy_seafood"))).isFalse();
    }

    @Test
    void postAiEnforcePreventsConsecutiveSteepStopsForElderlyAndExtendsLongNoonRest() {
        List<CandidatePlace> pool = List.of(
                new CandidatePlace("s_steep1", "Ngũ Hành Sơn", "thiên nhiên", "NATURE", "Đà Nẵng",
                        "Ngũ Hành Sơn, Đà Nẵng", "Núi đá vôi nhiều bậc thang", "07:00-17:30",
                        16.003, 108.263, new BigDecimal("40000"), new BigDecimal("4.7")),
                new CandidatePlace("s_steep2", "Đỉnh Bàn Cờ Núi Sơn Trà", "thiên nhiên", "NATURE", "Đà Nẵng",
                        "Sơn Trà, Đà Nẵng", "Đỉnh núi leo dốc", "07:00-18:00",
                        16.118, 108.275, BigDecimal.ZERO, new BigDecimal("4.7")),
                new CandidatePlace("s_flat1", "Bảo tàng Điêu khắc Chăm", "bảo tàng", "MUSEUM", "Đà Nẵng",
                        "Hải Châu, Đà Nẵng", "Không gian văn hóa bằng phẳng", "07:30-17:00",
                        16.060, 108.223, new BigDecimal("60000"), new BigDecimal("4.7")),
                new CandidatePlace("r_veg", "Quán Chay Hương Sen", "nhà hàng, quán ăn", "RESTAURANT", "Đà Nẵng",
                        "Hải Châu, Đà Nẵng", "Cơm chay thanh đạm", "08:00-21:00",
                        16.062, 108.220, BigDecimal.ZERO, new BigDecimal("4.6"))
        );

        AiItineraryPlan rawPlan = new AiItineraryPlan(
                "Đà Nẵng 1 ngày",
                "Tóm tắt",
                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                        new AiItineraryPlan.PlanActivity("MORNING", "08:30", "10:00", "s_steep1", "Ngũ Hành Sơn",
                                40000L, "Tham quan", "Đà Nẵng", "NATURE", 16.003, 108.263),
                        new AiItineraryPlan.PlanActivity("AFTERNOON", "14:00", "16:00", "s_steep2", "Đỉnh Bàn Cờ Núi Sơn Trà",
                                0L, "Leo núi tiếp", "Đà Nẵng", "NATURE", 16.118, 108.275)
                ))),
                40000L,
                List.of()
        );

        AiItineraryPlan checked = SpecialRequestCatalog.enforceOnPlan(
                rawPlan, List.of("elderly", "long_noon_rest"), pool, "Đà Nẵng");

        // Second consecutive steep stop must be swapped to the flat museum
        List<AiItineraryPlan.PlanActivity> acts = checked.days().get(0).activities();
        assertThat(acts).hasSize(2);
        assertThat(acts.get(0).placeId()).isEqualTo("s_steep1");
        assertThat(acts.get(1).placeId()).isEqualTo("s_flat1");

        // Long noon rest sets Lunch window to 12:00-14:00 and pushes afternoon sight >= 14:15
        AiItineraryPlan scheduled = FixedSlotScheduleHelper.enforceFixedMealAndLodgingSlots(
                checked, "Đà Nẵng", 1, 0, UserPromptConstraints.NONE, null, "ALL_TRIP", pool, true);
        AiItineraryPlan.PlanActivity lunchSlot = scheduled.days().get(0).activities().stream()
                .filter(a -> FixedSlotScheduleHelper.PENDING_MEAL_LUNCH.equals(a.placeId()))
                .findFirst()
                .orElseThrow();
        assertThat(lunchSlot.startTime()).isEqualTo("12:00");
        assertThat(lunchSlot.endTime()).isEqualTo("14:00");
    }

    @Test
    void strictGroundingGuardReplacesHallucinatedPlaceNotInCandidatePool() {
        List<CandidatePlace> ragPool = List.of(
                new CandidatePlace("hue_01", "Đại Nội Huế", "di tích lịch sử", "HISTORIC_SITE", "Huế",
                        "Thành phố Huế, Huế", "Hoàng thành", "07:00-17:30",
                        16.469, 107.578, new BigDecimal("200000"), new BigDecimal("4.9")),
                new CandidatePlace("hue_02", "Chùa Thiên Mụ", "chùa, đền, nhà thờ", "RELIGIOUS_SITE", "Huế",
                        "Hương Hòa, Thành phố Huế, Huế", "Chùa cổ bên sông Hương", "07:00-18:00",
                        16.453, 107.545, BigDecimal.ZERO, new BigDecimal("4.8"))
        );

        AiItineraryPlan hallucinatedPlan = new AiItineraryPlan(
                "Huế 1 ngày",
                "Tóm tắt",
                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                        new AiItineraryPlan.PlanActivity("MORNING", "08:30", "10:30", "hue_01", "Đại Nội Huế",
                                200000L, "Tham quan", "Huế", "HISTORIC_SITE", 16.469, 107.578),
                        new AiItineraryPlan.PlanActivity("AFTERNOON", "14:00", "16:00", "FAKE_ID_999",
                                "Lâu đài Sao Hỏa Không Tồn Tại", 500000L, "Bịa đặt", "Huế", "ATTRACTION", null, null)
                ))),
                700000L,
                List.of()
        );

        AiItineraryPlan grounded = PlanQualityGuard.enforce(hallucinatedPlan, ragPool, "Huế", List.of());
        assertThat(grounded.days().get(0).activities())
                .extracting(AiItineraryPlan.PlanActivity::placeId)
                .containsExactly("hue_01", "hue_02")
                .doesNotContain("FAKE_ID_999");
    }

    @Test
    void structuredMetadataKeepsMissingFieldsNullAndMarksInferredAttributesExplicitly() {
        CandidatePlace sparsePlace = new CandidatePlace(
                "VNT-TEST-1", "Bảo tàng Mỹ thuật Cung đình Huế", "bảo tàng", "MUSEUM", "Huế",
                "Huế", null, null, null, null, null, null);
        PlaceDocument doc = PlaceMetadataExtractor.fromCandidate(sparsePlace);

        // Missing fields must NOT be fabricated
        assertThat(doc.cityOrDistrict()).isNull();
        assertThat(doc.openHours()).isNull();
        assertThat(doc.latitude()).isNull();
        assertThat(doc.longitude()).isNull();
        assertThat(doc.ticketPrice()).isNull();
        assertThat(doc.priceTier()).isNull();
        assertThat(doc.rating()).isNull();
        assertThat(doc.suggestedDurationMinutes()).isNull();
        assertThat(doc.explicitAttributes()).isEmpty();

        // Inferred fields are populated and explicitly flagged as INFERRED
        assertThat(doc.inferredDurationMinutes()).isEqualTo(90);
        assertThat(doc.inferredAttributes()).contains("indoor", "suitable_elderly", "wheelchair_accessible");
        assertThat(doc.isAttributeInferred("indoor")).isTrue();
        assertThat(doc.toStructuredPayload()).containsEntry("attribute_source", "INFERRED");
        assertThat(doc.toStructuredPayload()).doesNotContainKey("open_hours");
        assertThat(doc.toStructuredPayload()).doesNotContainKey("latitude");
    }

    @Test
    void vietnameseNormalizerHandlesUnaccentedAbbreviationsAndMultiSpellingAliases() {
        assertThat(VietnameseTextNormalizer.normalizeAndExpand("kdl ba na dn"))
                .contains("khu du lịch")
                .contains("đà nẵng")
                .contains("bà nà hills");

        assertThat(VietnameseTextNormalizer.normalizeAndExpand("qui nhon ky co eo gio"))
                .contains("quy nhơn")
                .contains("kỳ co")
                .contains("eo gió");

        assertThat(VietnameseTextNormalizer.canonicalPlaceKey("Khu du lịch Sun World Bà Nà Hills"))
                .isEqualTo(VietnameseTextNormalizer.canonicalPlaceKey("Ba Na Hills"));
    }
}
