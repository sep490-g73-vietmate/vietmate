package com.vietmate.ai.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.vietmate.ai.dto.PlaceSearchResult;

/**
 * Indexes the team place database (places.source = 'PLACE_DB') into Qdrant and
 * runs hybrid semantic + keyword search over it with Vietnamese queries.
 * <p>Places are read with plain SQL (read-only, plus places.vector_id) so the ai module
 * does not depend on the place module's repositories.</p>
 */
@Service
public class PlaceEmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(PlaceEmbeddingService.class);

    /** Upsert this many points per Qdrant request. */
    private static final int UPSERT_BATCH = 100;

    /**
     * Gemini-embedding-001 packs unrelated Vietnamese tourism texts around 0.50–0.60 cosine.
     * Calibrating [COSINE_FLOOR, COSINE_FLOOR + COSINE_SPAN] -> [0.0, 1.0] separates good matches from noise.
     */
    private static final double COSINE_FLOOR = 0.50;
    private static final double COSINE_SPAN = 0.30;

    /** Default minimum score cutoff to filter out irrelevant noise. */
    public static final double DEFAULT_MIN_SCORE = 0.25;

    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{M}+");
    private static final Pattern NON_ALNUM_UNICODE = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern NON_ALNUM_ASCII = Pattern.compile("[^a-z0-9]+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private static final String SELECT_PLACES = """
            SELECT id, google_place_id, name, address, province, place_type, description,
                   opening_hours, ticket_price, rating, latitude, longitude
            FROM places
            WHERE source = 'PLACE_DB'
            ORDER BY id
            """;

    /**
     * Accented Vietnamese stop words (function words and generic travel verbs/adjectives).
     * Never includes domain nouns like "phố", "cổ", "thành", "chợ", "đền", "biển", "đảo".
     */
    private static final Set<String> STOP_WORDS_ACCENTED = Set.of(
            "ở", "tại", "của", "và", "có", "những", "các", "một", "đi", "chơi", "du", "lịch",
            "nơi", "chỗ", "điểm", "đẹp", "nổi", "tiếng", "nhất", "tốt", "hay", "nào", "gì",
            "cho", "với", "trong", "ngoài", "trên", "dưới", "gần", "xa", "tỉnh",
            "cần", "tìm", "muốn", "tham", "quan", "ngắm", "check", "in", "checkin", "view", "rất", "đến");

    /** ASCII stop words used only when the user types an unaccented query. */
    private static final Set<String> STOP_WORDS_ASCII = Set.of(
            "o", "tai", "cua", "va", "co", "nhung", "cac", "mot", "di", "choi", "du", "lich",
            "noi", "diem", "dep", "tieng", "nhat", "tot", "hay", "nao", "gi",
            "voi", "trong", "ngoai", "tren", "duoi", "gan", "xa", "tinh",
            "can", "tim", "muon", "tham", "quan", "ngam", "check", "in", "checkin", "view", "rat");

    /** Famous cities/areas (including unaccented concatenated variants) mapped to pre-merger & 2025 province names. */
    private static final Map<String, List<String>> DESTINATION_TO_PROVINCES = createDestinationAliases();

    /** Vietnamese regions (Miền Bắc, Tây Bắc, Đông Bắc, Miền Trung, Tây Nguyên, Miền Nam, Miền Tây) -> provinces. */
    private static final Map<String, List<String>> REGION_TO_PROVINCES = createRegionMap();

    /**
     * Multi-word accented tourism phrase synonyms (>= 2 words only; never expands to a single word
     * like "biển", so "Biển Hồ" or "Nhà hàng Biển Đông" never gets a beach head-noun bonus).
     */
    private static final Map<String, List<String>> PHRASE_SYNONYMS_ACCENTED = Map.ofEntries(
            Map.entry("bãi biển", List.of("bãi tắm")),
            Map.entry("bãi tắm", List.of("bãi biển")),
            Map.entry("tắm biển", List.of("bãi biển", "bãi tắm")),
            Map.entry("săn mây", List.of("ngắm mây", "đồi chè", "cổng trời")),
            Map.entry("ngắm mây", List.of("săn mây", "đồi chè", "cổng trời")),
            Map.entry("cà phê", List.of("quán cà phê", "tiệm cà phê")),
            Map.entry("nhà thờ", List.of("giáo xứ", "thánh đường", "nhà thờ chính tòa")),
            Map.entry("cố đô", List.of("hoàng thành", "kinh thành")),
            Map.entry("phố cổ", List.of("khu phố cổ")),
            Map.entry("chợ đêm", List.of("khu chợ đêm")));

    /**
     * High-level place categories mapped to the exact {@code places.place_type} values in MySQL
     * and accented Vietnamese head-noun prefixes (used only when {@code place_type} is generic).
     */
    public enum IntentCategory {
        FOOD(Set.of("RESTAURANT", "FOOD"),
                List.of("nhà hàng", "quán ăn", "ẩm thực", "quán nhậu", "quán bún", "quán phở", "quán cơm", "tiệm ăn", "bếp")),
        CAFE(Set.of("CAFE", "COFFEE"),
                List.of("quán cà phê", "tiệm cà phê", "cà phê", "cafe", "coffee", "tiệm trà", "trà sữa")),
        LODGING(Set.of("HOTEL", "LODGING", "RESORT", "HOMESTAY"),
                List.of("khách sạn", "nhà nghỉ", "homestay", "resort", "villa", "khu nghỉ dưỡng")),
        MARKET(Set.of("MARKET", "SHOPPING"),
                List.of("chợ đêm", "chợ", "trung tâm thương mại", "siêu thị")),
        BEACH(Set.of("BEACH"),
                List.of("bãi biển", "bãi tắm", "đảo", "hòn", "vịnh", "bán đảo")),
        MUSEUM(Set.of("MUSEUM"),
                List.of("bảo tàng", "nhà trưng bày")),
        SPIRITUAL(Set.of("RELIGIOUS_SITE"),
                List.of("chùa", "đền", "miếu", "nhà thờ", "thiền viện", "thánh thất", "giáo xứ", "tịnh xá", "phủ")),
        NATURE(Set.of("NATURE", "PARK"),
                List.of("núi", "đỉnh", "đèo", "thác", "hồ", "rừng", "vườn quốc gia", "hang động", "hang", "động", "suối", "đồi", "thung lũng", "cổng trời")),
        HISTORICAL(Set.of("HISTORIC_SITE", "CULTURE"),
                List.of("di tích", "khu di tích", "dinh thự", "dinh", "cố đô", "hoàng thành", "kinh thành", "thành cổ", "phố cổ", "làng cổ", "địa đạo", "lăng")),
        SPORTS(Set.of("SPORTS"),
                List.of("sân vận động", "sân golf", "khu thể thao"));

        final Set<String> dbPlaceTypes;
        final List<String> accentedHeadNounPrefixes;

        IntentCategory(Set<String> dbPlaceTypes, List<String> accentedHeadNounPrefixes) {
            this.dbPlaceTypes = dbPlaceTypes;
            this.accentedHeadNounPrefixes = accentedHeadNounPrefixes;
        }

        public boolean isService() {
            return this == FOOD || this == CAFE || this == LODGING;
        }
    }

    public static final int DEFAULT_MAX_AUTO_DELETE = 20;

    private final JdbcTemplate jdbc;
    private final EmbeddingService embeddings;
    private final QdrantClient qdrant;
    private final String collection;
    private final int maxAutoDelete;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile String progressMessage = "IDLE";
    private volatile int pendingDeleteCount = 0;
    private volatile List<String> cachedProvinces = List.of();

    public PlaceEmbeddingService(JdbcTemplate jdbc, EmbeddingService embeddings, QdrantClient qdrant,
                                 String collection) {
        this(jdbc, embeddings, qdrant, collection, DEFAULT_MAX_AUTO_DELETE);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PlaceEmbeddingService(JdbcTemplate jdbc, EmbeddingService embeddings, QdrantClient qdrant,
                                 @Value("${vietmate.qdrant.places-collection}") String collection,
                                 @Value("${vietmate.qdrant.max-auto-delete:20}") int maxAutoDelete) {
        this.jdbc = jdbc;
        this.embeddings = embeddings;
        this.qdrant = qdrant;
        this.collection = collection;
        this.maxAutoDelete = maxAutoDelete > 0 ? maxAutoDelete : DEFAULT_MAX_AUTO_DELETE;
    }

    public boolean isWriteEnabled() {
        return qdrant != null && qdrant.isWriteEnabled();
    }

    public int pendingDeleteCount() {
        return pendingDeleteCount;
    }

    public int maxAutoDelete() {
        return maxAutoDelete;
    }

    public String collection() {
        return collection;
    }

    /** Exact number of vectors currently stored in Qdrant Cloud, or -1 if Qdrant cannot be reached. */
    public int qdrantPointCount() {
        try {
            return qdrant.countPoints(collection);
        } catch (Exception e) {
            log.debug("Could not fetch Qdrant point count for {}: {}", collection, e.getMessage());
            return -1;
        }
    }

    /** Summary of one sync run. */
    public record IndexResult(int totalPlaces, int embedded, int unchanged, int deleted) { }

    public boolean isRunning() {
        return running.get();
    }

    public String progressMessage() {
        return progressMessage;
    }

    /**
     * Start indexAllPlaces in a single background thread if not already running.
     * Prevents browser timeouts / auto-retries from spawning duplicate indexing threads.
     */
    public boolean startAsyncIndex(boolean recreate) {
        return startAsyncIndex(recreate, false);
    }

    public boolean startAsyncIndex(boolean recreate, boolean confirmBulkDelete) {
        if (!isWriteEnabled()) {
            progressMessage = QdrantClient.WRITE_DISABLED_MESSAGE;
            return false;
        }
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        pendingDeleteCount = 0;
        progressMessage = "STARTING";
        Thread.ofVirtual().name("qdrant-indexer").start(() -> {
            try {
                IndexResult r = indexAllPlaces(recreate, confirmBulkDelete);
                if (pendingDeleteCount <= 0) {
                    progressMessage = "DONE: embedded=" + r.embedded()
                            + ", unchanged=" + r.unchanged()
                            + ", deleted=" + r.deleted()
                            + ", total=" + r.totalPlaces();
                }
            } catch (Exception e) {
                progressMessage = "ERROR: " + e.getMessage();
                log.error("Background Qdrant sync failed", e);
            } finally {
                running.set(false);
            }
        });
        return true;
    }

    public IndexResult indexAllPlaces(boolean recreate) {
        return indexAllPlaces(recreate, false);
    }

    /**
     * Sync PLACE_DB places from MySQL to Qdrant. Only new or changed places are sent to Gemini
     * (detected with a hash of the payload stored in Qdrant), and points of deleted places are removed.
     * Point id = places.id. Each chunk is saved right away, so a failed run can simply be re-run.
     *
     * @param recreate drop and rebuild the collection first (re-embeds everything)
     * @param confirmBulkDelete explicit Admin confirmation when more than {@code maxAutoDelete} points would be deleted
     */
    public IndexResult indexAllPlaces(boolean recreate, boolean confirmBulkDelete) {
        if (!isWriteEnabled()) {
            throw new IllegalStateException(QdrantClient.WRITE_DISABLED_MESSAGE);
        }
        ensureCollection(recreate);
        cachedProvinces = List.of();

        List<Map<String, Object>> rows = jdbc.queryForList(SELECT_PLACES);
        Map<Long, String> indexed = qdrant.scrollPayloadField(collection, "content_hash");
        log.info("Found {} existing points in Qdrant collection {}, {} PLACE_DB rows in MySQL",
                indexed.size(), collection, rows.size());

        // Remove points whose place no longer exists in MySQL (DEF-87: stop & ask Admin if deleting > maxAutoDelete)
        Set<Long> dbIds = new HashSet<>();
        rows.forEach(r -> dbIds.add(rowId(r)));
        List<Long> stale = indexed.keySet().stream().filter(id -> !dbIds.contains(id)).toList();
        if (stale.size() > maxAutoDelete && !confirmBulkDelete) {
            pendingDeleteCount = stale.size();
            progressMessage = "CONFIRM_DELETE: Sắp xóa " + stale.size()
                    + " địa điểm khỏi Qdrant (vượt quá ngưỡng an toàn " + maxAutoDelete
                    + "). Đã tạm dừng — vui lòng kiểm tra lại DB hoặc xác nhận nếu chắc chắn muốn xóa.";
            log.warn("Stopping Qdrant sync: {} stale points exceeds threshold {}", stale.size(), maxAutoDelete);
            return new IndexResult(rows.size(), 0, indexed.size(), 0);
        }
        pendingDeleteCount = 0;
        if (!stale.isEmpty()) {
            qdrant.deletePoints(collection, stale);
        }

        // Keep only new / changed places (also refresh legacy points lacking content_hash if they now have hours/coords/prices)
        List<Map<String, Object>> changed = new ArrayList<>();
        List<Object[]> backfillVectorIds = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> payload = toPayload(row);
            long id = rowId(row);
            String existingHash = indexed.get(id);
            boolean hasRichMeta = row.get("opening_hours") != null
                    || row.get("latitude") != null
                    || row.get("ticket_price") != null;
            boolean alreadyIndexed = indexed.containsKey(id)
                    && (existingHash == null ? !hasRichMeta : payload.get("content_hash").equals(existingHash));
            if (!alreadyIndexed) {
                row.put("_payload", payload);
                changed.add(row);
            } else {
                backfillVectorIds.add(new Object[] { String.valueOf(id), id });
            }
        }

        if (!backfillVectorIds.isEmpty()) {
            jdbc.batchUpdate(
                    "UPDATE places SET vector_id = ? WHERE id = ? AND (vector_id IS NULL OR TRIM(vector_id) = '')",
                    backfillVectorIds);
        }

        int alreadyDone = rows.size() - changed.size();
        log.info("Skipping {} already-indexed places; {} places remaining to embed", alreadyDone, changed.size());
        progressMessage = String.format("RUNNING: %d/%d places indexed (%d remaining)",
                alreadyDone, rows.size(), changed.size());

        for (int i = 0; i < changed.size(); i += UPSERT_BATCH) {
            List<Map<String, Object>> chunk = changed.subList(i, Math.min(i + UPSERT_BATCH, changed.size()));
            List<List<Float>> vectors = embeddings.embedDocuments(
                    chunk.stream().map(PlaceEmbeddingService::toEmbeddingText).toList());

            List<Map<String, Object>> points = new ArrayList<>(chunk.size());
            for (int j = 0; j < chunk.size(); j++) {
                points.add(Map.of(
                        "id", rowId(chunk.get(j)),
                        "vector", vectors.get(j),
                        "payload", chunk.get(j).get("_payload")));
            }
            qdrant.upsert(collection, points);

            // Remember the Qdrant point id on the place row (places.vector_id)
            jdbc.batchUpdate("UPDATE places SET vector_id = ? WHERE id = ?",
                    chunk.stream().map(r -> new Object[] { String.valueOf(r.get("id")), r.get("id") }).toList());
            int doneChanged = Math.min(i + UPSERT_BATCH, changed.size());
            progressMessage = String.format("RUNNING: %d/%d total places indexed (this run: %d/%d)",
                    alreadyDone + doneChanged, rows.size(), doneChanged, changed.size());
            log.info("Synced {}/{} changed places (total in Qdrant: {}/{})",
                    doneChanged, changed.size(), alreadyDone + doneChanged, rows.size());
        }

        IndexResult result = new IndexResult(rows.size(), changed.size(), alreadyDone, stale.size());
        log.info("Qdrant sync of {}: {}", collection, result);
        return result;
    }

    /**
     * Embeds and upserts a single PLACE_DB row to Qdrant immediately after creation/edit,
     * and writes its point id back to {@code places.vector_id}.
     */
    public boolean indexSinglePlace(long placeId) {
        if (!isWriteEnabled()) {
            throw new IllegalStateException(QdrantClient.WRITE_DISABLED_MESSAGE);
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, google_place_id, name, address, province, place_type, description,
                       opening_hours, ticket_price, rating, latitude, longitude
                FROM places
                WHERE id = ? AND source = 'PLACE_DB'
                """, placeId);
        if (rows.isEmpty()) {
            return false;
        }
        Map<String, Object> row = rows.get(0);
        ensureCollection(false);
        cachedProvinces = List.of();

        Map<String, Object> payload = toPayload(row);
        List<List<Float>> vectors = embeddings.embedDocuments(List.of(toEmbeddingText(row)));
        if (vectors == null || vectors.isEmpty()) {
            return false;
        }
        long id = rowId(row);
        qdrant.upsert(collection, List.of(Map.of(
                "id", id,
                "vector", vectors.get(0),
                "payload", payload)));
        jdbc.update("UPDATE places SET vector_id = ? WHERE id = ?", String.valueOf(id), id);
        return true;
    }

    private static long rowId(Map<String, Object> row) {
        return ((Number) row.get("id")).longValue();
    }

    /** Semantic search across all provinces. */
    public List<PlaceSearchResult> search(String query, int limit) {
        return search(query, null, limit, DEFAULT_MIN_SCORE, false);
    }

    /** Semantic search with optional province filter. */
    public List<PlaceSearchResult> search(String query, String province, int limit) {
        return search(query, province, limit, DEFAULT_MIN_SCORE, false);
    }

    /**
     * Hybrid semantic + keyword search with a Vietnamese query.
     *
     * @param query    Vietnamese search query (accented or unaccented)
     * @param province optional explicit province or region filter
     * @param limit    max results to return
     * @param minScore minimum final score cutoff (e.g. 0.25)
     * @param explain  when true, attaches a {@code debug} breakdown map to each result
     */
    @SuppressWarnings("unchecked")
    public List<PlaceSearchResult> search(String query, String province, int limit, double minScore, boolean explain) {
        return searchWithMetadataFilters(query, province, null, null, null, List.of(), limit, minScore, explain);
    }

    /**
     * Requirement 2.2 & 2.5: Hybrid search with pre-filtering on Qdrant payload metadata
     * (province, place_type, radius bounding-box around anchor, max ticket price, and specialRequestCodes)
     * BEFORE vector similarity search, plus Vietnamese abbreviation/alias normalization.
     */
    @SuppressWarnings("unchecked")
    public List<PlaceSearchResult> searchWithMetadataFilters(
            String query,
            String province,
            com.vietmate.place.dto.LatLng anchor,
            Double maxRadiusKm,
            Long maxTicketPriceVnd,
            java.util.Collection<String> specialRequestCodes,
            int limit,
            double minScore,
            boolean explain) {

        String expandedQuery = VietnameseTextNormalizer.normalizeAndExpand(query);
        String effectiveQuery = expandedQuery.isEmpty() ? query : expandedQuery;
        List<Float> vector = embeddings.embedQuery(effectiveQuery);

        DetectedLocation loc = detectLocation(effectiveQuery, province);
        String topicQuery = stripLocationTokens(effectiveQuery, loc.matchedAsciiPhrase());
        EnumSet<IntentCategory> queryIntents = detectQueryIntents(topicQuery);

        Map<String, List<String>> mustFilter = new HashMap<>();
        if (!loc.provinces().isEmpty()) {
            mustFilter.put("province", loc.provinces());
        }

        // 70% of DB rows are RESTAURANT; exclude RESTAURANT in Qdrant when the user is not asking for food
        boolean wantsService = queryIntents.stream().anyMatch(IntentCategory::isService);
        Map<String, List<String>> mustNotFilter = new HashMap<>();
        if (!wantsService) {
            mustNotFilter.put("place_type", List.of("RESTAURANT"));
        }
        Set<String> codeSet = new HashSet<>(SpecialRequestCatalog.normalizeLenient(specialRequestCodes));
        if (codeSet.contains("wheelchair")) {
            mustNotFilter.put("inferred_attributes", List.of("extreme_climb"));
        }
        if (codeSet.contains("allergy_seafood")) {
            mustNotFilter.put("inferred_attributes", List.of("seafood_heavy"));
        }

        Map<String, QdrantClient.RangeBound> rangeFilter = new HashMap<>();
        if (anchor != null && maxRadiusKm != null && maxRadiusKm > 0 && maxRadiusKm <= 120.0) {
            double latDelta = maxRadiusKm / 111.0;
            double cosLat = Math.max(0.2, Math.cos(Math.toRadians(anchor.latitude())));
            double lngDelta = maxRadiusKm / (111.0 * cosLat);
            rangeFilter.put("latitude", new QdrantClient.RangeBound(
                    anchor.latitude() - latDelta, anchor.latitude() + latDelta));
            rangeFilter.put("longitude", new QdrantClient.RangeBound(
                    anchor.longitude() - lngDelta, anchor.longitude() + lngDelta));
        }
        if (maxTicketPriceVnd != null && maxTicketPriceVnd >= 0) {
            rangeFilter.put("ticket_price", new QdrantClient.RangeBound(null, maxTicketPriceVnd.doubleValue()));
        }

        int candidatePool = Math.min(Math.max(limit * 10, 60), 120);
        Map<String, List<String>> effMust = mustFilter.isEmpty() ? null : mustFilter;
        Map<String, List<String>> effMustNot = mustNotFilter.isEmpty() ? null : mustNotFilter;
        Map<String, QdrantClient.RangeBound> effRange = rangeFilter.isEmpty() ? null : rangeFilter;

        List<Map<String, Object>> rawHits = effRange != null
                ? qdrant.searchWithRanges(collection, vector, candidatePool, effMust, effMustNot, effRange)
                : qdrant.searchAny(collection, vector, candidatePool, effMust, effMustNot);

        // Graceful fallback if older Qdrant points don't have lat/lng/price indexed yet
        if (rawHits.isEmpty() && effRange != null) {
            rawHits = qdrant.searchAny(collection, vector, candidatePool, effMust, Map.of("place_type",
                    wantsService ? List.of() : List.of("RESTAURANT")));
        }
        if (rawHits.isEmpty() && !StringUtils.hasText(province) && effMust != null) {
            rawHits = qdrant.searchAny(collection, vector, candidatePool, null,
                    !wantsService ? Map.of("place_type", List.of("RESTAURANT")) : null);
        }

        List<PlaceSearchResult> candidates = rawHits.stream()
                .map(hit -> {
                    Map<String, Object> p = (Map<String, Object>) hit.get("payload");
                    return new PlaceSearchResult(
                            ((Number) hit.get("id")).longValue(),
                            ((Number) hit.get("score")).doubleValue(),
                            (String) p.get("name"),
                            (String) p.get("province"),
                            (String) p.get("place_type"),
                            (String) p.get("address"),
                            (String) p.get("description"),
                            toDecimal(p.get("ticket_price")),
                            toDecimal(p.get("rating")));
                })
                .toList();

        return rerank(query, loc, topicQuery, queryIntents, candidates, limit, minScore, explain);
    }

    record DetectedLocation(List<String> provinces, String subDestinationAccented,
                            String subDestinationAscii, String matchedAsciiPhrase) { }

    DetectedLocation detectLocation(String query, String explicitProvince) {
        List<String> dbProvinces = getDbProvinces();
        if (StringUtils.hasText(explicitProvince)) {
            List<String> regionProvs = matchRegion(explicitProvince, dbProvinces);
            if (!regionProvs.isEmpty()) {
                return new DetectedLocation(regionProvs, null, null, normalizeAscii(explicitProvince));
            }
            String matchedDb = matchDbProvince(explicitProvince, dbProvinces);
            String target = matchedDb != null ? matchedDb : explicitProvince.trim();
            return new DetectedLocation(List.of(target), null, null, normalizeAscii(explicitProvince));
        }

        String asciiQuery = " " + normalizeAscii(query) + " ";
        // 1. Multi-province regions first (e.g. "miền bắc", "tây bắc", "miền trung", "miền nam", "miền tây")
        for (Map.Entry<String, List<String>> entry : REGION_TO_PROVINCES.entrySet()) {
            String regionAscii = normalizeAscii(entry.getKey());
            if (asciiQuery.contains(" " + regionAscii + " ")) {
                List<String> resolved = resolveProvinces(entry.getValue(), dbProvinces);
                if (!resolved.isEmpty()) {
                    return new DetectedLocation(resolved, null, null, regionAscii);
                }
            }
        }
        // 2. Sub-destination aliases (including concatenated forms like "dalat", "phuquoc", "nhatrang")
        for (Map.Entry<String, List<String>> entry : DESTINATION_TO_PROVINCES.entrySet()) {
            String aliasAscii = normalizeAscii(entry.getKey());
            if (asciiQuery.contains(" " + aliasAscii + " ")) {
                List<String> resolved = resolveProvinces(entry.getValue(), dbProvinces);
                String subAccented = normalizeAccented(entry.getKey());
                return new DetectedLocation(resolved, subAccented, aliasAscii, aliasAscii);
            }
        }
        // 3. Actual DB province names (longest first)
        for (String p : dbProvinces) {
            String pAscii = normalizeAscii(p);
            if (!pAscii.isEmpty() && asciiQuery.contains(" " + pAscii + " ")) {
                return new DetectedLocation(List.of(p), null, null, pAscii);
            }
        }
        return new DetectedLocation(List.of(), null, null, null);
    }

    private static List<String> matchRegion(String text, List<String> dbProvinces) {
        String norm = normalizeAscii(text);
        for (Map.Entry<String, List<String>> entry : REGION_TO_PROVINCES.entrySet()) {
            if (normalizeAscii(entry.getKey()).equals(norm)) {
                return resolveProvinces(entry.getValue(), dbProvinces);
            }
        }
        return List.of();
    }

    private static List<String> resolveProvinces(List<String> canonicalProvinces, List<String> dbProvinces) {
        Set<String> out = new LinkedHashSet<>();
        for (String c : canonicalProvinces) {
            String matched = matchDbProvince(c, dbProvinces);
            if (matched != null) {
                out.add(matched);
            }
            out.add(c);
        }
        return List.copyOf(out);
    }

    private static String matchDbProvince(String candidate, List<String> dbProvinces) {
        String target = normalizeAscii(candidate);
        for (String p : dbProvinces) {
            String pNorm = normalizeAscii(p);
            if (pNorm.equals(target) || pNorm.endsWith(" " + target) || target.endsWith(" " + pNorm)) {
                return p;
            }
        }
        return null;
    }

    private List<String> getDbProvinces() {
        List<String> current = cachedProvinces;
        if (!current.isEmpty()) {
            return current;
        }
        try {
            List<String> list = jdbc.queryForList(
                    "SELECT DISTINCT province FROM places WHERE source = 'PLACE_DB' AND province IS NOT NULL",
                    String.class);
            list.sort(Comparator.comparingInt(String::length).reversed());
            cachedProvinces = List.copyOf(list);
            return cachedProvinces;
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * Removes the matched location tokens from {@code query} by comparing each token's ASCII form,
     * so unaccented queries like "san may o da lat" or "san may dalat" cleanly strip "da lat" / "dalat".
     */
    static String stripLocationTokens(String query, String matchedAsciiPhrase) {
        if (!StringUtils.hasText(query) || !StringUtils.hasText(matchedAsciiPhrase)) {
            return query == null ? "" : query;
        }
        String[] rawTokens = WHITESPACE.split(normalizeAccented(query));
        String[] locTokens = WHITESPACE.split(matchedAsciiPhrase.trim());
        if (rawTokens.length == 0 || locTokens.length == 0) {
            return query;
        }

        boolean[] remove = new boolean[rawTokens.length];
        for (int i = 0; i <= rawTokens.length - locTokens.length; i++) {
            boolean match = true;
            for (int j = 0; j < locTokens.length; j++) {
                if (!normalizeAscii(rawTokens[i + j]).equals(locTokens[j])) {
                    match = false;
                    break;
                }
            }
            if (match) {
                for (int j = 0; j < locTokens.length; j++) {
                    remove[i + j] = true;
                }
                // Also drop a preceding location preposition ("ở", "tại", "o", "tai")
                if (i > 0) {
                    String prevAscii = normalizeAscii(rawTokens[i - 1]);
                    if ("o".equals(prevAscii) || "tai".equals(prevAscii)) {
                        remove[i - 1] = true;
                    }
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rawTokens.length; i++) {
            if (!remove[i]) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(rawTokens[i]);
            }
        }
        return sb.toString();
    }

    /** Precomputed normalized strings and categories for one candidate (avoids repeated regex calls). */
    private record PreparedCandidate(
            PlaceSearchResult raw,
            String coreNameAccented,
            String coreNameAscii,
            String descAccented,
            String descAscii,
            String allAccented,
            String allAscii,
            IntentCategory dbCategory,
            IntentCategory headCategory,
            IntentCategory effectiveCategory) { }

    List<PlaceSearchResult> rerank(String query, DetectedLocation loc, String topicQuery,
                                   EnumSet<IntentCategory> queryIntents,
                                   List<PlaceSearchResult> candidates, int limit,
                                   double minScore, boolean explain) {
        if (candidates.isEmpty()) {
            return List.of();
        }

        // 1. Strict region/province guard: drop any candidate outside the detected location
        if (!loc.provinces().isEmpty()) {
            Set<String> allowedAscii = new HashSet<>();
            loc.provinces().forEach(p -> allowedAscii.add(normalizeAscii(p)));
            List<PlaceSearchResult> regionFiltered = candidates.stream()
                    .filter(c -> c.province() != null && isProvinceInSet(c.province(), allowedAscii))
                    .toList();
            if (!regionFiltered.isEmpty()) {
                candidates = regionFiltered;
            }
        }

        // Prepare each candidate once (single regex pass per candidate)
        List<PreparedCandidate> prepared = new ArrayList<>(candidates.size());
        for (PlaceSearchResult c : candidates) {
            String coreAcc = stripGenericPlacePrefixAccented(normalizeAccented(c.name()));
            String coreAsc = normalizeAscii(coreAcc);
            String descAcc = " " + normalizeAccented(c.description()) + " ";
            String descAsc = " " + normalizeAscii(c.description()) + " ";
            String addrAcc = " " + normalizeAccented(c.address()) + " ";
            String addrAsc = " " + normalizeAscii(c.address()) + " ";
            IntentCategory dbCat = classifyByDbType(c.placeType());
            IntentCategory headCat = detectHeadNounCategory(coreAcc);
            // Priority: DB place_type first; head noun only when DB place_type is generic (ATTRACTION, TOURIST_AREA, null)
            IntentCategory effectiveCat = dbCat != null ? dbCat : headCat;
            prepared.add(new PreparedCandidate(
                    c, coreAcc, coreAsc, descAcc, descAsc,
                    " " + coreAcc + " " + descAcc + addrAcc,
                    " " + coreAsc + " " + descAsc + addrAsc,
                    dbCat, headCat, effectiveCat));
        }

        // 2. Service guard: when the user is NOT asking for food/cafe/hotel, filter out service places
        boolean wantsService = queryIntents.stream().anyMatch(IntentCategory::isService);
        if (!wantsService) {
            List<PreparedCandidate> nonService = prepared.stream()
                    .filter(p -> p.effectiveCategory() == null || !p.effectiveCategory().isService())
                    .toList();
            if (!nonService.isEmpty()) {
                prepared = nonService;
            }
        }

        boolean queryHasDiacritics = hasVietnameseDiacritics(topicQuery);
        List<String> keywordsAcc = extractKeywordsAccented(topicQuery);
        List<String> keywordsAsc = extractKeywordsAscii(topicQuery);
        List<String> bigramsAcc = expandBigramsAccented(extractBigramsFromRawAccented(topicQuery));
        List<String> bigramsAsc = extractBigramsFromRawAscii(topicQuery);

        double[] lexicalScores = new double[prepared.size()];
        double maxLexical = 0.0;

        for (int i = 0; i < prepared.size(); i++) {
            PreparedCandidate p = prepared.get(i);
            String nameAccPadded = " " + p.coreNameAccented() + " ";
            String nameAscPadded = " " + p.coreNameAscii() + " ";

            boolean conflictingHead = !queryIntents.isEmpty()
                    && p.headCategory() != null
                    && !queryIntents.contains(p.headCategory());

            double lex = 0.0;
            // Primary: accented bigram matching (exact Vietnamese tones)
            boolean matchedBigram = false;
            for (String bg : bigramsAcc) {
                if (p.coreNameAccented().startsWith(bg + " ") || p.coreNameAccented().equals(bg)) {
                    lex += 0.65;
                    matchedBigram = true;
                    break;
                } else if (!conflictingHead && nameAccPadded.contains(" " + bg + " ")) {
                    lex += 0.45;
                    matchedBigram = true;
                    break;
                } else if (p.descAccented().contains(" " + bg + " ")) {
                    lex += 0.25;
                    matchedBigram = true;
                }
            }
            // Fallback: unaccented bigram matching with lower weight ONLY when the query itself was unaccented
            if (!matchedBigram && !queryHasDiacritics) {
                for (String bg : bigramsAsc) {
                    if (p.coreNameAscii().startsWith(bg + " ") || p.coreNameAscii().equals(bg)) {
                        lex += 0.48;
                        break;
                    } else if (!conflictingHead && nameAscPadded.contains(" " + bg + " ")) {
                        lex += 0.32;
                        break;
                    } else if (p.descAscii().contains(" " + bg + " ")) {
                        lex += 0.18;
                    }
                }
            }

            // Individual keyword coverage (accented primary, ASCII fallback with 0.7x weight for unaccented queries)
            if (!keywordsAcc.isEmpty()) {
                int matchedInName = 0;
                int matchedAnywhere = 0;
                for (String kw : keywordsAcc) {
                    if (!conflictingHead && nameAccPadded.contains(" " + kw + " ")) {
                        matchedInName++;
                        matchedAnywhere++;
                    } else if (p.allAccented().contains(" " + kw + " ")) {
                        matchedAnywhere++;
                    }
                }
                double weight = 1.0;
                if (matchedAnywhere == 0 && !queryHasDiacritics && !keywordsAsc.isEmpty()) {
                    weight = 0.7;
                    for (String kw : keywordsAsc) {
                        if (!conflictingHead && nameAscPadded.contains(" " + kw + " ")) {
                            matchedInName++;
                            matchedAnywhere++;
                        } else if (p.allAscii().contains(" " + kw + " ")) {
                            matchedAnywhere++;
                        }
                    }
                }
                int denom = Math.max(1, keywordsAcc.size());
                double coverage = (double) matchedAnywhere / denom;
                double nameCoverage = (double) matchedInName / denom;
                lex += weight * (0.25 * coverage + 0.15 * nameCoverage);
            }

            // Sub-destination boost (e.g. "đà lạt" inside Lâm Đồng, "phú quốc" inside An Giang)
            if (loc.subDestinationAscii() != null && p.allAscii().contains(" " + loc.subDestinationAscii() + " ")) {
                lex += 0.20;
            }

            lexicalScores[i] = Math.min(lex, 1.0);
            if (lexicalScores[i] > maxLexical) {
                maxLexical = lexicalScores[i];
            }
        }

        List<PlaceSearchResult> rescored = new ArrayList<>(prepared.size());
        for (int i = 0; i < prepared.size(); i++) {
            PreparedCandidate p = prepared.get(i);
            PlaceSearchResult c = p.raw();

            double calibratedSemantic = clamp((c.score() - COSINE_FLOOR) / COSINE_SPAN, 0.0, 1.0);
            double semanticPart = 0.55 * calibratedSemantic;
            double lexicalPart = 0.25 * lexicalScores[i];
            double categoryPart = 0.0;

            if (!queryIntents.isEmpty()) {
                boolean dbMatches = p.dbCategory() != null && queryIntents.contains(p.dbCategory());
                boolean headMatches = p.headCategory() != null && queryIntents.contains(p.headCategory());
                boolean dbConflicts = p.dbCategory() != null && !queryIntents.contains(p.dbCategory());
                boolean headConflicts = p.headCategory() != null && !queryIntents.contains(p.headCategory());

                if (dbMatches || headMatches) {
                    categoryPart = (dbMatches && headMatches) ? 0.16 : 0.14;
                } else if (dbConflicts && headConflicts) {
                    // Both DB place_type and head noun disagree with query intent -> strong penalty
                    categoryPart = p.effectiveCategory().isService() ? -0.32 : -0.22;
                } else if (dbConflicts || headConflicts) {
                    // Only one signal disagrees -> mild penalty
                    categoryPart = (p.effectiveCategory() != null && p.effectiveCategory().isService()) ? -0.15 : -0.08;
                }
            } else {
                categoryPart = 0.10 * calibratedSemantic;
            }

            double qualityPart = StringUtils.hasText(c.description()) ? 0.035 : -0.025;
            if (c.rating() != null && c.rating().doubleValue() > 0) {
                qualityPart += 0.015 * Math.min(c.rating().doubleValue() / 5.0, 1.0);
            }

            double penaltyPart = (maxLexical >= 0.40 && lexicalScores[i] < 0.05) ? -0.10 : 0.0;

            double total = semanticPart + lexicalPart + categoryPart + qualityPart + penaltyPart;
            double finalScore = Math.round(clamp(total, 0.01, 0.99) * 10000.0) / 10000.0;

            if (finalScore < minScore) {
                continue;
            }

            Map<String, Object> debug = null;
            if (explain) {
                debug = new LinkedHashMap<>();
                debug.put("rawCosine", round4(c.score()));
                debug.put("semantic", round4(semanticPart));
                debug.put("lexical", round4(lexicalPart));
                debug.put("category", round4(categoryPart));
                debug.put("quality", round4(qualityPart));
                debug.put("penalty", round4(penaltyPart));
                debug.put("dbCategory", p.dbCategory() == null ? null : p.dbCategory().name());
                debug.put("headCategory", p.headCategory() == null ? null : p.headCategory().name());
                debug.put("queryIntents", queryIntents.stream().map(Enum::name).toList());
                debug.put("detectedProvinces", loc.provinces());
            }

            rescored.add(new PlaceSearchResult(
                    c.placeId(), finalScore, c.name(), c.province(), c.placeType(),
                    c.address(), c.description(), c.ticketPrice(), c.rating(), debug));
        }

        rescored.sort(Comparator.comparingDouble(PlaceSearchResult::score).reversed());
        return rescored.subList(0, Math.min(limit, rescored.size()));
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    /** Strips generic Vietnamese tourism prefixes while keeping Vietnamese diacritics intact. */
    static String stripGenericPlacePrefixAccented(String accentedName) {
        for (String prefix : List.of(
                "điểm du lịch sinh thái ", "khu du lịch sinh thái ", "điểm du lịch ", "khu du lịch ",
                "khu danh thắng ", "danh thắng ", "thắng cảnh ")) {
            if (accentedName.startsWith(prefix) && accentedName.length() > prefix.length()) {
                return accentedName.substring(prefix.length()).trim();
            }
        }
        return accentedName;
    }

    /**
     * Detects head-noun category ONLY on accented Vietnamese text, avoiding false positives
     * like "Phú Quốc" -> phủ, "Đỉnh Fansipan" -> dinh, "Đồng Văn" -> động, "Hàng Mã" -> hang, "Vinh" -> vịnh.
     */
    static IntentCategory detectHeadNounCategory(String accentedCoreName) {
        if (!StringUtils.hasText(accentedCoreName)) {
            return null;
        }
        String padded = accentedCoreName.trim() + " ";
        // Guard against "Hồ Chí Minh ..." being mistaken for a lake ("hồ ")
        if (padded.startsWith("hồ chí minh ")) {
            return null;
        }
        // Guard against Hanoi's "Hàng ..." streets ("Hàng Mã", "Hàng Bè", "Hàng Đào" have 'à', not "hang ")
        for (IntentCategory cat : IntentCategory.values()) {
            for (String prefix : cat.accentedHeadNounPrefixes) {
                if (padded.startsWith(prefix + " ")) {
                    return cat;
                }
            }
        }
        return null;
    }

    /** Step 1 of classifyPlace: specific DB place_type values (returns null for ATTRACTION, TOURIST_AREA, null). */
    static IntentCategory classifyByDbType(String placeType) {
        if (!StringUtils.hasText(placeType)) {
            return null;
        }
        String pt = placeType.trim().toUpperCase(Locale.ROOT);
        for (IntentCategory cat : IntentCategory.values()) {
            if (cat.dbPlaceTypes.contains(pt)) {
                return cat;
            }
        }
        return null;
    }

    /**
     * Classifies a place using its DB {@code place_type} FIRST, falling back to the accented
     * head noun only when {@code place_type} is generic ({@code ATTRACTION}, {@code TOURIST_AREA}, {@code null}).
     */
    public static IntentCategory classifyPlace(String placeType, String rawOrAccentedName) {
        IntentCategory byDb = classifyByDbType(placeType);
        if (byDb != null) {
            return byDb;
        }
        String coreAccented = stripGenericPlacePrefixAccented(normalizeAccented(rawOrAccentedName));
        return detectHeadNounCategory(coreAccented);
    }

    /**
     * Detects query intent categories.
     * Matches on accented Vietnamese text first; only falls back to unambiguous multi-word ASCII
     * phrases when the user typed the entire query without diacritics.
     */
    static EnumSet<IntentCategory> detectQueryIntents(String query) {
        String accPadded = " " + normalizeAccented(query) + " ";
        boolean hasDiacritics = hasVietnameseDiacritics(query);
        EnumSet<IntentCategory> out = EnumSet.noneOf(IntentCategory.class);

        if (containsAnyWordBounded(accPadded,
                "nhà hàng", "quán ăn", "ăn uống", "ẩm thực", "đặc sản", "hải sản",
                "bún", "phở", "lẩu", "nướng", "món ăn", "quán nhậu", "cơm")) {
            out.add(IntentCategory.FOOD);
        }
        if (containsAnyWordBounded(accPadded,
                "cà phê", "cafe", "coffee", "tiệm trà", "trà sữa", "quán nước")) {
            out.add(IntentCategory.CAFE);
        }
        if (containsAnyWordBounded(accPadded,
                "khách sạn", "homestay", "resort", "nhà nghỉ", "villa", "lưu trú", "chỗ ở", "nghỉ dưỡng")) {
            out.add(IntentCategory.LODGING);
        }
        if (containsAnyWordBounded(accPadded,
                "chợ đêm", "chợ", "mua sắm", "siêu thị", "trung tâm thương mại")) {
            out.add(IntentCategory.MARKET);
        }

        // Fallback for completely unaccented queries: ONLY unambiguous multi-word phrases (never "pho", "cho", "den", "dao")
        String ascPadded = " " + normalizeAscii(query) + " ";
        if (!hasDiacritics && out.isEmpty()) {
            if (containsAnyWordBounded(ascPadded, "nha hang", "quan an", "an uong", "am thuc", "dac san", "hai san", "mon an", "quan nhau")) {
                out.add(IntentCategory.FOOD);
            }
            if (containsAnyWordBounded(ascPadded, "ca phe", "quan cafe", "tiem tra", "tra sua")) {
                out.add(IntentCategory.CAFE);
            }
            if (containsAnyWordBounded(ascPadded, "khach san", "nha nghi", "luu tru", "nghi duong")) {
                out.add(IntentCategory.LODGING);
            }
            if (containsAnyWordBounded(ascPadded, "cho dem", "mua sam", "sieu thi", "trung tam thuong mai")) {
                out.add(IntentCategory.MARKET);
            }
        }

        // Only infer sightseeing categories when no service category overrides them (e.g. "nhà hàng bãi biển" = FOOD)
        if (out.isEmpty()) {
            if (containsAnyWordBounded(accPadded,
                    "bãi biển", "bãi tắm", "tắm biển", "biển", "đảo", "hòn đảo", "bán đảo", "vịnh", "san hô", "lặn biển")) {
                out.add(IntentCategory.BEACH);
            }
            if (containsAnyWordBounded(accPadded, "bảo tàng", "nhà trưng bày")) {
                out.add(IntentCategory.MUSEUM);
            }
            if (containsAnyWordBounded(accPadded,
                    "chùa", "đền", "miếu", "nhà thờ", "thiền viện", "thánh thất", "tâm linh", "giáo xứ", "tịnh xá")) {
                out.add(IntentCategory.SPIRITUAL);
            }
            if (containsAnyWordBounded(accPadded,
                    "núi", "đỉnh", "đèo", "thác", "hồ", "rừng", "vườn quốc gia", "hang động", "hang", "động",
                    "suối", "đồi", "thung lũng", "săn mây", "ngắm mây", "cổng trời", "cao nguyên", "sinh thái")) {
                out.add(IntentCategory.NATURE);
            }
            if (containsAnyWordBounded(accPadded,
                    "di tích", "lịch sử", "dinh thự", "cố đô", "hoàng thành", "kinh thành", "thành cổ", "phố cổ", "làng cổ", "địa đạo", "lăng")) {
                out.add(IntentCategory.HISTORICAL);
            }

            if (!hasDiacritics && out.isEmpty()) {
                if (containsAnyWordBounded(ascPadded, "bai bien", "bai tam", "tam bien", "hon dao", "ban dao", "san ho", "lan bien")) {
                    out.add(IntentCategory.BEACH);
                }
                if (containsAnyWordBounded(ascPadded, "bao tang", "nha trung bay")) {
                    out.add(IntentCategory.MUSEUM);
                }
                if (containsAnyWordBounded(ascPadded, "nha tho", "thien vien", "thanh that", "tam linh", "giao xu", "chua")) {
                    out.add(IntentCategory.SPIRITUAL);
                }
                if (containsAnyWordBounded(ascPadded, "vuon quoc gia", "hang dong", "thung lung", "san may", "ngam may", "cong troi", "cao nguyen", "sinh thai", "thac nuoc", "doi che")) {
                    out.add(IntentCategory.NATURE);
                }
                if (containsAnyWordBounded(ascPadded, "di tich", "lich su", "dinh thu", "co do", "hoang thanh", "thanh co", "pho co", "lang co", "dia dao")) {
                    out.add(IntentCategory.HISTORICAL);
                }
            }
        }
        return out;
    }

    /** Generates bigrams from the raw token sequence BEFORE stop-word removal, then drops pure stop-word pairs. */
    static List<String> extractBigramsFromRawAccented(String text) {
        String norm = normalizeAccented(text);
        if (norm.isEmpty()) {
            return List.of();
        }
        String[] tokens = WHITESPACE.split(norm);
        if (tokens.length < 2) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < tokens.length - 1; i++) {
            String t1 = tokens[i];
            String t2 = tokens[i + 1];
            if (t1.length() >= 2 && t2.length() >= 2
                    && !(STOP_WORDS_ACCENTED.contains(t1) && STOP_WORDS_ACCENTED.contains(t2))
                    && !STOP_WORDS_ACCENTED.contains(t1) && !STOP_WORDS_ACCENTED.contains(t2)) {
                out.add(t1 + " " + t2);
            }
        }
        return out;
    }

    static List<String> extractBigramsFromRawAscii(String text) {
        String norm = normalizeAscii(text);
        if (norm.isEmpty()) {
            return List.of();
        }
        String[] tokens = WHITESPACE.split(norm);
        if (tokens.length < 2) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < tokens.length - 1; i++) {
            String t1 = tokens[i];
            String t2 = tokens[i + 1];
            if (t1.length() >= 2 && t2.length() >= 2
                    && !STOP_WORDS_ASCII.contains(t1) && !STOP_WORDS_ASCII.contains(t2)) {
                out.add(t1 + " " + t2);
            }
        }
        return out;
    }

    private static List<String> expandBigramsAccented(List<String> bigrams) {
        Set<String> expanded = new LinkedHashSet<>(bigrams);
        for (String bg : bigrams) {
            List<String> syns = PHRASE_SYNONYMS_ACCENTED.get(bg);
            if (syns != null) {
                expanded.addAll(syns);
            }
        }
        return List.copyOf(expanded);
    }

    private static boolean isProvinceInSet(String province, Set<String> allowedAscii) {
        String pNorm = normalizeAscii(province);
        if (allowedAscii.contains(pNorm)) {
            return true;
        }
        for (String a : allowedAscii) {
            if (pNorm.endsWith(" " + a) || a.endsWith(" " + pNorm)) {
                return true;
            }
        }
        return false;
    }

    static List<String> extractKeywordsAccented(String text) {
        String norm = normalizeAccented(text);
        if (norm.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String token : WHITESPACE.split(norm)) {
            if (token.length() >= 2 && !STOP_WORDS_ACCENTED.contains(token)) {
                out.add(token);
            }
        }
        return out;
    }

    static List<String> extractKeywordsAscii(String text) {
        String norm = normalizeAscii(text);
        if (norm.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String token : WHITESPACE.split(norm)) {
            if (token.length() >= 2 && !STOP_WORDS_ASCII.contains(token)) {
                out.add(token);
            }
        }
        return out;
    }

    /** Checks if {@code paddedText} (which starts and ends with a single space) contains any phrase on word boundaries. */
    private static boolean containsAnyWordBounded(String paddedText, String... phrases) {
        for (String p : phrases) {
            if (paddedText.contains(" " + p + " ")) {
                return true;
            }
        }
        return false;
    }

    /** Lowercase + NFC normalization, keeping all Vietnamese tones and diacritics intact. */
    public static String normalizeAccented(String s) {
        if (s == null || s.isBlank()) {
            return "";
        }
        String nfc = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
        return NON_ALNUM_UNICODE.matcher(nfc).replaceAll(" ").trim();
    }

    /** Lowercase + strip Vietnamese diacritics (including đ -> d), leaving only ASCII [a-z0-9 ]. */
    public static String normalizeAscii(String s) {
        if (s == null || s.isBlank()) {
            return "";
        }
        String nfd = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        String noMarks = DIACRITICS_PATTERN.matcher(nfd).replaceAll("").replace('đ', 'd');
        return NON_ALNUM_ASCII.matcher(noMarks).replaceAll(" ").trim();
    }

    static boolean hasVietnameseDiacritics(String s) {
        return !normalizeAccented(s).equals(normalizeAscii(s));
    }

    private static double clamp(double val, double min, double max) {
        return Math.max(min, Math.min(max, val));
    }

    /** Maps sub-destinations (including unaccented concatenated forms) to both pre-merger and 2025 province names. */
    private static Map<String, List<String>> createDestinationAliases() {
        Map<String, List<String>> m = new LinkedHashMap<>();
        m.put("đà lạt", List.of("Lâm Đồng"));
        m.put("dalat", List.of("Lâm Đồng"));
        m.put("bảo lộc", List.of("Lâm Đồng"));
        m.put("baoloc", List.of("Lâm Đồng"));
        m.put("hội an", List.of("Quảng Nam", "Đà Nẵng"));
        m.put("hoian", List.of("Quảng Nam", "Đà Nẵng"));
        m.put("cù lao chàm", List.of("Quảng Nam", "Đà Nẵng"));
        m.put("mỹ sơn", List.of("Quảng Nam", "Đà Nẵng"));
        m.put("sa pa", List.of("Lào Cai"));
        m.put("sapa", List.of("Lào Cai"));
        m.put("fansipan", List.of("Lào Cai"));
        m.put("bắc hà", List.of("Lào Cai"));
        m.put("mù cang chải", List.of("Yên Bái", "Lào Cai"));
        m.put("mucangchai", List.of("Yên Bái", "Lào Cai"));
        m.put("hạ long", List.of("Quảng Ninh"));
        m.put("halong", List.of("Quảng Ninh"));
        m.put("cô tô", List.of("Quảng Ninh"));
        m.put("yên tử", List.of("Quảng Ninh"));
        m.put("vân đồn", List.of("Quảng Ninh"));
        m.put("phú quốc", List.of("Kiên Giang", "An Giang"));
        m.put("phuquoc", List.of("Kiên Giang", "An Giang"));
        m.put("hà tiên", List.of("Kiên Giang", "An Giang"));
        m.put("nam du", List.of("Kiên Giang", "An Giang"));
        m.put("nha trang", List.of("Khánh Hòa"));
        m.put("nhatrang", List.of("Khánh Hòa"));
        m.put("cam ranh", List.of("Khánh Hòa"));
        m.put("vũng tàu", List.of("Bà Rịa - Vũng Tàu", "Hồ Chí Minh"));
        m.put("vungtau", List.of("Bà Rịa - Vũng Tàu", "Hồ Chí Minh"));
        m.put("côn đảo", List.of("Bà Rịa - Vũng Tàu", "Hồ Chí Minh"));
        m.put("condao", List.of("Bà Rịa - Vũng Tàu", "Hồ Chí Minh"));
        m.put("hồ tràm", List.of("Bà Rịa - Vũng Tàu", "Hồ Chí Minh"));
        m.put("hotram", List.of("Bà Rịa - Vũng Tàu", "Hồ Chí Minh"));
        m.put("hồ cốc", List.of("Bà Rịa - Vũng Tàu", "Hồ Chí Minh"));
        m.put("hococ", List.of("Bà Rịa - Vũng Tàu", "Hồ Chí Minh"));
        m.put("long hải", List.of("Bà Rịa - Vũng Tàu", "Hồ Chí Minh"));
        m.put("longhai", List.of("Bà Rịa - Vũng Tàu", "Hồ Chí Minh"));
        m.put("mũi né", List.of("Bình Thuận", "Lâm Đồng"));
        m.put("muine", List.of("Bình Thuận", "Lâm Đồng"));
        m.put("phan thiết", List.of("Bình Thuận", "Lâm Đồng"));
        m.put("phanthiet", List.of("Bình Thuận", "Lâm Đồng"));
        m.put("phú quý", List.of("Bình Thuận", "Lâm Đồng"));
        m.put("quy nhơn", List.of("Bình Định", "Gia Lai"));
        m.put("quynhon", List.of("Bình Định", "Gia Lai"));
        m.put("kỳ co", List.of("Bình Định", "Gia Lai"));
        m.put("eo gió", List.of("Bình Định", "Gia Lai"));
        m.put("mộc châu", List.of("Sơn La"));
        m.put("mocchau", List.of("Sơn La"));
        m.put("tà xùa", List.of("Sơn La"));
        m.put("taxua", List.of("Sơn La"));
        m.put("mai châu", List.of("Hòa Bình", "Phú Thọ"));
        m.put("maichau", List.of("Hòa Bình", "Phú Thọ"));
        m.put("cát bà", List.of("Hải Phòng"));
        m.put("catba", List.of("Hải Phòng"));
        m.put("đồ sơn", List.of("Hải Phòng"));
        m.put("tràng an", List.of("Ninh Bình"));
        m.put("trangan", List.of("Ninh Bình"));
        m.put("tam cốc", List.of("Ninh Bình"));
        m.put("tamcoc", List.of("Ninh Bình"));
        m.put("bái đính", List.of("Ninh Bình"));
        m.put("hoa lư", List.of("Ninh Bình"));
        m.put("phong nha", List.of("Quảng Bình", "Quảng Trị"));
        m.put("phongnha", List.of("Quảng Bình", "Quảng Trị"));
        m.put("kẻ bàng", List.of("Quảng Bình", "Quảng Trị"));
        m.put("đồng hới", List.of("Quảng Bình", "Quảng Trị"));
        m.put("đồng văn", List.of("Hà Giang", "Tuyên Quang"));
        m.put("dongvan", List.of("Hà Giang", "Tuyên Quang"));
        m.put("mèo vạc", List.of("Hà Giang", "Tuyên Quang"));
        m.put("meovac", List.of("Hà Giang", "Tuyên Quang"));
        m.put("quản bạ", List.of("Hà Giang", "Tuyên Quang"));
        m.put("hoàng su phì", List.of("Hà Giang", "Tuyên Quang"));
        m.put("bản giốc", List.of("Cao Bằng"));
        m.put("pác bó", List.of("Cao Bằng"));
        m.put("ba bể", List.of("Bắc Kạn", "Thái Nguyên"));
        m.put("tam đảo", List.of("Vĩnh Phúc", "Phú Thọ"));
        m.put("tamdao", List.of("Vĩnh Phúc", "Phú Thọ"));
        m.put("pù luông", List.of("Thanh Hóa"));
        m.put("puluong", List.of("Thanh Hóa"));
        m.put("sầm sơn", List.of("Thanh Hóa"));
        m.put("cửa lò", List.of("Nghệ An"));
        m.put("lý sơn", List.of("Quảng Ngãi"));
        m.put("tuy hòa", List.of("Phú Yên", "Đắk Lắk"));
        m.put("gành đá đĩa", List.of("Phú Yên", "Đắk Lắk"));
        m.put("măng đen", List.of("Kon Tum", "Quảng Ngãi"));
        m.put("mangden", List.of("Kon Tum", "Quảng Ngãi"));
        m.put("buôn ma thuột", List.of("Đắk Lắk"));
        m.put("châu đốc", List.of("An Giang"));
        m.put("sài gòn", List.of("Hồ Chí Minh"));
        m.put("saigon", List.of("Hồ Chí Minh"));
        m.put("tphcm", List.of("Hồ Chí Minh"));
        m.put("hanoi", List.of("Hà Nội"));
        m.put("danang", List.of("Đà Nẵng"));
        return m;
    }

    private static Map<String, List<String>> createRegionMap() {
        List<String> tayBac = List.of(
                "Lào Cai", "Yên Bái", "Điện Biên", "Hòa Bình", "Lai Châu", "Sơn La");
        List<String> dongBac = List.of(
                "Hà Giang", "Cao Bằng", "Bắc Kạn", "Lạng Sơn", "Tuyên Quang",
                "Thái Nguyên", "Phú Thọ", "Bắc Giang", "Quảng Ninh");
        List<String> dongBangSongHong = List.of(
                "Hà Nội", "Hải Phòng", "Quảng Ninh", "Bắc Ninh", "Hà Nam",
                "Hải Dương", "Hưng Yên", "Nam Định", "Ninh Bình", "Thái Bình", "Vĩnh Phúc");
        Set<String> mienBacSet = new LinkedHashSet<>();
        mienBacSet.addAll(dongBangSongHong);
        mienBacSet.addAll(tayBac);
        mienBacSet.addAll(dongBac);
        List<String> mienBac = List.copyOf(mienBacSet);

        List<String> bacTrungBo = List.of(
                "Thanh Hóa", "Nghệ An", "Hà Tĩnh", "Quảng Bình", "Quảng Trị", "Thừa Thiên Huế", "Huế");
        List<String> namTrungBo = List.of(
                "Đà Nẵng", "Quảng Nam", "Quảng Ngãi", "Bình Định", "Phú Yên",
                "Khánh Hòa", "Ninh Thuận", "Bình Thuận");
        List<String> tayNguyen = List.of(
                "Kon Tum", "Gia Lai", "Đắk Lắk", "Đắk Nông", "Lâm Đồng");
        Set<String> mienTrungSet = new LinkedHashSet<>();
        mienTrungSet.addAll(bacTrungBo);
        mienTrungSet.addAll(namTrungBo);
        mienTrungSet.addAll(tayNguyen);
        List<String> mienTrung = List.copyOf(mienTrungSet);

        List<String> dongNamBo = List.of(
                "Hồ Chí Minh", "Thành phố Hồ Chí Minh", "TP. Hồ Chí Minh",
                "Bà Rịa - Vũng Tàu", "Bình Dương", "Bình Phước", "Đồng Nai", "Tây Ninh");
        List<String> mienTay = List.of(
                "Cần Thơ", "Long An", "Tiền Giang", "Bến Tre", "Trà Vinh", "Vĩnh Long",
                "Đồng Tháp", "An Giang", "Kiên Giang", "Hậu Giang", "Sóc Trăng", "Bạc Liêu", "Cà Mau");
        Set<String> mienNamSet = new LinkedHashSet<>();
        mienNamSet.addAll(dongNamBo);
        mienNamSet.addAll(mienTay);
        List<String> mienNam = List.copyOf(mienNamSet);

        Map<String, List<String>> m = new LinkedHashMap<>();
        m.put("đồng bằng sông cửu long", mienTay);
        m.put("đồng bằng sông hồng", dongBangSongHong);
        m.put("bắc trung bộ", bacTrungBo);
        m.put("nam trung bộ", namTrungBo);
        m.put("đông nam bộ", dongNamBo);
        m.put("tây nam bộ", mienTay);
        m.put("tây nguyên", tayNguyen);
        m.put("tây bắc", tayBac);
        m.put("đông bắc", dongBac);
        m.put("miền bắc", mienBac);
        m.put("phía bắc", mienBac);
        m.put("bắc bộ", mienBac);
        m.put("miền trung", mienTrung);
        m.put("phía trung", mienTrung);
        m.put("trung bộ", mienTrung);
        m.put("miền nam", mienNam);
        m.put("phía nam", mienNam);
        m.put("nam bộ", mienNam);
        m.put("miền tây", mienTay);
        return m;
    }

    private void ensureCollection(boolean recreate) {
        boolean exists = qdrant.collectionExists(collection);
        if (exists && recreate) {
            qdrant.deleteCollection(collection);
            exists = false;
        }
        if (!exists) {
            qdrant.createCollection(collection, embeddings.dimensions());
            qdrant.createKeywordIndex(collection, "province");
            qdrant.createKeywordIndex(collection, "city_district");
            qdrant.createKeywordIndex(collection, "place_type");
            qdrant.createKeywordIndex(collection, "category");
            qdrant.createKeywordIndex(collection, "price_tier");
            qdrant.createKeywordIndex(collection, "open_hours");
            qdrant.createKeywordIndex(collection, "inferred_attributes");
            qdrant.createFloatIndex(collection, "latitude");
            qdrant.createFloatIndex(collection, "longitude");
            qdrant.createFloatIndex(collection, "ticket_price");
        }
    }

    /** Text sent to Gemini: everything that describes what the place is and where. */
    static String toEmbeddingText(Map<String, Object> row) {
        StringBuilder sb = new StringBuilder();
        sb.append(row.get("name"));
        appendIfPresent(sb, "Loại", row.get("place_type"));
        appendIfPresent(sb, "Tỉnh/thành", row.get("province"));
        appendIfPresent(sb, "Địa chỉ", row.get("address"));
        appendIfPresent(sb, "Mô tả", row.get("description"));
        return sb.toString();
    }

    private static void appendIfPresent(StringBuilder sb, String label, Object value) {
        if (value != null && StringUtils.hasText(value.toString())) {
            sb.append(". ").append(label).append(": ").append(value);
        }
    }

    private static Map<String, Object> toPayload(Map<String, Object> row) {
        Map<String, Object> payload = new HashMap<>();
        for (String key : List.of("name", "address", "province", "place_type", "description", "google_place_id")) {
            if (row.get(key) != null && !row.get(key).toString().isBlank()) {
                payload.put(key, row.get(key).toString());
            }
        }
        for (String key : List.of("ticket_price", "rating", "latitude", "longitude")) {
            if (row.get(key) != null) {
                payload.put(key, ((Number) row.get(key)).doubleValue());
            }
        }
        // Fingerprint of the raw DB columns (including opening_hours, ticket_price, coordinates)
        // so updated hours/prices/coordinates trigger incremental Qdrant sync in indexAllPlaces(false)
        Map<String, Object> hashBasis = new TreeMap<>(payload);
        hashBasis.remove("google_place_id");
        if (row.get("opening_hours") != null && !row.get("opening_hours").toString().isBlank()) {
            hashBasis.put("opening_hours", row.get("opening_hours").toString().trim());
        }
        payload.put("content_hash", sha256(hashBasis.toString()));

        // Requirement 2.1: Structured place metadata (missing fields stay absent, inferred attributes tagged INFERRED)
        PlaceDocument doc = PlaceMetadataExtractor.fromDbRow(row);
        payload.putAll(doc.toStructuredPayload());

        // Precompute normalized names and resolved category at index time
        String rawName = (String) payload.get("name");
        String coreAcc = stripGenericPlacePrefixAccented(normalizeAccented(rawName));
        payload.put("core_name_accented", coreAcc);
        payload.put("core_name_ascii", normalizeAscii(coreAcc));
        IntentCategory cat = classifyPlace((String) payload.get("place_type"), coreAcc);
        if (cat != null) {
            payload.put("category", cat.name());
        }
        return payload;
    }

    private static String sha256(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static BigDecimal toDecimal(Object value) {
        return value == null ? null : new BigDecimal(value.toString());
    }
}
