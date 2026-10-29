package com.vietmate.discovery.service;

import com.vietmate.discovery.dto.MatchResult;
import com.vietmate.discovery.dto.MatchResult.Outcome;
import com.vietmate.discovery.entity.MatchProfile;
import com.vietmate.discovery.entity.TripCriteriaView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** GBR-21: budget 30 %, style 25 %, interests 20 %, age 15 %, gender 10 %. */
class TripMatchingServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 25);
    private final TripMatchingService service = new TripMatchingService();

    private static TripCriteriaView criteria(Integer minAge, Integer maxAge, String gender, long minBudget, long maxBudget,
                                             String interests, String style) {
        return new TripCriteriaView(10L, minAge, maxAge, gender, BigDecimal.valueOf(minBudget), BigDecimal.valueOf(maxBudget),
                interests, style, 3);
    }

    private static MatchProfile profile(int age, String gender, long budget, String interests, String style) {
        return new MatchProfile(1L, TODAY.minusYears(age), null, gender, interests, BigDecimal.valueOf(budget), style);
    }

    @Test
    @DisplayName("Everything matches: 100 %")
    void perfectMatch() {
        MatchResult r = service.match(profile(25, "FEMALE", 5_000_000, "[\"Thiên nhiên\",\"Ẩm thực\"]", "BALANCED"),
                criteria(20, 30, "FEMALE", 4_000_000, 6_000_000, "thien nhien, am thuc", "BALANCED"), TODAY);

        assertThat(r.percent()).isEqualTo(100);
        assertThat(r.criteria()).extracting(MatchResult.Criterion::outcome).containsOnly(Outcome.MATCH);
        assertThat(r.criteria()).extracting(MatchResult.Criterion::weight).containsExactly(30, 25, 20, 15, 10);
    }

    @Test
    @DisplayName("Weighted sum: budget miss (30) and half style (12.5 of 25) gives 57.5 → 58 %")
    void weightedSum() {
        MatchResult r = service.match(profile(25, "MALE", 20_000_000, "Biển", "ADVENTUROUS"),
                criteria(20, 30, "MALE", 4_000_000, 6_000_000, "Biển", "BALANCED"), TODAY);

        // budget 0, style 0.5, interests 1, age 1, gender 1 → (0 + 12.5 + 20 + 15 + 10) / 100
        assertThat(r.percent()).isEqualTo(58);
    }

    @Test
    @DisplayName("Missing criteria are skipped and the other weights are scaled to 100 %")
    void normalisesMissingCriteria() {
        TripCriteriaView onlyStyle = new TripCriteriaView(10L, null, null, "ANY", null, null, null, "RELAXED", 2);
        MatchResult r = service.match(profile(40, "MALE", 1, null, "RELAXED"), onlyStyle, TODAY);

        assertThat(r.percent()).isEqualTo(100);
        assertThat(r.criteria()).filteredOn(c -> c.outcome() == Outcome.SKIPPED).hasSize(4);
    }

    @Test
    @DisplayName("No data to compare gives no score instead of 0 %")
    void unknownWhenNothingToCompare() {
        MatchResult r = service.match(null, null, TODAY);
        assertThat(r.known()).isFalse();
        assertThat(r.percent()).isNull();
    }

    @Test
    @DisplayName("Partial results: budget within 20 % of the range, age within 3 years, interest overlap")
    void partialResults() {
        // range 4 – 6 M (span 2 M, tolerance 400 k); 6.3 M is 300 k above → half. Age 33 vs max 30 → half.
        // interests: 1 of 2 → half.
        MatchResult r = service.match(profile(33, "FEMALE", 6_300_000, "Biển", "BALANCED"),
                criteria(20, 30, "ANY", 4_000_000, 6_000_000, "Biển, Núi", "BALANCED"), TODAY);

        assertThat(r.criteria()).extracting(MatchResult.Criterion::outcome)
                .containsExactly(Outcome.PARTIAL, Outcome.MATCH, Outcome.PARTIAL, Outcome.PARTIAL, Outcome.SKIPPED);
        // (15 + 25 + 10 + 7.5) / 90 = 63.9 %
        assertThat(r.percent()).isEqualTo(64);
    }

    @Test
    @DisplayName("Interests are read from JSON arrays or comma lists, ignoring accents and case")
    void interestParsing() {
        assertThat(TripMatchingService.parseList("[\"Ẩm thực\", \"Cà phê\"]")).containsExactly("am thuc", "ca phe");
        assertThat(TripMatchingService.parseList(" Đồi núi ;biển ")).containsExactly("doi nui", "bien");
        assertThat(TripMatchingService.parseList("[]")).isEmpty();
        assertThat(TripMatchingService.parseList(null)).isEmpty();
    }

    @Test
    @DisplayName("The old age column is used when there is no date of birth")
    void ageFallback() {
        MatchProfile old = new MatchProfile(1L, null, 50, null, null, null, null);
        MatchResult r = service.match(old, criteria(20, 30, "ANY", 0, 0, null, null), TODAY);
        assertThat(r.criteria().get(3).outcome()).isEqualTo(Outcome.MISS);
    }
}
