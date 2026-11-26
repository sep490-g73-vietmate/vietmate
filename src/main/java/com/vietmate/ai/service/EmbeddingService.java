package com.vietmate.ai.service;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * Turns text into vectors with Gemini {@code gemini-embedding-001}
 * (Generative Language API), truncated to 768 dimensions and L2-normalised.
 * <p>Free tier quota: every text in a batch counts as one request, max 100 per minute.
 * This class throttles itself below that limit and retries after a 429.</p>
 */
@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);

    /** Gemini task types: documents are indexed, queries are searched. */
    public enum TaskType { RETRIEVAL_DOCUMENT, RETRIEVAL_QUERY }

    /** batchEmbedContents accepts at most 100 requests per call. */
    private static final int MAX_BATCH = 100;

    private static final int MAX_RETRIES = 5;
    /** Use a 65-second window so network latency never causes overlapping 60s windows on Google's side. */
    private static final long WINDOW_MS = 65_000;

    private static final ParameterizedTypeReference<Map<String, Object>> JSON =
            new ParameterizedTypeReference<>() { };

    private final RestClient rest;
    private final String model;
    private final int dimensions;
    private final int textsPerMinute;

    /** Timestamps (ms) of texts sent in the last minute, for throttling. */
    private final Deque<Long> sent = new ArrayDeque<>();

    /** Requirement 2.8: Bounded LRU + TTL cache for repeated query embeddings to eliminate network round-trips. */
    private static final int QUERY_CACHE_MAX_SIZE = 512;
    private static final long QUERY_CACHE_TTL_MS = 30 * 60 * 1000L;
    private record CachedVector(List<Float> vector, long expiresAtMs) { }
    private final Map<String, CachedVector> queryCache = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CachedVector> eldest) {
                    return size() > QUERY_CACHE_MAX_SIZE;
                }
            });
    private final AtomicLong cacheHits = new AtomicLong();
    private final AtomicLong cacheMisses = new AtomicLong();

    public EmbeddingService(@Value("${vietmate.gemini.api-key}") String apiKey,
                            @Value("${vietmate.gemini.embedding-model}") String model,
                            @Value("${vietmate.gemini.embedding-dimensions}") int dimensions,
                            @Value("${vietmate.gemini.embedding-texts-per-minute:80}") int textsPerMinute) {
        this.model = model;
        this.dimensions = dimensions;
        this.textsPerMinute = Math.max(1, textsPerMinute);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.rest = RestClient.builder()
                .requestFactory(factory)
                .baseUrl("https://generativelanguage.googleapis.com/v1beta")
                .defaultHeader("x-goog-api-key", apiKey.trim())
                .build();
    }

    public int dimensions() {
        return dimensions;
    }

    public String modelName() {
        return model;
    }

    public long queryCacheHits() {
        return cacheHits.get();
    }

    public long queryCacheMisses() {
        return cacheMisses.get();
    }

    public void clearQueryCache() {
        queryCache.clear();
    }

    /**
     * Embed one interactive search query (Vietnamese is fine), using an in-memory LRU+TTL cache
     * for repeated queries (Requirement 2.8).
     * Fails fast on 429/timeout instead of sleeping 65s so interactive callers can fall back immediately.
     */
    public List<Float> embedQuery(String text) {
        String key = VietnameseTextNormalizer.normalizeAccented(text);
        long now = System.currentTimeMillis();
        CachedVector cached = queryCache.get(key);
        if (cached != null && cached.expiresAtMs() > now) {
            cacheHits.incrementAndGet();
            return cached.vector();
        }
        cacheMisses.incrementAndGet();
        List<Float> vec = List.copyOf(callGemini(List.of(text), TaskType.RETRIEVAL_QUERY).get(0));
        queryCache.put(key, new CachedVector(vec, now + QUERY_CACHE_TTL_MS));
        return vec;
    }

    /**
     * Embed documents; the result keeps the input order.
     * Large lists are split and paced to stay under the per-minute quota, so this may take minutes.
     */
    public List<List<Float>> embedDocuments(List<String> texts) {
        int batch = Math.min(MAX_BATCH, textsPerMinute);
        List<List<Float>> out = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += batch) {
            List<String> part = texts.subList(i, Math.min(i + batch, texts.size()));
            out.addAll(embed(part, TaskType.RETRIEVAL_DOCUMENT));
            log.info("Embedded {}/{} texts", out.size(), texts.size());
        }
        return out;
    }

    private List<List<Float>> embed(List<String> texts, TaskType taskType) {
        for (int attempt = 1; ; attempt++) {
            waitForQuota(texts.size());
            try {
                return callGemini(texts, taskType);
            } catch (HttpClientErrorException.TooManyRequests e) {
                if (attempt >= MAX_RETRIES) {
                    throw e;
                }
                long waitMs = retryDelayMs(e.getResponseBodyAsString());
                log.warn("Gemini quota hit (429), retry {}/{} in {} s", attempt, MAX_RETRIES - 1, waitMs / 1000);
                sleep(waitMs);
            }
        }
    }

    /** Block until sending {@code count} more texts keeps us under textsPerMinute. */
    private synchronized void waitForQuota(int count) {
        while (true) {
            long now = System.currentTimeMillis();
            while (!sent.isEmpty() && now - sent.peekFirst() >= WINDOW_MS) {
                sent.pollFirst();
            }
            if (sent.size() + count <= textsPerMinute || sent.isEmpty()) {
                for (int i = 0; i < count; i++) {
                    sent.addLast(now);
                }
                return;
            }
            long waitMs = WINDOW_MS - (now - sent.peekFirst()) + 500;
            log.info("Throttling Gemini embeddings for {} s", waitMs / 1000);
            sleep(waitMs);
        }
    }

    @SuppressWarnings("unchecked")
    private List<List<Float>> callGemini(List<String> texts, TaskType taskType) {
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

    /** Reads "retryDelay": "31s" from the 429 body; falls back to a full minute. */
    private static long retryDelayMs(String body) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"retryDelay\"\\s*:\\s*\"(\\d+(?:\\.\\d+)?)s\"").matcher(body == null ? "" : body);
        return m.find() ? (long) (Double.parseDouble(m.group(1)) * 1000) + 1000 : WINDOW_MS;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for Gemini quota", ie);
        }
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
