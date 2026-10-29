package com.vietmate.ai.service;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Minimal client for the Qdrant Cloud REST API (https://api.qdrant.tech).
 * Vectors are passed in directly; embedding generation is not part of this class.
 */
@Service
public class QdrantClient {

    private static final ParameterizedTypeReference<Map<String, Object>> JSON =
            new ParameterizedTypeReference<>() { };

    private final RestClient rest;

    public QdrantClient(@Value("${vietmate.qdrant.url}") String url,
                        @Value("${vietmate.qdrant.api-key}") String apiKey) {
        this.rest = RestClient.builder()
                .baseUrl(url.trim().replaceAll("/+$", ""))
                .defaultHeader("api-key", apiKey.trim())
                .build();
    }

    /** GET /collections – also serves as a connectivity / auth check. */
    public Map<String, Object> listCollections() {
        return rest.get().uri("/collections").retrieve().body(JSON);
    }

    /** Create a collection using cosine distance. */
    public Map<String, Object> createCollection(String name, int vectorSize) {
        return rest.put().uri("/collections/{name}", name)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("vectors", Map.of("size", vectorSize, "distance", "Cosine")))
                .retrieve().body(JSON);
    }

    public Map<String, Object> deleteCollection(String name) {
        return rest.delete().uri("/collections/{name}", name).retrieve().body(JSON);
    }

    /** Points: each map has "id", "vector" and optional "payload". */
    public Map<String, Object> upsert(String collection, List<Map<String, Object>> points) {
        return rest.put().uri("/collections/{name}/points?wait=true", collection)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("points", points))
                .retrieve().body(JSON);
    }

    /** Nearest-neighbour search; returns the "result" list (id, score, payload). */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> search(String collection, List<Float> vector, int limit) {
        Map<String, Object> res = rest.post().uri("/collections/{name}/points/query", collection)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("query", vector, "limit", limit, "with_payload", true))
                .retrieve().body(JSON);
        Map<String, Object> result = (Map<String, Object>) res.get("result");
        return (List<Map<String, Object>>) result.get("points");
    }
}
