package com.vietmate.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.place.client.PlaceSearchClient;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 28-Query Benchmark Evaluation for Việc 2 (RAG Optimization):
 * Measures Before (legacy keyword + shuffle pipeline) vs After (upgraded 9-step RAG pipeline)
 * across Top-5 Hit Rate, Top-10 Hit Rate, MRR@10, Category Diversity, Constraint Violation Rate,
 * and Cold vs Cached Latency on the real {@code database/places/places_import.json} corpus.
 */
class RagBenchmarkEvaluationTest {

    record BenchmarkCase(
            String id,
            String destination,
            int days,
            String interests,
            List<String> specialCodes,
            String freeText,
            List<String> expectedSubstringsAsc,
            String forbiddenAttribute
    ) {
    }

    private static final List<BenchmarkCase> BENCHMARK_QUERIES = List.of(
            // 1-5: Đà Nẵng & Hội An (merged province + elderly/kids/wheelchair/unaccented/abbreviations)
            new BenchmarkCase("Q01", "Đà Nẵng", 3, "văn hóa, biển", List.of("elderly", "kids"),
                    "Đà Nẵng 3 ngày đi cùng ông bà và trẻ nhỏ",
                    List.of("my khe", "bao tang", "linh ung", "son tra", "cau rong", "han"), "extreme_climb"),
            new BenchmarkCase("Q02", "Đà Nẵng", 2, "", List.of("wheelchair"),
                    "đi bằng xe lăn tham quan trung tâm",
                    List.of("bao tang", "cau", "cong vien", "my khe"), "extreme_climb"),
            new BenchmarkCase("Q03", "Đà Nẵng", 2, "", List.of(),
                    "kdl ba na dn check in cau vang",
                    List.of("ba na", "cau vang"), null),
            new BenchmarkCase("Q04", "Hội An", 2, "văn hóa - lịch sử", List.of("culture_history", "photo_checkin"),
                    "tham quan phố cổ hội an nhà cổ hội quán",
                    List.of("phung hung", "phuoc kien", "sa huynh", "chua cau", "hoi an"), null),
            new BenchmarkCase("Q05", "Hội An", 1, "", List.of("elderly", "relaxed_pace"),
                    "hoian 1 ngay nhe nhang",
                    List.of("hoi an", "phung hung", "phuoc kien", "sa huynh", "chua cau"), "extreme_climb"),

            // 6-9: Huế (vegetarian, budget_saving, imperial heritage, indoor_rain)
            new BenchmarkCase("Q06", "Huế", 3, "", List.of("vegetarian", "budget_saving", "spiritual"),
                    "Huế ăn chay tiết kiệm thăm chùa và đồi ngắm cảnh",
                    List.of("thien mu", "vong canh", "tu hieu", "huyen khong", "chay", "dai noi"), null),
            new BenchmarkCase("Q07", "Huế", 2, "lịch sử, lăng tẩm", List.of("culture_history"),
                    "kinh thanh hue dai noi lang vua nguyen",
                    List.of("dai noi", "kinh thanh", "tu duc", "khai dinh", "minh mang", "thuy xuan"), null),
            new BenchmarkCase("Q08", "Huế", 2, "", List.of("indoor_rain"),
                    "trời mưa ưu tiên bảo tàng cung điện trong nhà",
                    List.of("bao tang", "cung", "dien", "dai noi"), null),
            new BenchmarkCase("Q09", "Huế", 1, "chụp ảnh làng nghề", List.of("photo_checkin"),
                    "làng hương thủy xuân đồi vọng cảnh",
                    List.of("lang huong thuy xuan", "doi vong canh"), null),

            // 10-13: Đà Lạt & Mũi Né (merged Lâm Đồng sub-region disambiguation + unaccented)
            new BenchmarkCase("Q10", "Đà Lạt", 3, "săn mây, thiên nhiên", List.of("nature", "photo_checkin"),
                    "san may o dalat ho tuyen lam",
                    List.of("tuyen lam", "xuan huong", "langbiang", "cau dat", "da lat"), null),
            new BenchmarkCase("Q11", "Đà Lạt", 3, "", List.of("kids", "baby_stroller", "avoid_stairs"),
                    "gia đình có em bé xe đẩy hạn chế leo núi",
                    List.of("vuon hoa", "xuan huong", "quang truong", "bao tang", "dinh"), "extreme_climb"),
            new BenchmarkCase("Q12", "Mũi Né", 2, "biển, đồi cát", List.of("beach", "photo_checkin"),
                    "mui ne phan thiet doi cat",
                    List.of("mui ne", "bau trang", "doi cat", "suoi tien", "phan thiet", "hon rom"), null),
            new BenchmarkCase("Q13", "Đà Lạt", 2, "ẩm thực địa phương", List.of("local_food", "allergy_seafood"),
                    "ăn đặc sản đà lạt dị ứng hải sản",
                    List.of("da lat", "xuan huong", "tuyen lam", "cho"), "seafood_heavy"),

            // 14-16: Sa Pa / Lào Cai
            new BenchmarkCase("Q14", "Sa Pa", 3, "", List.of("nature"),
                    "sapa chinh phuc fansipan ban cat cat",
                    List.of("fansipan", "cat cat", "o quy ho", "ham rong", "sa pa", "muong hoa"), null),
            new BenchmarkCase("Q15", "Sa Pa", 2, "", List.of("elderly", "avoid_stairs"),
                    "đi sapa cùng người già tránh leo bậc thang dốc",
                    List.of("nha tho", "fansipan", "sa pa", "quang truong", "ho"), "extreme_climb"),

            // 16-18: Phú Quốc (merged An Giang)
            new BenchmarkCase("Q16", "Phú Quốc", 3, "biển đảo", List.of("beach", "kids"),
                    "phuquoc dao ngoc bai sao hon thom cho gia dinh",
                    List.of("bai sao", "hon thom", "phu quoc", "dinh cau", "ham ninh", "bai dai", "vinwonders"), null),
            new BenchmarkCase("Q17", "Phú Quốc", 2, "", List.of("budget_saving", "local_food"),
                    "du lịch pq tiết kiệm đi chợ đêm dinh cậu",
                    List.of("dinh cau", "cho dem", "ham ninh", "bai sao", "phu quoc"), null),

            // 18-20: Quy Nhơn & Phú Yên (multi-spelling Qui Nhơn / Kỳ Co / Gành Đá Đĩa)
            new BenchmarkCase("Q18", "Quy Nhơn", 3, "biển", List.of("beach", "photo_checkin"),
                    "qui nhon ky co eo gio thap doi",
                    List.of("ky co", "eo gio", "thap doi", "ghenh rang", "quy nhon"), null),
            new BenchmarkCase("Q19", "Tuy Hòa", 2, "thiên nhiên biển", List.of("nature", "photo_checkin"),
                    "phu yen ghenh da dia bai xep",
                    List.of("da dia", "bai xep", "nhan", "dai lanh", "mui dien", "tuy hoa"), null),

            // 20-22: Hà Giang (merged Tuyên Quang)
            new BenchmarkCase("Q20", "Hà Giang", 3, "đèo núi", List.of("motorbike", "photo_checkin"),
                    "deo ma pi leng cot co lung cu dong van",
                    List.of("ma pi leng", "lung cu", "dong van", "quan ba", "nho que", "vuong"), null),
            new BenchmarkCase("Q21", "Đồng Văn", 2, "văn hóa vùng cao", List.of("culture_history"),
                    "phố cổ đồng văn dinh vua mèo",
                    List.of("dong van", "vuong", "lung cu", "ma pi leng"), null),

            // 22-28: Hà Nội, Ninh Bình, Hạ Long, Nha Trang, TP.HCM, Vũng Tàu, Cần Thơ
            new BenchmarkCase("Q22", "Hà Nội", 2, "văn hóa lịch sử", List.of("culture_history", "elderly"),
                    "hn van mieu ho hoan kiem lang bac",
                    List.of("van mieu", "hoan kiem", "ho guom", "hoang thanh", "ba dinh", "bao tang", "chua mot cot"), "extreme_climb"),
            new BenchmarkCase("Q23", "Ninh Bình", 2, "danh thắng", List.of("nature", "spiritual"),
                    "trang an tam coc chua bai dinh",
                    List.of("trang an", "tam coc", "bai dinh", "hoa lu", "mua", "cuc phuong"), null),
            new BenchmarkCase("Q24", "Hạ Long", 2, "vịnh đảo bảo tàng", List.of("kids", "beach"),
                    "vinh halong bt quang ninh bai chay",
                    List.of("ha long", "quang ninh", "bai chay", "tuan chau", "sung sot", "titop"), null),
            new BenchmarkCase("Q25", "Nha Trang", 3, "biển, văn hóa chăm", List.of("beach", "culture_history"),
                    "nt thap ba ponagar hon chong",
                    List.of("ponagar", "po nagar", "hon chong", "nha trang", "vien hai duong", "long son", "hon mun"), null),
            new BenchmarkCase("Q26", "Hồ Chí Minh", 2, "bảo tàng, lịch sử", List.of("indoor_rain", "culture_history"),
                    "tphcm dinh doc lap bao tang cho ben thanh",
                    List.of("doc lap", "thong nhat", "bao tang", "ben thanh", "duc ba", "buu dien", "nha hat"), null),
            new BenchmarkCase("Q27", "Vũng Tàu", 2, "biển cuối tuần", List.of("beach", "nearby_cluster"),
                    "vt bai sau tuong chua kito ngon hai dang",
                    List.of("vung tau", "bai sau", "bai truoc", "hai dang", "ki to", "kito", "ho may", "bach dinh"), null),
            new BenchmarkCase("Q28", "Cần Thơ", 2, "miền tây sông nước", List.of("local_food", "relaxed_pace"),
                    "chợ nổi cái răng bến ninh kiều nhà cổ bình thủy",
                    List.of("cai rang", "ninh kieu", "binh thuy", "can tho", "my khanh", "ong"), null)
    );

    @Test
    void evaluate28QueriesBeforeVsAfterAndEmbeddingComparison() throws Exception {
        Path bundledPath = Path.of("database", "places", "places_import.json");
        assertThat(Files.exists(bundledPath)).as("places_import.json must exist").isTrue();

        PlaceEmbeddingService mockEmbedding = mock(PlaceEmbeddingService.class);
        when(mockEmbedding.search(anyString(), anyString(), anyInt()))
                .thenThrow(new RuntimeException("Offline deterministic benchmark mode"));
        when(mockEmbedding.detectLocation(anyString(), anyString()))
                .thenAnswer(inv -> new PlaceEmbeddingService.DetectedLocation(
                        List.of(inv.getArgument(1, String.class)), null, null, ""));

        PlaceSearchClient mockSearch = mock(PlaceSearchClient.class);
        JdbcTemplate mockJdbc = mock(JdbcTemplate.class);
        when(mockJdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        PlaceCandidateService upgradedService = new PlaceCandidateService(mockEmbedding, mockSearch, mockJdbc);
        List<CandidatePlace> allBundled = loadRawBundledForLegacyBaseline(bundledPath);
        assertThat(allBundled).isNotEmpty();

        // Warm up bundled JSON load once so cold retrieval measures RAG indexing/scoring, not Jackson disk classloading
        upgradedService.retrieveCandidates("Hà Nội", 1, "", List.of(), "", Set.of(), 5, 1L);
        upgradedService.clearRagCache();

        int n = BENCHMARK_QUERIES.size();
        int beforeHit5 = 0, afterHit5 = 0;
        int beforeHit10 = 0, afterHit10 = 0;
        double beforeMrr10 = 0.0, afterMrr10 = 0.0;
        int beforeViolations = 0, afterViolations = 0;
        double beforeUniqueTypesSum = 0.0, afterUniqueTypesSum = 0.0;

        long beforeTotalNs = 0L;
        long afterColdTotalNs = 0L;
        long afterWarmTotalNs = 0L;

        for (int idx = 0; idx < n; idx++) {
            BenchmarkCase tc = BENCHMARK_QUERIES.get(idx);

            // 1. BEFORE: Legacy baseline (raw lowercase substring + no province/sub-city alias + shuffle)
            long t0 = System.nanoTime();
            List<CandidatePlace> legacyTop10 = runLegacyBaseline(
                    allBundled, tc.destination(), tc.interests() + " " + tc.freeText(), 10, 42L + idx);
            beforeTotalNs += (System.nanoTime() - t0);

            // 2. AFTER (Cold): Upgraded 9-step RAG pipeline
            long t1 = System.nanoTime();
            List<CandidatePlace> afterTop10 = upgradedService.retrieveCandidates(
                    tc.destination(), tc.days(), tc.interests(), tc.specialCodes(), tc.freeText(), Set.of(), 10, 42L + idx);
            afterColdTotalNs += (System.nanoTime() - t1);

            // 3. AFTER (Warm Cache): Repeated query hits LRU+TTL cache
            long t2 = System.nanoTime();
            List<CandidatePlace> cachedTop10 = upgradedService.retrieveCandidates(
                    tc.destination(), tc.days(), tc.interests(), tc.specialCodes(), tc.freeText(), Set.of(), 10, 42L + idx);
            afterWarmTotalNs += (System.nanoTime() - t2);
            assertThat(cachedTop10).hasSameSizeAs(afterTop10);

            int bRank = firstMatchingRank(legacyTop10, tc.expectedSubstringsAsc());
            int aRank = firstMatchingRank(afterTop10, tc.expectedSubstringsAsc());

            if (bRank >= 1 && bRank <= 5) beforeHit5++;
            if (bRank >= 1 && bRank <= 10) {
                beforeHit10++;
                beforeMrr10 += 1.0 / bRank;
            }
            if (aRank >= 1 && aRank <= 5) afterHit5++;
            if (aRank >= 1 && aRank <= 10) {
                afterHit10++;
                afterMrr10 += 1.0 / aRank;
            }

            if (tc.forbiddenAttribute() != null) {
                if (hasForbiddenAttribute(legacyTop10, tc.forbiddenAttribute())) {
                    beforeViolations++;
                }
                if (hasForbiddenAttribute(afterTop10, tc.forbiddenAttribute())) {
                    afterViolations++;
                }
            }

            beforeUniqueTypesSum += countDistinctTypes(legacyTop10);
            afterUniqueTypesSum += countDistinctTypes(afterTop10);
        }

        // Requirement 2.4: Empirical comparison of Vietnamese character n-gram dense embedding vs Hybrid (BM25 + Dense)
        double denseOnlyHit5 = evaluateCharNgramDenseBaseline(allBundled) * 100.0 / n;

        double bHit5Pct = beforeHit5 * 100.0 / n;
        double aHit5Pct = afterHit5 * 100.0 / n;
        double bHit10Pct = beforeHit10 * 100.0 / n;
        double aHit10Pct = afterHit10 * 100.0 / n;
        double bMrr = beforeMrr10 / n;
        double aMrr = afterMrr10 / n;
        double beforeAvgMs = (beforeTotalNs / 1_000_000.0) / n;
        double afterColdAvgMs = (afterColdTotalNs / 1_000_000.0) / n;
        double afterWarmAvgMs = (afterWarmTotalNs / 1_000_000.0) / n;

        System.out.printf(Locale.ROOT,
                """
                ========================================================================
                VIETMATE RAG BENCHMARK REPORT (%d VIETNAMESE QUERIES, CORPUS=%d PLACES)
                ------------------------------------------------------------------------
                Metric                        | BEFORE (Legacy) | AFTER (Upgraded RAG)
                ------------------------------|-----------------|---------------------
                Hit@5  (%% queries hit top-5)  | %6.2f%% (%2d/%2d) | %6.2f%% (%2d/%2d)
                Hit@10 (%% queries hit top-10) | %6.2f%% (%2d/%2d) | %6.2f%% (%2d/%2d)
                MRR@10 (Mean Reciprocal Rank) | %6.4f          | %6.4f
                Avg Distinct Categories@10    | %6.2f          | %6.2f
                Constraint Violations         | %2d queries      | %2d queries
                Avg Latency (Cold)            | %6.3f ms       | %6.3f ms
                Avg Latency (Warm Cache)      |   N/A (no cache)| %6.4f ms
                Dense Char-Ngram Vector Hit@5 | %6.2f%% (vs Hybrid BM25+Meta: %.2f%%)
                ========================================================================
                """,
                n, allBundled.size(),
                bHit5Pct, beforeHit5, n, aHit5Pct, afterHit5, n,
                bHit10Pct, beforeHit10, n, aHit10Pct, afterHit10, n,
                bMrr, aMrr,
                beforeUniqueTypesSum / n, afterUniqueTypesSum / n,
                beforeViolations, afterViolations,
                beforeAvgMs, afterColdAvgMs, afterWarmAvgMs,
                denseOnlyHit5, aHit5Pct);

        // Concrete quality gates
        assertThat(afterHit5).isGreaterThan(beforeHit5);
        assertThat(afterHit10).isGreaterThanOrEqualTo(beforeHit10);
        assertThat(aMrr).isGreaterThan(bMrr);
        assertThat(afterViolations).isEqualTo(0);
        assertThat(upgradedService.ragCacheHits()).isEqualTo(n);
    }

    /** Exact reproduction of the legacy pre-upgrade retrieval (naive province match + raw word contains + shuffle). */
    private static List<CandidatePlace> runLegacyBaseline(
            List<CandidatePlace> all, String destination, String rawQuery, int k, long seed) {
        String destLow = destination == null ? "" : destination.trim().toLowerCase(Locale.ROOT);
        String[] rawWords = (rawQuery == null ? "" : rawQuery.toLowerCase(Locale.ROOT)).split("[^\\p{L}\\p{N}]+");
        List<String> words = new ArrayList<>();
        for (String w : rawWords) {
            if (w.length() >= 2) {
                words.add(w);
            }
        }
        List<CandidatePlace> matched = new ArrayList<>();
        for (CandidatePlace cp : all) {
            String p = cp.province() == null ? "" : cp.province().toLowerCase(Locale.ROOT);
            if (p.equals(destLow) || (!destLow.isEmpty() && p.contains(destLow))) {
                matched.add(cp);
            }
        }
        matched.sort(Comparator.comparingInt((CandidatePlace cp) -> {
            String hay = ((cp.name() == null ? "" : cp.name()) + " "
                    + (cp.description() == null ? "" : cp.description())).toLowerCase(Locale.ROOT);
            int hits = 0;
            for (String w : words) {
                if (hay.contains(w)) {
                    hits++;
                }
            }
            return hits;
        }).reversed());

        List<CandidatePlace> top = matched.size() <= 20 ? new ArrayList<>(matched) : new ArrayList<>(matched.subList(0, 20));
        Collections.shuffle(top, new Random(seed));
        return top.size() <= k ? top : top.subList(0, k);
    }

    /** Empirical dense character 3-gram cosine baseline (for Requirement 2.4 comparison). */
    private static int evaluateCharNgramDenseBaseline(List<CandidatePlace> all) {
        int dim = 512;
        List<float[]> docVecs = new ArrayList<>(all.size());
        for (CandidatePlace cp : all) {
            docVecs.add(charNgramVector(
                    (cp.name() == null ? "" : cp.name()) + " "
                            + (cp.province() == null ? "" : cp.province()) + " "
                            + (cp.description() == null ? "" : cp.description()), dim));
        }
        int hits5 = 0;
        for (BenchmarkCase tc : BENCHMARK_QUERIES) {
            float[] qVec = charNgramVector(tc.destination() + " " + tc.interests() + " " + tc.freeText(), dim);
            List<Integer> order = new ArrayList<>(all.size());
            double[] sims = new double[all.size()];
            for (int i = 0; i < all.size(); i++) {
                sims[i] = dot(qVec, docVecs.get(i));
                order.add(i);
            }
            order.sort(Comparator.comparingDouble((Integer i) -> sims[i]).reversed());
            List<CandidatePlace> top5 = new ArrayList<>(5);
            for (int i = 0; i < Math.min(5, order.size()); i++) {
                top5.add(all.get(order.get(i)));
            }
            if (firstMatchingRank(top5, tc.expectedSubstringsAsc()) >= 1) {
                hits5++;
            }
        }
        return hits5;
    }

    private static float[] charNgramVector(String text, int dim) {
        float[] v = new float[dim];
        String s = " " + VietnameseTextNormalizer.normalizeAccented(text) + " ";
        for (int i = 0; i <= s.length() - 3; i++) {
            int h = (s.substring(i, i + 3).hashCode() & 0x7fffffff) % dim;
            v[h] += 1.0f;
        }
        double norm = 0.0;
        for (float f : v) {
            norm += f * f;
        }
        norm = Math.sqrt(norm);
        if (norm > 0.0) {
            for (int i = 0; i < dim; i++) {
                v[i] /= (float) norm;
            }
        }
        return v;
    }

    private static double dot(float[] a, float[] b) {
        double s = 0.0;
        for (int i = 0; i < a.length; i++) {
            s += a[i] * b[i];
        }
        return s;
    }

    private static int firstMatchingRank(List<CandidatePlace> list, List<String> expectedAsc) {
        for (int i = 0; i < list.size(); i++) {
            CandidatePlace cp = list.get(i);
            String hay = VietnameseTextNormalizer.normalizeAscii(
                    (cp.name() == null ? "" : cp.name()) + " " + (cp.address() == null ? "" : cp.address()));
            for (String exp : expectedAsc) {
                if (hay.contains(exp)) {
                    return i + 1;
                }
            }
        }
        return -1;
    }

    private static boolean hasForbiddenAttribute(List<CandidatePlace> list, String attr) {
        for (CandidatePlace cp : list) {
            PlaceDocument doc = PlaceMetadataExtractor.fromCandidate(cp);
            if ("seafood_heavy".equals(attr) && !cp.isRestaurant()) {
                continue;
            }
            if (doc.hasAttribute(attr)) {
                return true;
            }
        }
        return false;
    }

    private static int countDistinctTypes(List<CandidatePlace> list) {
        Set<String> types = new HashSet<>();
        for (CandidatePlace cp : list) {
            if (cp.placeTypeCode() != null) {
                types.add(cp.placeTypeCode());
            }
        }
        return types.size();
    }

    private static List<CandidatePlace> loadRawBundledForLegacyBaseline(Path p) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(p.toFile());
        List<CandidatePlace> list = new ArrayList<>(root.size());
        for (JsonNode n : root) {
            String id = n.path("google_place_id").asText(null);
            String name = n.path("name").asText(null);
            if (id == null || name == null) {
                continue;
            }
            String pt = n.path("place_type").asText("ATTRACTION");
            list.add(new CandidatePlace(
                    id, name, CandidatePlace.toTypeLabel(pt), pt,
                    n.path("province").asText(""),
                    n.path("address").asText(""),
                    n.path("summary").asText(null),
                    null,
                    n.hasNonNull("latitude") ? n.get("latitude").asDouble() : null,
                    n.hasNonNull("longitude") ? n.get("longitude").asDouble() : null,
                    null, null));
        }
        return list;
    }
}
