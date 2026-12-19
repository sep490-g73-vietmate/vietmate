package com.vietmate.ai.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Vietnamese text normalizer for RAG indexing and query processing (Requirement 2.5):
 * <ul>
 *   <li>Handles accented (NFC) and unaccented (ASCII, {@code đ -> d}) forms consistently.</li>
 *   <li>Expands common Vietnamese travel abbreviations ({@code tp}, {@code kdl}, {@code vqg}, {@code bt},
 *       {@code dl}, {@code dn}, {@code nt}, {@code pq}, {@code tphcm}...).</li>
 *   <li>Normalizes multi-spelling place names and aliases ({@code Bà Nà / Ba Na / Bana},
 *       {@code Sa Pa / Sapa}, {@code Quy Nhơn / Qui Nhơn}, {@code Mã Pí Lèng / Mã Pì Lèng},
 *       {@code Buôn Mê Thuột / Buôn Ma Thuột}...).</li>
 * </ul>
 */
public final class VietnameseTextNormalizer {

    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_ALNUM_UNICODE = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern NON_ALNUM_ASCII = Pattern.compile("[^a-z0-9]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    /** Token-level abbreviations expanded on word boundaries. */
    private static final Map<String, String> TOKEN_ABBREVIATIONS = buildAbbreviations();

    /** Multi-spelling place aliases (matched on normalized ASCII -> canonical accented + ASCII expansion). */
    private static final Map<String, String> MULTI_SPELLING_ALIASES = buildAliases();

    private static final List<String> GENERIC_PLACE_PREFIXES = List.of(
            "quần thể danh thắng ",
            "khu du lịch sinh thái ",
            "điểm du lịch sinh thái ",
            "khu di tích lịch sử ",
            "di tích lịch sử ",
            "khu du lịch quốc gia ",
            "khu du lịch ",
            "điểm du lịch ",
            "khu danh thắng ",
            "danh thắng ",
            "thắng cảnh ",
            "sun world "
    );

    private VietnameseTextNormalizer() {
    }

    /** Lowercase NFC Vietnamese text with single spaces and punctuation stripped. */
    public static String normalizeAccented(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String nfc = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
        // Unify old/new Vietnamese tone placement variants (oà->òa, uý->úy, etc.)
        nfc = unifyVietnameseTonePlacement(nfc);
        return NON_ALNUM_UNICODE.matcher(nfc).replaceAll(" ").trim();
    }

    /** Lowercase ASCII with all Vietnamese diacritics stripped and {@code đ -> d}. */
    public static String normalizeAscii(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String nfd = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        String stripped = DIACRITICS.matcher(nfd).replaceAll("").replace('đ', 'd');
        return NON_ALNUM_ASCII.matcher(stripped).replaceAll(" ").trim();
    }

    public static boolean hasVietnameseDiacritics(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return !normalizeAccented(text).equals(normalizeAscii(text));
    }

    /**
     * Expands abbreviations and multi-spelling landmark aliases into a normalized accented string
     * so queries like {@code "kdl ba na dn"}, {@code "sapa"}, {@code "qui nhon ky co"} match canonical documents.
     */
    public static String normalizeAndExpand(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return "";
        }
        String acc = normalizeAccented(rawText);
        if (acc.isEmpty()) {
            return "";
        }

        // 1. Token-level abbreviation expansion (preserving accented words that aren't abbreviations)
        String[] rawTokens = SPACES.split(acc);
        List<String> expandedTokens = new ArrayList<>(rawTokens.length + 4);
        for (String tok : rawTokens) {
            String replacement = TOKEN_ABBREVIATIONS.get(tok);
            if (replacement != null) {
                expandedTokens.add(replacement);
            } else {
                expandedTokens.add(tok);
            }
        }
        String joinedAcc = String.join(" ", expandedTokens);
        String paddedAsc = " " + normalizeAscii(joinedAcc) + " ";

        // 2. Append canonical forms for multi-spelling landmarks / destinations when detected
        Set<String> extraCanonical = new LinkedHashSet<>();
        for (Map.Entry<String, String> e : MULTI_SPELLING_ALIASES.entrySet()) {
            if (paddedAsc.contains(" " + e.getKey() + " ")) {
                String canonical = e.getValue();
                if (!joinedAcc.contains(canonical)) {
                    extraCanonical.add(canonical);
                }
            }
        }
        if (extraCanonical.isEmpty()) {
            return joinedAcc;
        }
        return (joinedAcc + " " + String.join(" ", extraCanonical)).trim();
    }

    /**
     * Produces a canonical ASCII key for deduplicating places with variant prefixes or spellings
     * (e.g., "Khu du lịch Sun World Bà Nà Hills" vs "Ba Na Hills" -> "ba na hills").
     */
    public static String canonicalPlaceKey(String rawName) {
        String acc = normalizeAccented(rawName);
        if (acc.isEmpty()) {
            return "";
        }
        boolean strippedAny = true;
        while (strippedAny) {
            strippedAny = false;
            for (String prefix : GENERIC_PLACE_PREFIXES) {
                if (acc.startsWith(prefix) && acc.length() > prefix.length() + 2) {
                    acc = acc.substring(prefix.length()).trim();
                    strippedAny = true;
                }
            }
        }
        String asc = normalizeAscii(acc);
        asc = asc.replace("sapa", "sa pa")
                .replace("bana", "ba na")
                .replace("qui nhon", "quy nhon")
                .replace("buon me thuot", "buon ma thuot")
                .replace("hoian", "hoi an")
                .replace("dalat", "da lat")
                .replace("phuquoc", "phu quoc")
                .replace("nhatrang", "nha trang");
        return SPACES.matcher(asc).replaceAll(" ").trim();
    }

    /** Tokenizes text into both accented and ASCII terms (plus bigrams) for hybrid indexing. */
    public static List<String> tokenizeForBm25(String text, Set<String> stopWords) {
        String expanded = normalizeAndExpand(text);
        if (expanded.isEmpty()) {
            return List.of();
        }
        String[] accTokens = SPACES.split(expanded);
        List<String> out = new ArrayList<>(accTokens.length * 3);
        List<String> keptAcc = new ArrayList<>(accTokens.length);
        List<String> keptAsc = new ArrayList<>(accTokens.length);

        for (String t : accTokens) {
            if (t.length() < 2 || (stopWords != null && stopWords.contains(t))) {
                continue;
            }
            keptAcc.add(t);
            out.add("acc:" + t);
            String asc = normalizeAscii(t);
            if (asc.length() >= 2) {
                keptAsc.add(asc);
                out.add("asc:" + asc);
            }
        }
        for (int i = 0; i < keptAcc.size() - 1; i++) {
            out.add("bg_acc:" + keptAcc.get(i) + "_" + keptAcc.get(i + 1));
        }
        for (int i = 0; i < keptAsc.size() - 1; i++) {
            out.add("bg_asc:" + keptAsc.get(i) + "_" + keptAsc.get(i + 1));
        }
        return out;
    }

    private static String unifyVietnameseTonePlacement(String s) {
        return s.replace("oà", "òa")
                .replace("oá", "óa")
                .replace("oả", "ỏa")
                .replace("oã", "õa")
                .replace("oạ", "ọa")
                .replace("oè", "òe")
                .replace("oé", "óe")
                .replace("oẻ", "ỏe")
                .replace("uỳ", "ùy")
                .replace("uý", "úy")
                .replace("uỷ", "ủy")
                .replace("uỹ", "ũy")
                .replace("uỵ", "ụy");
    }

    private static Map<String, String> buildAbbreviations() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("tp", "thành phố");
        m.put("kdl", "khu du lịch");
        m.put("vqg", "vườn quốc gia");
        m.put("bt", "bảo tàng");
        m.put("tt", "thị trấn");
        m.put("tx", "thị xã");
        m.put("tttm", "trung tâm thương mại");
        m.put("tphcm", "hồ chí minh");
        m.put("hcm", "hồ chí minh");
        m.put("sg", "sài gòn hồ chí minh");
        m.put("hn", "hà nội");
        m.put("dn", "đà nẵng");
        m.put("đn", "đà nẵng");
        m.put("dl", "đà lạt");
        m.put("đl", "đà lạt");
        m.put("nt", "nha trang");
        m.put("pq", "phú quốc");
        m.put("hl", "hạ long");
        m.put("vt", "vũng tàu");
        m.put("qn", "quy nhơn");
        m.put("ha", "hội an");
        return Map.copyOf(m);
    }

    private static Map<String, String> buildAliases() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("ba na", "bà nà hills");
        m.put("bana", "bà nà hills");
        m.put("ba na hills", "bà nà hills");
        m.put("cau vang", "cầu vàng bà nà");
        m.put("ngu hanh son", "ngũ hành sơn non nước");
        m.put("non nuoc", "ngũ hành sơn");
        m.put("son tra", "bán đảo sơn trà chùa linh ứng");
        m.put("linh ung", "chùa linh ứng");
        m.put("my khe", "bãi biển mỹ khê");
        m.put("hoi an", "phố cổ hội an");
        m.put("hoian", "phố cổ hội an");
        m.put("cu lao cham", "cù lao chàm");
        m.put("my son", "thánh địa mỹ sơn");
        m.put("sapa", "sa pa");
        m.put("sa pa", "sa pa");
        m.put("fansipan", "đỉnh fansipan");
        m.put("phan xi pang", "đỉnh fansipan");
        m.put("cat cat", "bản cát cát");
        m.put("o quy ho", "đèo ô quy hồ");
        m.put("qui nhon", "quy nhơn");
        m.put("quynhon", "quy nhơn");
        m.put("ky co", "kỳ co");
        m.put("eo gio", "eo gió");
        m.put("ghenh da dia", "gành đá đĩa");
        m.put("ganh da dia", "gành đá đĩa");
        m.put("ma pi leng", "đèo mã pì lèng");
        m.put("lung cu", "cột cờ lũng cú");
        m.put("dong van", "cao nguyên đá đồng văn");
        m.put("dalat", "đà lạt");
        m.put("langbiang", "núi langbiang");
        m.put("lang biang", "núi langbiang");
        m.put("tuyen lam", "hồ tuyền lâm");
        m.put("xuan huong", "hồ xuân hương");
        m.put("phuquoc", "phú quốc");
        m.put("dao ngoc", "phú quốc");
        m.put("bai sao", "bãi sao");
        m.put("hon thom", "hòn thơm");
        m.put("nhatrang", "nha trang");
        m.put("vinpearl", "vinwonders");
        m.put("ponagar", "tháp bà ponagar");
        m.put("po nagar", "tháp bà ponagar");
        m.put("dai noi", "đại nội kinh thành huế");
        m.put("kinh thanh hue", "đại nội huế");
        m.put("thien mu", "chùa thiên mụ");
        m.put("trang an", "quần thể danh thắng tràng an");
        m.put("tam coc", "tam cốc bích động");
        m.put("bai dinh", "chùa bái đính");
        m.put("halong", "vịnh hạ long");
        m.put("ha long", "vịnh hạ long");
        m.put("buon me thuot", "buôn ma thuột");
        m.put("ban me", "buôn ma thuột");
        return Map.copyOf(m);
    }
}
