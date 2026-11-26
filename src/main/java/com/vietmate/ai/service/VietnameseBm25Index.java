package com.vietmate.ai.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * In-memory Okapi BM25 lexical index for Vietnamese places (Requirement 2.3: Hybrid BM25 + Vector Search).
 *
 * <p>Uses standard BM25 parameters ({@code k1 = 1.5}, {@code b = 0.75}) over normalized accented + ASCII
 * unigrams, bigrams, and place-name aliases from {@link VietnameseTextNormalizer}, with 3x field boost
 * on {@code name} so exact Vietnamese proper nouns and landmarks rank accurately.</p>
 */
public final class VietnameseBm25Index {

    private static final double K1 = 1.5;
    private static final double B = 0.75;

    private static final Set<String> STOP_WORDS = Set.of(
            "ở", "tại", "của", "và", "có", "những", "các", "một", "đi", "chơi", "du", "lịch",
            "nơi", "chỗ", "điểm", "đẹp", "nổi", "tiếng", "nhất", "tốt", "hay", "nào", "gì",
            "cho", "với", "trong", "ngoài", "trên", "dưới", "gần", "xa", "tỉnh", "thành",
            "cần", "tìm", "muốn", "tham", "quan", "ngắm", "rất", "đến", "ngày", "đêm"
    );

    public record ScoredDoc(PlaceDocument doc, double bm25Score, double normalizedScore) {
    }

    private final List<PlaceDocument> docs;
    private final List<Map<String, Integer>> docTermFreqs;
    private final int[] docLengths;
    private final double avgDocLength;
    private final Map<String, Integer> docFreqs;

    public VietnameseBm25Index(List<PlaceDocument> documents) {
        this.docs = documents == null ? List.of() : List.copyOf(documents);
        int n = this.docs.size();
        this.docTermFreqs = new ArrayList<>(n);
        this.docLengths = new int[n];
        this.docFreqs = new HashMap<>();

        long totalLen = 0L;
        for (int i = 0; i < n; i++) {
            PlaceDocument d = this.docs.get(i);
            Map<String, Integer> tf = new HashMap<>();
            int len = 0;

            // Field 1: Place Name (3x weight for proper-noun precision)
            List<String> nameTerms = VietnameseTextNormalizer.tokenizeForBm25(d.name(), STOP_WORDS);
            for (String t : nameTerms) {
                int w = t.startsWith("bg_") ? 4 : 3;
                tf.merge(t, w, Integer::sum);
                len += w;
            }

            // Field 2: City/District + Province + Type label + Inferred attributes (1x-2x weight)
            String metaText = (d.cityOrDistrict() == null ? "" : d.cityOrDistrict()) + " "
                    + (d.province() == null ? "" : d.province()) + " "
                    + (d.candidate() != null && d.candidate().typeLabel() != null ? d.candidate().typeLabel() : "") + " "
                    + attributesToVietnameseTerms(d.inferredAttributes());
            for (String t : VietnameseTextNormalizer.tokenizeForBm25(metaText, STOP_WORDS)) {
                tf.merge(t, 2, Integer::sum);
                len += 2;
            }

            // Field 3: Summary / Description (1x weight)
            String desc = d.candidate() != null ? d.candidate().description() : null;
            for (String t : VietnameseTextNormalizer.tokenizeForBm25(desc, STOP_WORDS)) {
                tf.merge(t, 1, Integer::sum);
                len += 1;
            }

            docTermFreqs.add(tf);
            docLengths[i] = Math.max(1, len);
            totalLen += docLengths[i];

            Set<String> uniqueTerms = new HashSet<>(tf.keySet());
            for (String ut : uniqueTerms) {
                docFreqs.merge(ut, 1, Integer::sum);
            }
        }
        this.avgDocLength = n == 0 ? 1.0 : (double) totalLen / n;
    }

    public int size() {
        return docs.size();
    }

    public List<PlaceDocument> documents() {
        return docs;
    }

    /**
     * Scores all documents matching at least one query term (or all documents in {@code candidateSubsetIndices}
     * if provided) using Okapi BM25, returning up to {@code topK} sorted descending.
     */
    public List<ScoredDoc> search(String query, List<Integer> candidateSubsetIndices, int topK) {
        if (docs.isEmpty()) {
            return List.of();
        }
        List<String> rawQueryTerms = VietnameseTextNormalizer.tokenizeForBm25(query, STOP_WORDS);
        boolean queryHasDiacritics = VietnameseTextNormalizer.hasVietnameseDiacritics(query);

        // Deduplicate query terms while weighting accented terms higher when the user typed diacritics
        Map<String, Double> queryWeights = new HashMap<>();
        for (String qt : rawQueryTerms) {
            double w;
            if (qt.startsWith("bg_acc:")) {
                w = 1.6;
            } else if (qt.startsWith("acc:")) {
                w = 1.2;
            } else if (qt.startsWith("bg_asc:")) {
                w = queryHasDiacritics ? 0.55 : 1.35;
            } else {
                w = queryHasDiacritics ? 0.45 : 1.0;
            }
            queryWeights.merge(qt, w, Math::max);
        }

        int totalDocs = docs.size();
        int count = candidateSubsetIndices != null ? candidateSubsetIndices.size() : totalDocs;
        List<ScoredDoc> scored = new ArrayList<>(Math.min(count, Math.max(16, topK * 2)));
        double maxRaw = 0.0;

        double[] rawScores = new double[count];
        for (int pos = 0; pos < count; pos++) {
            int docIdx = candidateSubsetIndices != null ? candidateSubsetIndices.get(pos) : pos;
            Map<String, Integer> tfMap = docTermFreqs.get(docIdx);
            int dl = docLengths[docIdx];
            double normFactor = K1 * (1.0 - B + B * (dl / avgDocLength));

            double score = 0.0;
            for (Map.Entry<String, Double> qe : queryWeights.entrySet()) {
                Integer tfObj = tfMap.get(qe.getKey());
                if (tfObj == null || tfObj <= 0) {
                    continue;
                }
                int df = docFreqs.getOrDefault(qe.getKey(), 0);
                double idf = Math.log(1.0 + (totalDocs - df + 0.5) / (df + 0.5));
                double tf = tfObj.doubleValue();
                double tfSat = (tf * (K1 + 1.0)) / (tf + normFactor);
                score += qe.getValue() * idf * tfSat;
            }
            rawScores[pos] = score;
            if (score > maxRaw) {
                maxRaw = score;
            }
        }

        for (int pos = 0; pos < count; pos++) {
            int docIdx = candidateSubsetIndices != null ? candidateSubsetIndices.get(pos) : pos;
            double raw = rawScores[pos];
            // When query has no terms (pure destination browse), keep candidates with neutral 0.50 lexical score
            if (queryWeights.isEmpty()) {
                scored.add(new ScoredDoc(docs.get(docIdx), 0.0, 0.50));
            } else if (raw > 0.0 || candidateSubsetIndices != null) {
                double norm = maxRaw > 0.0 ? Math.min(1.0, raw / maxRaw) : 0.0;
                scored.add(new ScoredDoc(docs.get(docIdx), raw, norm));
            }
        }

        scored.sort(Comparator
                .comparingDouble(ScoredDoc::bm25Score).reversed()
                .thenComparing((ScoredDoc sd) -> sd.doc().rating() != null ? sd.doc().rating().doubleValue() : 0.0,
                        Comparator.reverseOrder()));

        return topK > 0 && scored.size() > topK ? scored.subList(0, topK) : scored;
    }

    /**
     * Hybrid fusion of Vector Cosine score (calibrated to [0, 1]) and BM25 score (normalized to [0, 1])
     * plus Reciprocal Rank Fusion (RRF, k = 60) so exact proper-noun BM25 hits and semantic vector hits
     * reinforce each other cleanly.
     */
    public static double fuseHybridScore(
            double calibratedVectorScore,
            int vectorRank1Based,
            double normalizedBm25Score,
            int bm25Rank1Based,
            boolean hasVectorSignal) {

        if (!hasVectorSignal) {
            return normalizedBm25Score;
        }
        double rrfVec = vectorRank1Based > 0 ? 1.0 / (60.0 + vectorRank1Based) : 0.0;
        double rrfBm25 = bm25Rank1Based > 0 ? 1.0 / (60.0 + bm25Rank1Based) : 0.0;
        // Max possible RRF (rank 1 in both) = 2 / 61 = 0.032787 -> normalize to [0, 1]
        double rrfNorm = Math.min(1.0, (rrfVec + rrfBm25) / (2.0 / 61.0));

        return 0.45 * calibratedVectorScore + 0.35 * normalizedBm25Score + 0.20 * rrfNorm;
    }

    private static String attributesToVietnameseTerms(Set<String> attrs) {
        if (attrs == null || attrs.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String a : attrs) {
            switch (a) {
                case "vegetarian_friendly" -> sb.append(" chay ăn chay thuần chay ");
                case "halal_friendly" -> sb.append(" halal ấn độ ");
                case "suitable_kids" -> sb.append(" trẻ em gia đình vui chơi ");
                case "suitable_elderly" -> sb.append(" người già thư thái bằng phẳng ");
                case "wheelchair_accessible" -> sb.append(" xe lăn dễ tiếp cận ");
                case "indoor" -> sb.append(" trong nhà bảo tàng mái che ");
                case "local_specialty" -> sb.append(" đặc sản địa phương truyền thống ");
                case "scenic_photo" -> sb.append(" chụp ảnh cảnh đẹp ngắm cảnh ");
                case "evening_vibrant" -> sb.append(" chợ đêm phố đi bộ buổi tối ");
                default -> { }
            }
        }
        return sb.toString();
    }
}
