package com.vietmate.discovery.service;

import com.vietmate.discovery.dto.MatchResult;
import com.vietmate.discovery.dto.MatchResult.Criterion;
import com.vietmate.discovery.dto.MatchResult.Outcome;
import com.vietmate.discovery.entity.MatchProfile;
import com.vietmate.discovery.entity.TripCriteriaView;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Match score between a traveler's profile and a trip's companion criteria (GBR-21).
 * <pre>
 *   budget 30 %, travel style 25 %, interests 20 %, age 15 %, gender 10 %
 * </pre>
 * A criterion that the trip does not set or the profile does not fill is skipped and the remaining weights are
 * scaled up to 100 %, so a short profile is neither punished nor rewarded.
 * Partial results: budget or age just outside the range (20 % of the range / 3 years) count half; neighbouring
 * travel styles (RELAXED–BALANCED, BALANCED–ADVENTUROUS) count half; interests count by overlap.
 */
@Service
public class TripMatchingService {

    public static final int W_BUDGET = 30;
    public static final int W_STYLE = 25;
    public static final int W_INTERESTS = 20;
    public static final int W_AGE = 15;
    public static final int W_GENDER = 10;
    private static final int AGE_TOLERANCE = 3;
    private static final List<String> STYLES = List.of("RELAXED", "BALANCED", "ADVENTUROUS");

    public MatchResult match(MatchProfile profile, TripCriteriaView criteria, LocalDate today) {
        List<Scored> scored = new ArrayList<>();
        scored.add(budget(profile, criteria));
        scored.add(style(profile, criteria));
        scored.add(interests(profile, criteria));
        scored.add(age(profile, criteria, today));
        scored.add(gender(profile, criteria));

        double weightUsed = 0;
        double points = 0;
        for (Scored s : scored) {
            if (s.score != null) {
                weightUsed += s.criterion.weight();
                points += s.criterion.weight() * s.score;
            }
        }
        Integer percent = weightUsed == 0 ? null : (int) Math.round(points * 100 / weightUsed);
        return new MatchResult(percent, scored.stream().map(s -> s.criterion).toList());
    }

    // ------------------------------------------------------------------ criteria

    private static Scored budget(MatchProfile p, TripCriteriaView c) {
        BigDecimal min = c == null ? null : c.getMinBudget();
        BigDecimal max = c == null ? null : c.getMaxBudget();
        BigDecimal b = p == null ? null : p.getBudget();
        if (min == null && max == null) {
            return skipped("budget", W_BUDGET, "Chuyến đi không đặt yêu cầu ngân sách");
        }
        if (b == null) {
            return skipped("budget", W_BUDGET, "Hồ sơ của bạn chưa có ngân sách");
        }
        boolean aboveMin = min == null || b.compareTo(min) >= 0;
        boolean belowMax = max == null || b.compareTo(max) <= 0;
        if (aboveMin && belowMax) {
            return scored("budget", W_BUDGET, 1, "Ngân sách của bạn nằm trong khoảng của chuyến đi");
        }
        BigDecimal span = min != null && max != null ? max.subtract(min) : (min != null ? min : max);
        BigDecimal tolerance = span.signum() > 0 ? span.multiply(BigDecimal.valueOf(0.2)) : BigDecimal.ZERO;
        BigDecimal gap = !aboveMin ? min.subtract(b) : b.subtract(max);
        if (gap.compareTo(tolerance) <= 0) {
            return scored("budget", W_BUDGET, 0.5, "Ngân sách của bạn gần với khoảng của chuyến đi");
        }
        return scored("budget", W_BUDGET, 0, !aboveMin ? "Ngân sách của bạn thấp hơn yêu cầu" : "Ngân sách của bạn cao hơn khoảng của chuyến đi");
    }

    private static Scored style(MatchProfile p, TripCriteriaView c) {
        String want = c == null ? null : c.getTravelStyle();
        String have = p == null ? null : p.getTravelStyle();
        if (want == null) {
            return skipped("style", W_STYLE, "Chuyến đi không yêu cầu phong cách du lịch");
        }
        if (have == null) {
            return skipped("style", W_STYLE, "Hồ sơ của bạn chưa có phong cách du lịch");
        }
        int a = STYLES.indexOf(want);
        int b = STYLES.indexOf(have);
        if (a == b) {
            return scored("style", W_STYLE, 1, "Cùng phong cách du lịch");
        }
        if (a >= 0 && b >= 0 && Math.abs(a - b) == 1) {
            return scored("style", W_STYLE, 0.5, "Phong cách du lịch gần giống");
        }
        return scored("style", W_STYLE, 0, "Phong cách du lịch khác nhau");
    }

    private static Scored interests(MatchProfile p, TripCriteriaView c) {
        Set<String> want = parseList(c == null ? null : c.getInterests());
        Set<String> have = parseList(p == null ? null : p.getInterests());
        if (want.isEmpty()) {
            return skipped("interests", W_INTERESTS, "Chuyến đi không yêu cầu sở thích");
        }
        if (have.isEmpty()) {
            return skipped("interests", W_INTERESTS, "Hồ sơ của bạn chưa có sở thích");
        }
        long common = want.stream().filter(have::contains).count();
        double score = (double) common / want.size();
        String detail = common == 0 ? "Không có sở thích chung"
                : "Trùng " + common + "/" + want.size() + " sở thích của chuyến đi";
        return scored("interests", W_INTERESTS, score, detail);
    }

    private static Scored age(MatchProfile p, TripCriteriaView c, LocalDate today) {
        Integer min = c == null ? null : c.getMinAge();
        Integer max = c == null ? null : c.getMaxAge();
        Integer age = p == null ? null : p.ageOn(today);
        if (min == null && max == null) {
            return skipped("age", W_AGE, "Chuyến đi không giới hạn độ tuổi");
        }
        if (age == null) {
            return skipped("age", W_AGE, "Hồ sơ của bạn chưa có ngày sinh");
        }
        int below = min != null && age < min ? min - age : 0;
        int above = max != null && age > max ? age - max : 0;
        if (below == 0 && above == 0) {
            return scored("age", W_AGE, 1, "Độ tuổi phù hợp");
        }
        if (Math.max(below, above) <= AGE_TOLERANCE) {
            return scored("age", W_AGE, 0.5, "Độ tuổi gần với yêu cầu");
        }
        return scored("age", W_AGE, 0, "Độ tuổi ngoài khoảng yêu cầu");
    }

    private static Scored gender(MatchProfile p, TripCriteriaView c) {
        String want = c == null ? null : c.getGender();
        String have = p == null ? null : p.getGender();
        if (want == null || "ANY".equals(want)) {
            return skipped("gender", W_GENDER, "Chuyến đi không yêu cầu giới tính");
        }
        if (have == null) {
            return skipped("gender", W_GENDER, "Hồ sơ của bạn chưa có giới tính");
        }
        return want.equals(have) ? scored("gender", W_GENDER, 1, "Giới tính phù hợp")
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
                .map(TripMatchingService::normalize)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    static String normalize(String s) {
        String noAccents = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('đ', 'd').replace('Đ', 'D');
        return noAccents.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private record Scored(Criterion criterion, Double score) {
    }

    private static Scored scored(String key, int weight, double score, String detail) {
        Outcome outcome = score >= 1 ? Outcome.MATCH : score > 0 ? Outcome.PARTIAL : Outcome.MISS;
        return new Scored(new Criterion(key, weight, outcome, detail), score);
    }

    private static Scored skipped(String key, int weight, String detail) {
        return new Scored(new Criterion(key, weight, Outcome.SKIPPED, detail), null);
    }
}
