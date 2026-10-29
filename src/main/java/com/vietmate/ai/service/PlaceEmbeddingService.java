package com.vietmate.ai.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.vietmate.ai.dto.PlaceSearchResult;

/**
 * Indexes the team place database (places.source = 'PLACE_DB') into Qdrant and
 * runs semantic search over it with Vietnamese queries.
 * <p>Places are read with plain SQL (read-only, plus places.vector_id) so the ai module
 * does not depend on the place module's repositories.</p>
 */
@Service
public class PlaceEmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(PlaceEmbeddingService.class);

    /** Upsert this many points per Qdrant request. */
    private static final int UPSERT_BATCH = 100;

    private static final String SELECT_PLACES = """
            SELECT id, name, address, province, place_type, description, ticket_price, rating,
                   latitude, longitude
            FROM places
            WHERE source = 'PLACE_DB'
            ORDER BY id
            """;

    private final JdbcTemplate jdbc;
    private final EmbeddingService embeddings;
    private final QdrantClient qdrant;
    private final String collection;

    public PlaceEmbeddingService(JdbcTemplate jdbc, EmbeddingService embeddings, QdrantClient qdrant,
                                 @Value("${vietmate.qdrant.places-collection}") String collection) {
        this.jdbc = jdbc;
        this.embeddings = embeddings;
        this.qdrant = qdrant;
        this.collection = collection;
    }

    public String collection() {
        return collection;
    }

    /**
     * Read all PLACE_DB places, embed them and upsert into Qdrant.
     * Point id = places.id, so re-running simply overwrites (idempotent).
     *
     * @param recreate drop and rebuild the collection first
     * @return number of indexed places
     */
    public int indexAllPlaces(boolean recreate) {
        ensureCollection(recreate);

        List<Map<String, Object>> rows = jdbc.queryForList(SELECT_PLACES);
        if (rows.isEmpty()) {
            log.warn("No PLACE_DB rows to index");
            return 0;
        }

        List<String> texts = rows.stream().map(PlaceEmbeddingService::toEmbeddingText).toList();
        List<List<Float>> vectors = embeddings.embedDocuments(texts);

        List<Map<String, Object>> points = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = rows.get(i);
            points.add(Map.of(
                    "id", ((Number) row.get("id")).longValue(),
                    "vector", vectors.get(i),
                    "payload", toPayload(row)));
        }
        for (int i = 0; i < points.size(); i += UPSERT_BATCH) {
            qdrant.upsert(collection, points.subList(i, Math.min(i + UPSERT_BATCH, points.size())));
        }

        // Remember the Qdrant point id on the place row (places.vector_id)
        jdbc.batchUpdate("UPDATE places SET vector_id = ? WHERE id = ?",
                rows.stream().map(r -> new Object[] { String.valueOf(r.get("id")), r.get("id") }).toList());

        log.info("Indexed {} places into Qdrant collection {}", rows.size(), collection);
        return rows.size();
    }

    /** Semantic search across all provinces. */
    public List<PlaceSearchResult> search(String query, int limit) {
        return search(query, null, limit);
    }

    /**
     * Semantic search with a Vietnamese query, optionally restricted to one province
     * (exact value as stored in places.province, e.g. "Đà Nẵng").
     */
    @SuppressWarnings("unchecked")
    public List<PlaceSearchResult> search(String query, String province, int limit) {
        List<Float> vector = embeddings.embedQuery(query);
        Map<String, String> filter = StringUtils.hasText(province) ? Map.of("province", province) : null;

        return qdrant.search(collection, vector, limit, filter).stream()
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
            qdrant.createKeywordIndex(collection, "place_type");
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
        for (String key : List.of("name", "address", "province", "place_type", "description")) {
            if (row.get(key) != null) {
                payload.put(key, row.get(key).toString());
            }
        }
        for (String key : List.of("ticket_price", "rating", "latitude", "longitude")) {
            if (row.get(key) != null) {
                payload.put(key, ((Number) row.get(key)).doubleValue());
            }
        }
        return payload;
    }

    private static BigDecimal toDecimal(Object value) {
        return value == null ? null : new BigDecimal(value.toString());
    }
}
