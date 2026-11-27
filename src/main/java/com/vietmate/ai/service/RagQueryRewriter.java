package com.vietmate.ai.service;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Rewrites noisy user inputs {@code (destination, days, interests, specialRequestCodes, rawUserPrompt)}
 * into clean, structured Vietnamese retrieval queries for sights and restaurants (Requirement 2.6).
 */
public final class RagQueryRewriter {

    /** Strips itinerary-planning chatter (durations, clock times, group counts, budget numbers, negative clauses). */
    private static final Pattern SCHEDULE_CHATTER = Pattern.compile(
            "(?:\\b\\d+\\s*(?:ngày|đêm|n\\d*đ|người|thành viên|triệu|tr|nghìn|k|vnd|đồng)\\b"
                    + "|\\b(?:bắt đầu|khởi hành|xuất phát|kết thúc|ra sân bay|về trước|từ|lúc|sau|trước)\\s*\\d{1,2}\\s*(?:h|giờ|:)\\s*\\d{0,2}\\b"
                    + "|\\b(?:tôi muốn|mình muốn|lên lịch trình|tạo lịch trình|lịch trình|chuyến đi|đi cùng|nhóm mình|gia đình mình)\\b"
                    + "|(?:không\\s*(?:muốn\\s*)?(?:đi|ăn|ghé|vào|thích|chọn)|tránh|bỏ\\s*qua)\\s+[^.,;\\n]{2,35})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    public record RewrittenRagQuery(
            String destination,
            String sightQuery,
            String mealQuery,
            List<String> specialRequestCodes,
            Set<String> preferredPlaceTypes,
            Long maxTicketPriceVnd,
            double maxRadiusKm
    ) {
    }

    private RagQueryRewriter() {
    }

    public static RewrittenRagQuery rewrite(
            String destination,
            int days,
            String interests,
            Collection<String> specialRequestCodes,
            String freeTextPrompt) {

        String cleanDest = destination == null ? "" : destination.trim();
        List<String> validCodes = SpecialRequestCatalog.normalizeLenient(specialRequestCodes);
        Set<String> codeSet = new LinkedHashSet<>(validCodes);

        // 1. Clean free-text prompt (strip scheduling chatter & negative clauses so vector/BM25 doesn't match negated words!)
        String cleanedFreeText = stripScheduleChatter(freeTextPrompt);
        String cleanedInterests = stripScheduleChatter(interests);

        // 2. Collect positive topical keywords from interests, cleaned free text, and selected specialRequestCodes
        List<String> sightTerms = new ArrayList<>();
        if (StringUtils.hasText(cleanedInterests)) {
            sightTerms.add(VietnameseTextNormalizer.normalizeAndExpand(cleanedInterests));
        }
        if (StringUtils.hasText(cleanedFreeText)) {
            sightTerms.add(VietnameseTextNormalizer.normalizeAndExpand(cleanedFreeText));
        }

        Set<String> preferredTypes = new LinkedHashSet<>();
        for (String code : validCodes) {
            SpecialRequestCatalog.OptionItem item = SpecialRequestCatalog.findOption(code);
            if (item != null && !item.ragBoostKeywords().isEmpty() && item.group() != SpecialRequestCatalog.Group.DIET) {
                sightTerms.add(String.join(" ", item.ragBoostKeywords()));
            }
            switch (code) {
                case "culture_history" -> preferredTypes.addAll(List.of("HISTORIC_SITE", "MUSEUM", "CULTURE"));
                case "nature" -> preferredTypes.addAll(List.of("NATURE", "PARK"));
                case "beach" -> preferredTypes.add("BEACH");
                case "spiritual", "dress_code" -> preferredTypes.add("RELIGIOUS_SITE");
                case "shopping" -> preferredTypes.add("MARKET");
                case "indoor_rain", "avoid_noon_sun" -> preferredTypes.addAll(List.of("MUSEUM", "CULTURE"));
                case "sunrise_sunset" -> preferredTypes.addAll(List.of("BEACH", "NATURE", "PARK"));
                default -> { }
            }
        }

        String expandedDest = VietnameseTextNormalizer.normalizeAndExpand(cleanDest);
        String sightTopic = String.join(" ", sightTerms).replaceAll("\\s+", " ").trim();
        String sightQuery = sightTopic.isEmpty()
                ? ("địa điểm tham quan danh thắng nổi bật " + expandedDest).trim()
                : (sightTopic + " " + expandedDest).trim();

        // 3. Build specialized meal query reflecting dietary codes
        List<String> mealTerms = new ArrayList<>();
        if (codeSet.contains("vegetarian")) {
            mealTerms.add("nhà hàng chay quán ăn chay thuần chay");
        } else if (codeSet.contains("halal")) {
            mealTerms.add("nhà hàng halal ấn độ món chay");
        } else {
            mealTerms.add("nhà hàng quán ăn đặc sản ẩm thực địa phương");
        }
        if (codeSet.contains("local_food") || codeSet.contains("food_lover")) {
            mealTerms.add("đặc sản truyền thống nổi tiếng");
        }
        if (codeSet.contains("budget_saving")) {
            mealTerms.add("bình dân ngon rẻ");
        } else if (codeSet.contains("budget_luxury")) {
            mealTerms.add("nhà hàng sang trọng cao cấp");
        }
        String mealQuery = (String.join(" ", mealTerms) + " " + expandedDest).replaceAll("\\s+", " ").trim();

        // 4. Budget cap & radius pre-filter thresholds
        Long maxTicket = codeSet.contains("budget_saving") ? 500_000L : null;
        double maxRadiusKm = resolveDefaultRadiusKm(cleanDest, days, codeSet);

        return new RewrittenRagQuery(
                cleanDest,
                sightQuery,
                mealQuery,
                validCodes,
                Set.copyOf(preferredTypes),
                maxTicket,
                maxRadiusKm
        );
    }

    static String stripScheduleChatter(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String stripped = SCHEDULE_CHATTER.matcher(raw).replaceAll(" ");
        return stripped.replaceAll("[,.;!]+", " ").replaceAll("\\s+", " ").trim();
    }

    private static double resolveDefaultRadiusKm(String destination, int days, Set<String> codes) {
        if (codes.contains("nearby_cluster") || codes.contains("motion_sick")) {
            return 18.0;
        }
        String d = VietnameseTextNormalizer.normalizeAscii(destination);
        // Compact sub-cities inside merged provinces should pre-filter tighter so distant province towns don't leak in
        if (d.contains("hoi an") || d.contains("hoian")) {
            return 28.0;
        }
        if (d.contains("da lat") || d.contains("dalat") || d.contains("sa pa") || d.contains("sapa")
                || d.contains("vung tau") || d.contains("mui ne") || d.contains("quy nhon") || d.contains("qui nhon")) {
            return 45.0;
        }
        if (days <= 1) {
            return 40.0;
        }
        return 95.0;
    }
}
