package com.vietmate.discovery.service.impl;

import com.vietmate.discovery.dto.MatchResult;
import com.vietmate.discovery.dto.MatchResult.Criterion;
import com.vietmate.discovery.dto.MatchResult.Outcome;
import com.vietmate.discovery.entity.MatchProfile;
import com.vietmate.discovery.entity.TripCriteriaView;
import com.vietmate.discovery.service.MatchScoreService;
import com.vietmate.discovery.service.MatchScoreService.BudgetRange;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * BR-21 exactly as written in R3 (see {@link MatchScoreService}). A pure calculation: no database.
 * A criterion the Trip Owner did not set is left out of the denominator; one the traveler's profile does not fill is
 * left out too, so an unfilled profile is neither punished nor rewarded (GBR-21 does not say otherwise).
 */
@Service
public class MatchScoreServiceImpl implements MatchScoreService {

    public static final int W_BUDGET = 30;
    public static final int W_STYLE = 25;
    public static final int W_INTERESTS = 20;
    public static final int W_AGE = 15;
    public static final int W_GENDER = 10;
    /** The budget score reaches 0 when the traveler's budget is 50% outside the owner's range. */
    static final double BUDGET_ZERO_AT = 0.5;

    @Override
    public MatchResult score(MatchProfile profile, TripCriteriaView criteria, BudgetRange tripRange, LocalDate today) {
        List<Scored> scored = List.of(budget(profile, criteria, tripRange), style(profile, criteria), interests(profile, criteria),
                age(profile, criteria, today), gender(profile, criteria));
        double weightUsed = 0;
        double points = 0;
        for (Scored s : scored) {
            if (s.score != null) {
                weightUsed += s.criterion.weight();
                points += s.criterion.weight() * s.score;
            }
        }
        Integer percent = weightUsed == 0 ? null : (int) Math.round(points * 100 / weightUsed);
        return new MatchResult(percent, scored.stream().map(Scored::criterion).toList());
    }

    // ------------------------------------------------------------------ criteria

    static Scored budget(MatchProfile p, TripCriteriaView c) {
        return budget(p, c, null);
    }

    /**
     * 100% inside [min, max]; outside, 1 - deviation / 50%, where deviation is the gap divided by the nearest bound.
     * The range is the owner's companion criteria; when they set no budget, the trip's budget range of one person
     * (W11-3.4: trips keep a range per person since 17/11, UC027, DR-11).
     */
    static Scored budget(MatchProfile p, TripCriteriaView c, BudgetRange tripRange) {
        BigDecimal min = c == null ? null : c.getMinBudget();
        BigDecimal max = c == null ? null : c.getMaxBudget();
        if (min == null && max == null && tripRange != null) {
            min = tripRange.min();
            max = tripRange.max();
        }
        BigDecimal b = p == null ? null : p.getBudget();
        if (min == null && max == null) {
            return skipped("budget", W_BUDGET, "Chuyến đi không đặt yêu cầu ngân sách");
        }
        if (b == null) {
            return skipped("budget", W_BUDGET, "Hồ sơ của bạn chưa có ngân sách");
        }
        boolean below = min != null && b.compareTo(min) < 0;
        boolean above = max != null && b.compareTo(max) > 0;
        if (!below && !above) {
            return scored("budget", W_BUDGET, 1, "Ngân sách của bạn nằm trong khoảng của chuyến đi");
        }
        BigDecimal bound = below ? min : max;
        double deviation = bound.signum() == 0 ? 1
                : b.subtract(bound).abs().divide(bound, MathContext.DECIMAL64).doubleValue();
        double score = Math.max(0, 1 - deviation / BUDGET_ZERO_AT);
        String detail = (below ? "Ngân sách của bạn thấp hơn khoảng của chuyến đi " : "Ngân sách của bạn cao hơn khoảng của chuyến đi ")
                + Math.round(deviation * 100) + "%";
        return scored("budget", W_BUDGET, score, detail);
    }

    static Scored style(MatchProfile p, TripCriteriaView c) {
        String want = c == null ? null : c.getTravelStyle();
        String have = p == null ? null : p.getTravelStyle();
        if (want == null || want.isBlank()) {
            return skipped("style", W_STYLE, "Chuyến đi không yêu cầu phong cách du lịch");
        }
        if (have == null || have.isBlank()) {
            return skipped("style", W_STYLE, "Hồ sơ của bạn chưa có phong cách du lịch");
        }
        return want.equalsIgnoreCase(have) ? scored("style", W_STYLE, 1, "Cùng phong cách du lịch")
                : scored("style", W_STYLE, 0, "Phong cách du lịch khác nhau");
    }

    static Scored interests(MatchProfile p, TripCriteriaView c) {
        Set<String> want = parseList(c == null ? null : c.getInterests());
        Set<String> have = parseList(p == null ? null : p.getInterests());
        if (want.isEmpty()) {
            return skipped("interests", W_INTERESTS, "Chuyến đi không yêu cầu sở thích");
        }
        if (have.isEmpty()) {
            return skipped("interests", W_INTERESTS, "Hồ sơ của bạn chưa có sở thích");
        }
        long common = want.stream().filter(have::contains).count();
        String detail = common == 0 ? "Không có sở thích chung" : "Trùng " + common + "/" + want.size() + " sở thích của chuyến đi";
        return scored("interests", W_INTERESTS, (double) common / want.size(), detail);
    }

    static Scored age(MatchProfile p, TripCriteriaView c, LocalDate today) {
        Integer min = c == null ? null : c.getMinAge();
        Integer max = c == null ? null : c.getMaxAge();
        Integer age = p == null ? null : p.ageOn(today);
        if (min == null && max == null) {
            return skipped("age", W_AGE, "Chuyến đi không giới hạn độ tuổi");
        }
        if (age == null) {
            return skipped("age", W_AGE, "Hồ sơ của bạn chưa có ngày sinh");
        }
        boolean inside = (min == null || age >= min) && (max == null || age <= max);
        return inside ? scored("age", W_AGE, 1, "Độ tuổi phù hợp") : scored("age", W_AGE, 0, "Độ tuổi ngoài khoảng yêu cầu");
    }

    static Scored gender(MatchProfile p, TripCriteriaView c) {
        String want = c == null ? null : c.getGender();
        String have = p == null ? null : p.getGender();
        if (want == null || want.isBlank() || "ANY".equalsIgnoreCase(want)) {
            return skipped("gender", W_GENDER, "Chuyến đi không yêu cầu giới tính");
        }
        if (have == null || have.isBlank()) {
            return skipped("gender", W_GENDER, "Hồ sơ của bạn chưa có giới tính");
        }
        return want.equalsIgnoreCase(have) ? scored("gender", W_GENDER, 1, "Giới tính phù hợp")
                : scored("gender", W_GENDER, 0, "Giới tính không phù hợp");
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Interests are stored as a JSON array by the profile page (["Thiên nhiên","Ẩm thực"]) and may be a
     * comma-separated list elsewhere; both are read. Accents and case are ignored when comparing.
     */
    static Set<String> parseList(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        String body = raw.trim();
        if (body.startsWith("[") && body.endsWith("]")) {
            body = body.substring(1, body.length() - 1);
        }
        return Arrays.stream(body.split("[,;]"))
                .map(s -> s.trim().replace("\"", "").trim())
                .filter(s -> !s.isEmpty())
                .map(MatchScoreServiceImpl::normalize)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    static String normalize(String s) {
        String noAccents = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('đ', 'd').replace('Đ', 'D');
        return noAccents.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    record Scored(Criterion criterion, Double score) {
    }

    private static Scored scored(String key, int weight, double score, String detail) {
        Outcome outcome = score >= 1 ? Outcome.MATCH : score > 0 ? Outcome.PARTIAL : Outcome.MISS;
        return new Scored(new Criterion(key, weight, outcome, detail), score);
    }

    private static Scored skipped(String key, int weight, String detail) {
        return new Scored(new Criterion(key, weight, Outcome.SKIPPED, detail), null);
    }
}
