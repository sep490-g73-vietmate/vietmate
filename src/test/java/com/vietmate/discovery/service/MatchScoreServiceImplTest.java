package com.vietmate.discovery.service;

import com.vietmate.discovery.dto.MatchResult;
import com.vietmate.discovery.dto.MatchResult.Criterion;
import com.vietmate.discovery.dto.MatchResult.Outcome;
import com.vietmate.discovery.entity.MatchProfile;
import com.vietmate.discovery.entity.TripCriteriaView;
import com.vietmate.discovery.service.impl.MatchScoreServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** GBR-21 % phù hợp (W9 4.4): weights 30 / 25 / 20 / 15 / 10, criteria not set by the owner left out. */
class MatchScoreServiceImplTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 11);
    private final MatchScoreService service = new MatchScoreServiceImpl();

    private static TripCriteriaView criteria(Integer minAge, Integer maxAge, String gender, Long minBudget, Long maxBudget,
                                             String interests, String style) {
        return new TripCriteriaView(1L, minAge, maxAge, gender, minBudget == null ? null : BigDecimal.valueOf(minBudget),
                maxBudget == null ? null : BigDecimal.valueOf(maxBudget), interests, style, 3);
    }

    private static MatchProfile profile(Integer age, String gender, String interests, Long budget, String style) {
        return new MatchProfile(2L, null, age, gender, interests, budget == null ? null : BigDecimal.valueOf(budget), style);
    }

    private static Criterion criterion(MatchResult r, String key) {
        return r.criteria().stream().filter(c -> c.key().equals(key)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("GBR-21 example: budget 3.5M for 2 – 3M (67%), same style, 1 of 2 interests, no age or gender = 73%")
    void gbr21Example() {
        TripCriteriaView c = criteria(null, null, null, 2_000_000L, 3_000_000L, "[\"Thiên nhiên\",\"Ẩm thực\"]", "ADVENTUROUS");
        MatchProfile p = profile(25, "MALE", "[\"Thiên nhiên\"]", 3_500_000L, "ADVENTUROUS");

        MatchResult r = service.score(p, c, TODAY);

        assertThat(r.percent()).isEqualTo(73);
        assertThat(criterion(r, "budget").outcome()).isEqualTo(Outcome.PARTIAL);
        assertThat(criterion(r, "budget").detail()).contains("17%");
        assertThat(criterion(r, "style").outcome()).isEqualTo(Outcome.MATCH);
        assertThat(criterion(r, "interests").outcome()).isEqualTo(Outcome.PARTIAL);
        assertThat(criterion(r, "age").outcome()).isEqualTo(Outcome.SKIPPED);      // not in the denominator
        assertThat(criterion(r, "gender").outcome()).isEqualTo(Outcome.SKIPPED);
    }

    @Test
    @DisplayName("everything matches: 100%")
    void perfect() {
        TripCriteriaView c = criteria(20, 30, "FEMALE", 1_000_000L, 2_000_000L, "Biển, Ẩm thực", "RELAXED");
        MatchResult r = service.score(profile(25, "FEMALE", "ẩm thực, biển", 1_500_000L, "RELAXED"), c, TODAY);
        assertThat(r.percent()).isEqualTo(100);
        assertThat(r.criteria()).allMatch(k -> k.outcome() == Outcome.MATCH);
    }

    @Test
    @DisplayName("budget goes down linearly and is 0 when 50% or more outside the range; below the minimum too")
    void budgetLinear() {
        TripCriteriaView c = criteria(null, null, null, 2_000_000L, 3_000_000L, null, null);
        assertThat(service.score(profile(null, null, null, 3_000_000L, null), c, TODAY).percent()).isEqualTo(100);
        assertThat(service.score(profile(null, null, null, 3_750_000L, null), c, TODAY).percent()).isEqualTo(50);   // 25% above
        assertThat(service.score(profile(null, null, null, 4_500_000L, null), c, TODAY).percent()).isZero();        // 50% above
        assertThat(service.score(profile(null, null, null, 1_500_000L, null), c, TODAY).percent()).isEqualTo(50);   // 25% below
        assertThat(criterion(service.score(profile(null, null, null, 1_000_000L, null), c, TODAY), "budget").outcome())
                .isEqualTo(Outcome.MISS);
    }

    @Test
    @DisplayName("style, age and gender are all or nothing (no half points for neighbouring styles or close ages)")
    void allOrNothing() {
        TripCriteriaView c = criteria(20, 30, "MALE", null, null, null, "BALANCED");
        MatchResult r = service.score(profile(31, "FEMALE", null, null, "RELAXED"), c, TODAY);
        assertThat(r.percent()).isZero();
        assertThat(criterion(r, "style").outcome()).isEqualTo(Outcome.MISS);
        assertThat(criterion(r, "age").outcome()).isEqualTo(Outcome.MISS);
        assertThat(criterion(r, "gender").outcome()).isEqualTo(Outcome.MISS);
    }

    @Test
    @DisplayName("criteria the owner did not set are left out; nothing to compare gives no % instead of 0%")
    void leftOut() {
        TripCriteriaView onlyStyle = criteria(null, null, "ANY", null, null, null, "ADVENTUROUS");
        assertThat(service.score(profile(40, "MALE", "Leo núi", 9_000_000L, "ADVENTUROUS"), onlyStyle, TODAY).percent()).isEqualTo(100);
        assertThat(service.score(profile(40, "MALE", null, null, null), criteria(null, null, null, null, null, null, null), TODAY).known())
                .isFalse();
        assertThat(service.score(null, null, TODAY).known()).isFalse();
    }

    // ------------------------------------------------------------------ W11-3.4: budget range per person of the trip

    private static MatchScoreService.BudgetRange range(Long min, Long max) {
        return MatchScoreService.BudgetRange.of(min == null ? null : BigDecimal.valueOf(min), max == null ? null : BigDecimal.valueOf(max));
    }

    @Test
    @DisplayName("W11-3.4: no budget in the criteria -> the trip's range per person is used (BR-21 example 2 – 3M, 3.5M = 67%)")
    void tripRangeWhenCriteriaHaveNoBudget() {
        TripCriteriaView noBudget = criteria(null, null, null, null, null, null, null);
        MatchResult r = service.score(profile(null, null, null, 3_500_000L, null), noBudget, range(2_000_000L, 3_000_000L), TODAY);
        assertThat(r.percent()).isEqualTo(67);
        assertThat(criterion(r, "budget").outcome()).isEqualTo(Outcome.PARTIAL);
        assertThat(service.score(profile(null, null, null, 2_500_000L, null), null, range(2_000_000L, 3_000_000L), TODAY).percent())
                .isEqualTo(100);
    }

    @Test
    @DisplayName("W11-3.4: the owner's criteria budget wins over the trip's range")
    void criteriaBudgetWins() {
        TripCriteriaView c = criteria(null, null, null, 1_000_000L, 2_000_000L, null, null);
        assertThat(service.score(profile(null, null, null, 3_000_000L, null), c, range(2_500_000L, 3_000_000L), TODAY).percent())
                .isZero();   // 50% above the criteria range, although inside the trip's range
    }

    @Test
    @DisplayName("W11-3.4: no criteria budget and no trip budget -> budget left out; the 3-argument call has no trip range")
    void noRangeAtAll() {
        TripCriteriaView onlyStyle = criteria(null, null, null, null, null, null, "BALANCED");
        MatchResult r = service.score(profile(null, null, null, 9_000_000L, "BALANCED"), onlyStyle, null, TODAY);
        assertThat(criterion(r, "budget").outcome()).isEqualTo(Outcome.SKIPPED);
        assertThat(r.percent()).isEqualTo(100);
        assertThat(MatchScoreService.BudgetRange.of(null, null)).isNull();
    }
}
