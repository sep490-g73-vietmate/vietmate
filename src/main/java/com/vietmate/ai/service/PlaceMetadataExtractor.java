package com.vietmate.ai.service;

import com.vietmate.ai.dto.CandidatePlace;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Extracts structured metadata for {@link PlaceDocument} from raw place records without fabricating
 * missing values, and marks heuristic suitability flags explicitly in {@code inferredAttributes}
 * (Requirement 2.1).
 */
public final class PlaceMetadataExtractor {

    private static final Pattern STEEP_WORDS = Pattern.compile(
            "\\b(đỉnh|núi|đèo|hang|động|thác|leo núi|bậc thang|vách đá|hẻm tu sản|ngũ hành sơn|hang múa|fansipan|langbiang|mã pì lèng|lũng cú)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern EXTREME_CLIMB_WORDS = Pattern.compile(
            "\\b(hang |động |đèo |thác |leo núi|trekking|ngũ hành sơn|hang múa|vách đá|mã pì lèng)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern CABLE_CAR_WORDS = Pattern.compile(
            "\\b(cáp treo|bà nà|ba na|sun world|fansipan|hòn thơm|vinwonders|vinpearl|yên tử|núi bà đen)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern KIDS_WORDS = Pattern.compile(
            "\\b(công viên|vui chơi|thủy cung|sở thú|vườn thú|safari|vinwonders|bãi biển|bãi tắm|vườn hoa|nông trại|bảo tàng|quảng trường)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern VEGETARIAN_WORDS = Pattern.compile(
            "\\b(chay|thuần chay|vegan|vegetarian|cơm chay|bún chay|lẩu chay)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern HALAL_WORDS = Pattern.compile(
            "\\b(halal|ấn độ|indian|muslim)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern SEAFOOD_WORDS = Pattern.compile(
            "\\b(hải sản|quán ốc|ốc |ghẹ|cua |tôm hùm|làng chài|nhà bè hải sản|seafood)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern LOCAL_FOOD_WORDS = Pattern.compile(
            "\\b(đặc sản|gia truyền|truyền thống|bản địa|cơm niêu|mì quảng|cao lầu|bún bò|bánh xèo|phở|bún chả|cơm tấm|bánh căn|bánh ướt|gà nướng|lẩu gà lá é)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern INDOOR_WORDS = Pattern.compile(
            "\\b(bảo tàng|nhà trưng bày|dinh |dinh thự|cung |nhà hát|trung tâm thương mại|siêu thị|thủy cung|nhà thờ|chợ |vincom|lotte)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PHOTO_WORDS = Pattern.compile(
            "\\b(cầu |đồi |hồ |phố cổ|bãi biển|làng bích họa|quảng trường|cổng trời|ngắm cảnh|săn mây|thung lũng|vịnh |eo gió|kỳ co|gành đá đĩa)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern EVENING_VIBRANT_WORDS = Pattern.compile(
            "\\b(chợ đêm|phố đi bộ|phố đêm|cầu rồng|cầu sông hàn|cầu tình yêu|phố ẩm thực|du thuyền)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern ADULT_NIGHTLIFE_WORDS = Pattern.compile(
            "\\b(bar|pub|beer club|nightclub|lounge|sky bar)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern CROWDED_HOTSPOT_WORDS = Pattern.compile(
            "\\b(chợ đêm|phố đi bộ|sun world|bà nà|vinwonders|chợ hàn|chợ cồn|chợ bến thành|chợ đà lạt)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private PlaceMetadataExtractor() {
    }

    public static PlaceDocument fromCandidate(CandidatePlace cp) {
        if (cp == null) {
            return new PlaceDocument(null, null, null, null, null, null, null, null,
                    null, null, null, null, null, Set.of(), Set.of(), null);
        }
        String cityOrDistrict = extractCityOrDistrict(cp.address(), cp.province());
        String openHours = StringUtils.hasText(cp.openHours()) ? cp.openHours().trim() : null;
        BigDecimal ticket = cp.ticketPrice();
        String priceTier = inferPriceTier(ticket, cp.placeTypeCode());
        Integer inferredDuration = inferDurationMinutes(cp.placeTypeCode(), cp.name());
        Set<String> inferredAttrs = inferAttributes(cp.placeTypeCode(), cp.name(), cp.description());

        return new PlaceDocument(
                cp.placeId(),
                cp.name(),
                StringUtils.hasText(cp.province()) ? cp.province().trim() : null,
                cityOrDistrict,
                StringUtils.hasText(cp.placeTypeCode()) ? cp.placeTypeCode().trim().toUpperCase(Locale.ROOT) : null,
                cp.latitude(),
                cp.longitude(),
                openHours,
                null, // raw DB/JSON has no explicit duration column -> keep null, never fabricate
                inferredDuration,
                ticket,
                priceTier,
                cp.rating(),
                Set.of(), // raw DB/JSON has no explicit suitability columns -> keep empty, never fabricate
                inferredAttrs,
                cp
        );
    }

    public static PlaceDocument fromNameAndType(String name, String placeType, String address) {
        String cityOrDistrict = extractCityOrDistrict(address, null);
        Set<String> inferredAttrs = inferAttributes(placeType, name, null);
        Integer inferredDuration = inferDurationMinutes(placeType, name);
        return new PlaceDocument(
                null, name, null, cityOrDistrict, placeType, null, null, null,
                null, inferredDuration, null, null, null, Set.of(), inferredAttrs, null);
    }

    public static PlaceDocument fromDbRow(Map<String, Object> row) {
        String placeId = asStr(row.get("google_place_id"));
        if (!StringUtils.hasText(placeId) && row.get("id") != null) {
            placeId = "VNT-DB-" + row.get("id");
        }
        String name = asStr(row.get("name"));
        String province = asStr(row.get("province"));
        String address = asStr(row.get("address"));
        String placeType = asStr(row.get("place_type"));
        String desc = asStr(row.get("description"));
        String openHours = asStr(row.get("opening_hours"));
        Double lat = row.get("latitude") instanceof Number n ? n.doubleValue() : null;
        Double lng = row.get("longitude") instanceof Number n ? n.doubleValue() : null;
        BigDecimal ticket = row.get("ticket_price") instanceof Number n ? BigDecimal.valueOf(n.doubleValue()) : null;
        BigDecimal rating = row.get("rating") instanceof Number n ? BigDecimal.valueOf(n.doubleValue()) : null;

        CandidatePlace cp = new CandidatePlace(
                placeId, name, CandidatePlace.toTypeLabel(placeType), placeType,
                province, address, desc, openHours, lat, lng, ticket, rating);
        return fromCandidate(cp);
    }

    /**
     * Extracts district / city / town segment from Vietnamese comma-separated address when present;
     * returns {@code null} when the address has no sub-province segment (never fabricates).
     */
    public static String extractCityOrDistrict(String address, String province) {
        if (!StringUtils.hasText(address)) {
            return null;
        }
        String[] rawParts = address.split(",");
        if (rawParts.length < 2) {
            return null;
        }
        String provPlain = VietnameseTextNormalizer.normalizeAscii(province);
        for (int i = rawParts.length - 1; i >= 0; i--) {
            String seg = rawParts[i].trim();
            String segPlain = VietnameseTextNormalizer.normalizeAscii(seg);
            if (segPlain.isEmpty() || segPlain.equals("viet nam") || segPlain.equals("vietnam")
                    || segPlain.matches("^\\d{5,6}$")) {
                continue;
            }
            if (!provPlain.isEmpty() && (segPlain.equals(provPlain)
                    || segPlain.equals("tinh " + provPlain)
                    || segPlain.equals("thanh pho " + provPlain)
                    || segPlain.equals("tp " + provPlain))) {
                continue;
            }
            // Sub-province segment (city, district, town, or ward just before province)
            if (i > 0 || segPlain.startsWith("thanh pho ") || segPlain.startsWith("tp ")
                    || segPlain.startsWith("quan ") || segPlain.startsWith("huyen ")
                    || segPlain.startsWith("thi xa ") || segPlain.startsWith("thi tran ")
                    || segPlain.startsWith("phuong ")) {
                return seg;
            }
        }
        return null;
    }

    public static String inferPriceTier(BigDecimal ticketPrice, String placeType) {
        if (ticketPrice == null) {
            return null; // Missing price -> leave null rather than guessing
        }
        long vnd = ticketPrice.longValue();
        if (vnd <= 0L) {
            return "RESTAURANT".equalsIgnoreCase(placeType) || "HOTEL".equalsIgnoreCase(placeType) ? null : "FREE";
        }
        if (vnd <= 100_000L) {
            return "SAVING";
        }
        if (vnd <= 450_000L) {
            return "MEDIUM";
        }
        return "LUXURY";
    }

    public static Integer inferDurationMinutes(String placeType, String name) {
        String pt = placeType == null ? "" : placeType.trim().toUpperCase(Locale.ROOT);
        String text = " " + VietnameseTextNormalizer.normalizeAccented(name) + " ";
        if (CABLE_CAR_WORDS.matcher(text).find()) {
            return 210;
        }
        return switch (pt) {
            case "RESTAURANT", "FOOD" -> 60;
            case "CAFE" -> 50;
            case "MUSEUM", "HISTORIC_SITE" -> 90;
            case "BEACH", "NATURE", "TOURIST_AREA" -> 120;
            case "RELIGIOUS_SITE", "MARKET" -> 60;
            case "PARK", "CULTURE", "ATTRACTION" -> 75;
            case "HOTEL", "LODGING" -> 60;
            default -> null;
        };
    }

    public static Set<String> inferAttributes(String placeType, String name, String description) {
        Set<String> attrs = new LinkedHashSet<>();
        String pt = placeType == null ? "" : placeType.trim().toUpperCase(Locale.ROOT);
        String nameAcc = " " + VietnameseTextNormalizer.normalizeAccented(name) + " ";
        String fullAcc = " " + VietnameseTextNormalizer.normalizeAccented(
                (name == null ? "" : name) + " " + (description == null ? "" : description)) + " ";

        boolean steep = STEEP_WORDS.matcher(nameAcc).find();
        boolean extremeClimb = EXTREME_CLIMB_WORDS.matcher(nameAcc).find();
        boolean cableCar = CABLE_CAR_WORDS.matcher(fullAcc).find();

        if (steep) {
            attrs.add("steep_or_stairs");
        }
        if (extremeClimb && !cableCar) {
            attrs.add("extreme_climb");
        }
        if (cableCar) {
            attrs.add("cable_car");
        }

        boolean isService = "RESTAURANT".equals(pt) || "FOOD".equals(pt) || "HOTEL".equals(pt) || "LODGING".equals(pt);
        if (!steep || cableCar) {
            if ("MUSEUM".equals(pt) || "PARK".equals(pt) || "CAFE".equals(pt) || "CULTURE".equals(pt)
                    || isService
                    || nameAcc.contains(" quảng trường ") || nameAcc.contains(" phố đi bộ ")
                    || nameAcc.contains(" bảo tàng ") || nameAcc.contains(" nhà thờ ")
                    || nameAcc.contains(" hồ ") || nameAcc.contains(" biển ")) {
                attrs.add("wheelchair_accessible");
            }
        }

        if (!extremeClimb) {
            if ("MUSEUM".equals(pt) || "RELIGIOUS_SITE".equals(pt) || "HISTORIC_SITE".equals(pt)
                    || "CULTURE".equals(pt) || "PARK".equals(pt) || "CAFE".equals(pt) || isService
                    || nameAcc.contains(" chùa ") || nameAcc.contains(" hồ ") || nameAcc.contains(" phố cổ ")) {
                attrs.add("suitable_elderly");
            }
            if ("PARK".equals(pt) || "BEACH".equals(pt) || "MUSEUM".equals(pt) || "TOURIST_AREA".equals(pt)
                    || KIDS_WORDS.matcher(fullAcc).find()) {
                attrs.add("suitable_kids");
            }
        }

        if (VEGETARIAN_WORDS.matcher(fullAcc).find() || "RELIGIOUS_SITE".equals(pt)) {
            attrs.add("vegetarian_friendly");
        }
        if (HALAL_WORDS.matcher(fullAcc).find()) {
            attrs.add("halal_friendly");
        }
        if (SEAFOOD_WORDS.matcher(nameAcc).find()) {
            attrs.add("seafood_heavy");
        }
        if (LOCAL_FOOD_WORDS.matcher(fullAcc).find()) {
            attrs.add("local_specialty");
        }
        if ("MUSEUM".equals(pt) || "CAFE".equals(pt) || isService || INDOOR_WORDS.matcher(nameAcc).find()) {
            attrs.add("indoor");
        }
        if ("BEACH".equals(pt) || "NATURE".equals(pt) || PHOTO_WORDS.matcher(fullAcc).find()) {
            attrs.add("scenic_photo");
        }
        if (EVENING_VIBRANT_WORDS.matcher(fullAcc).find()) {
            attrs.add("evening_vibrant");
        }
        if (ADULT_NIGHTLIFE_WORDS.matcher(nameAcc).find()) {
            attrs.add("adult_nightlife");
        }
        if (CROWDED_HOTSPOT_WORDS.matcher(nameAcc).find()) {
            attrs.add("crowded_hotspot");
        }
        return Set.copyOf(attrs);
    }

    private static String asStr(Object o) {
        return o == null ? null : o.toString();
    }
}
