package com.vietmate.ai.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Turns text into vectors with Gemini {@code gemini-embedding-001}
 * (Generative Language API), truncated to 768 dimensions and L2-normalised.
 */
@Service
public class EmbeddingService {

    /** Gemini task types: documents are indexed, queries are searched. */
    public enum TaskType { RETRIEVAL_DOCUMENT, RETRIEVAL_QUERY }

    /** batchEmbedContents accepts at most 100 requests per call. */
    private static final int MAX_BATCH = 100;

    private static final ParameterizedTypeReference<Map<String, Object>> JSON =
            new ParameterizedTypeReference<>() { };

    private final RestClient rest;
    private final String model;
    private final int dimensions;

    public EmbeddingService(@Value("${vietmate.gemini.api-key}") String apiKey,
                            @Value("${vietmate.gemini.embedding-model}") String model,
                            @Value("${vietmate.gemini.embedding-dimensions}") int dimensions) {
        this.model = model;
        this.dimensions = dimensions;
        this.rest = RestClient.builder()
                .baseUrl("https://generativelanguage.googleapis.com/v1beta")
                .defaultHeader("x-goog-api-key", apiKey.trim())
                .build();
    }

    public int dimensions() {
        return dimensions;
    }

    /** Embed one search query (Vietnamese is fine). */
    public List<Float> embedQuery(String text) {
        return embed(List.of(text), TaskType.RETRIEVAL_QUERY).get(0);
    }

    /** Embed documents in batches of 100; the result keeps the input order. */
    public List<List<Float>> embedDocuments(List<String> texts) {
        List<List<Float>> out = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += MAX_BATCH) {
            out.addAll(embed(texts.subList(i, Math.min(i + MAX_BATCH, texts.size())), TaskType.RETRIEVAL_DOCUMENT));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private List<List<Float>> embed(List<String> texts, TaskType taskType) {
        List<Map<String, Object>> requests = texts.stream()
                .map(t -> Map.<String, Object>of(
                        "model", "models/" + model,
                        "content", Map.of("parts", List.of(Map.of("text", t))),
                        "taskType", taskType.name(),
                        "outputDimensionality", dimensions))
                .toList();

        Map<String, Object> res = rest.post()
                .uri("/models/{model}:batchEmbedContents", model)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("requests", requests))
                .retrieve().body(JSON);

        List<Map<String, Object>> embeddings = (List<Map<String, Object>>) res.get("embeddings");
        return embeddings.stream()
                .map(e -> normalize((List<Number>) e.get("values")))
                .toList();
    }

    /** Google recommends normalising vectors that are truncated below 3072 dimensions. */
    private static List<Float> normalize(List<Number> values) {
        double norm = 0;
        for (Number v : values) {
            norm += v.doubleValue() * v.doubleValue();
        }
        double n = Math.sqrt(norm);
        List<Float> out = new ArrayList<>(values.size());
        for (Number v : values) {
            out.add((float) (n == 0 ? 0 : v.doubleValue() / n));
        }
        return out;
    }
}
