package com.vietmate.ai.service;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Minimal client for the Qdrant Cloud REST API (https://api.qdrant.tech).
 * Vectors are passed in directly; embedding generation is not part of this class.
 */
@Service
public class QdrantClient {

    public static final String WRITE_DISABLED_MESSAGE = "Chỉ đồng bộ được trên máy chủ";

    private static final ParameterizedTypeReference<Map<String, Object>> JSON =
            new ParameterizedTypeReference<>() { };

    private final RestClient rest;
    private final boolean writeEnabled;

    public QdrantClient(String url, String apiKey) {
        this(url, apiKey, false);
    }

    @Autowired
    public QdrantClient(@Value("${vietmate.qdrant.url:}") String url,
                        @Value("${vietmate.qdrant.api-key:}") String apiKey,
                        @Value("${vietmate.qdrant.write-enabled:false}") boolean writeEnabled) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(45));
        this.rest = RestClient.builder()
                .requestFactory(factory)
                .baseUrl((url == null ? "" : url).trim().replaceAll("/+$", ""))
                .defaultHeader("api-key", (apiKey == null ? "" : apiKey).trim())
                .build();
        this.writeEnabled = writeEnabled;
    }

    public boolean isWriteEnabled() {
        return writeEnabled;
    }

    private void requireWriteEnabled(String operation) {
        if (!writeEnabled) {
            throw new IllegalStateException(WRITE_DISABLED_MESSAGE + " (đã chặn thao tác ghi Qdrant: " + operation + ").");
        }
    }

    /** GET /collections – also serves as a connectivity / auth check. */
    public Map<String, Object> listCollections() {
        return rest.get().uri("/collections").retrieve().body(JSON);
    }

    /** Create a collection using cosine distance. */
    public Map<String, Object> createCollection(String name, int vectorSize) {
        requireWriteEnabled("createCollection");
        return rest.put().uri("/collections/{name}", name)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("vectors", Map.of("size", vectorSize, "distance", "Cosine")))
                .retrieve().body(JSON);
    }

    public Map<String, Object> deleteCollection(String name) {
        requireWriteEnabled("deleteCollection");
        return rest.delete().uri("/collections/{name}", name).retrieve().body(JSON);
    }

    /** GET /collections/{name}/exists */
    @SuppressWarnings("unchecked")
    public boolean collectionExists(String name) {
        Map<String, Object> res = rest.get().uri("/collections/{name}/exists", name).retrieve().body(JSON);
        return Boolean.TRUE.equals(((Map<String, Object>) res.get("result")).get("exists"));
    }

    /** POST /collections/{name}/points/count – fast exact vector count on Qdrant Cloud. */
    @SuppressWarnings("unchecked")
    public int countPoints(String name) {
        Map<String, Object> res = rest.post().uri("/collections/{name}/points/count", name)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("exact", true))
                .retrieve().body(JSON);
        if (res == null || !(res.get("result") instanceof Map<?, ?> result)) {
            return 0;
        }
        Object count = result.get("count");
        return count instanceof Number n ? n.intValue() : 0;
    }

    /** Keyword index on a payload field, so filters on it stay fast. */
    public Map<String, Object> createKeywordIndex(String collection, String field) {
        requireWriteEnabled("createKeywordIndex");
        return rest.put().uri("/collections/{name}/index?wait=true", collection)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("field_name", field, "field_schema", "keyword"))
                .retrieve().body(JSON);
    }

    /** Numeric/float index on a payload field so range & bounding-box pre-filters stay fast (Requirement 2.2). */
    public Map<String, Object> createFloatIndex(String collection, String field) {
        requireWriteEnabled("createFloatIndex");
        return rest.put().uri("/collections/{name}/index?wait=true", collection)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("field_name", field, "field_schema", "float"))
                .retrieve().body(JSON);
    }

    /** Numeric range filter bound [gte, lte] on a Qdrant payload field. */
    public record RangeBound(Double gte, Double lte) { }

    /** Points: each map has "id", "vector" and optional "payload". */
    public Map<String, Object> upsert(String collection, List<Map<String, Object>> points) {
        requireWriteEnabled("upsert");
        return rest.put().uri("/collections/{name}/points?wait=true", collection)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("points", points))
                .retrieve().body(JSON);
    }

    /** Delete points by id. */
    public Map<String, Object> deletePoints(String collection, List<Long> ids) {
        requireWriteEnabled("deletePoints");
        return rest.post().uri("/collections/{name}/points/delete?wait=true", collection)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("points", ids))
                .retrieve().body(JSON);
    }

    /**
     * Read one payload field of every point (no vectors), paging with scroll.
     * @return point id -> field value (null when the point has no such field)
     */
    @SuppressWarnings("unchecked")
    public Map<Long, String> scrollPayloadField(String collection, String field) {
        Map<Long, String> out = new java.util.HashMap<>();
        Object offset = null;
        do {
            Map<String, Object> body = new java.util.HashMap<>();
            body.put("limit", 1000);
            body.put("with_payload", List.of(field));
            body.put("with_vector", false);
            if (offset != null) {
                body.put("offset", offset);
            }
            Map<String, Object> res = rest.post().uri("/collections/{name}/points/scroll", collection)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve().body(JSON);
            Map<String, Object> result = (Map<String, Object>) res.get("result");
            for (Map<String, Object> p : (List<Map<String, Object>>) result.get("points")) {
                Map<String, Object> payload = (Map<String, Object>) p.get("payload");
                Object value = payload == null ? null : payload.get(field);
                out.put(((Number) p.get("id")).longValue(), value == null ? null : value.toString());
            }
            offset = result.get("next_page_offset");
        } while (offset != null);
        return out;
    }

    /** Nearest-neighbour search; returns the "result" list (id, score, payload). */
    public List<Map<String, Object>> search(String collection, List<Float> vector, int limit) {
        return search(collection, vector, limit, null);
    }

    /**
     * Search with an optional exact-match filter, e.g. {@code Map.of("province", "Đà Nẵng")}.
     */
    public List<Map<String, Object>> search(String collection, List<Float> vector, int limit,
                                            Map<String, String> mustMatch) {
        if (mustMatch == null || mustMatch.isEmpty()) {
            return searchAny(collection, vector, limit, null);
        }
        Map<String, List<String>> anyFilter = new java.util.HashMap<>();
        for (Map.Entry<String, String> e : mustMatch.entrySet()) {
            anyFilter.put(e.getKey(), List.of(e.getValue()));
        }
        return searchAny(collection, vector, limit, anyFilter);
    }

    /**
     * Search where each field in {@code mustMatchAny} must match one of its allowed values
     * (uses Qdrant {@code match.value} for 1 value, {@code match.any} for multiple values).
     */
    public List<Map<String, Object>> searchAny(String collection, List<Float> vector, int limit,
                                               Map<String, List<String>> mustMatchAny) {
        return searchAny(collection, vector, limit, mustMatchAny, null);
    }

    /**
     * Search with both positive ({@code must}) and negative ({@code must_not}) field filters.
     */
    public List<Map<String, Object>> searchAny(String collection, List<Float> vector, int limit,
                                               Map<String, List<String>> mustMatchAny,
                                               Map<String, List<String>> mustNotMatchAny) {
        return searchWithRanges(collection, vector, limit, mustMatchAny, mustNotMatchAny, null);
    }

    /**
     * Search with positive/negative keyword filters AND numeric range filters (e.g. geo bounding box
     * around hotel/departure anchor and ticket_price ceiling) BEFORE vector ANN traversal (Requirement 2.2).
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> searchWithRanges(String collection, List<Float> vector, int limit,
                                                      Map<String, List<String>> mustMatchAny,
                                                      Map<String, List<String>> mustNotMatchAny,
                                                      Map<String, RangeBound> mustRanges) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("query", vector);
        body.put("limit", limit);
        body.put("with_payload", true);

        Map<String, Object> filter = new java.util.HashMap<>();
        List<Map<String, Object>> must = new java.util.ArrayList<>(buildFieldClauses(mustMatchAny));
        if (mustRanges != null && !mustRanges.isEmpty()) {
            for (Map.Entry<String, RangeBound> re : mustRanges.entrySet()) {
                RangeBound b = re.getValue();
                if (b == null || (b.gte() == null && b.lte() == null)) {
                    continue;
                }
                Map<String, Object> rangeMap = new java.util.HashMap<>();
                if (b.gte() != null) {
                    rangeMap.put("gte", b.gte());
                }
                if (b.lte() != null) {
                    rangeMap.put("lte", b.lte());
                }
                must.add(Map.of("key", re.getKey(), "range", rangeMap));
            }
        }
        if (!must.isEmpty()) {
            filter.put("must", must);
        }
        List<Map<String, Object>> mustNot = buildFieldClauses(mustNotMatchAny);
        if (!mustNot.isEmpty()) {
            filter.put("must_not", mustNot);
        }
        if (!filter.isEmpty()) {
            body.put("filter", filter);
        }

        Map<String, Object> res = rest.post().uri("/collections/{name}/points/query", collection)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve().body(JSON);
        Map<String, Object> result = (Map<String, Object>) res.get("result");
        return (List<Map<String, Object>>) result.get("points");
    }

    private static List<Map<String, Object>> buildFieldClauses(Map<String, List<String>> conditions) {
        if (conditions == null || conditions.isEmpty()) {
            return List.of();
        }
        return conditions.entrySet().stream()
                .filter(e -> e.getValue() != null && !e.getValue().isEmpty())
                .map(e -> {
                    List<String> vals = e.getValue();
                    Map<String, Object> match = vals.size() == 1
                            ? Map.of("value", vals.get(0))
                            : Map.of("any", vals);
                    return Map.<String, Object>of("key", e.getKey(), "match", match);
                })
                .toList();
    }
}
