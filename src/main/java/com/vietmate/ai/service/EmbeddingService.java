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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Comparator;

/**
 * Turns text into 768-dimensional L2-normalised {@code gemini-embedding-001} vectors.
 * <p>Prefers paid OpenRouter ({@code https://openrouter.ai/api/v1/embeddings} with
 * {@code google/gemini-embedding-001}, unthrottled) when {@code OPEN_ROUTER_KEY} /
 * {@code OPENROUTER_API_KEY} is configured, and falls back to Gemini Direct API
 * (throttled for free-tier quota) otherwise.</p>
 */
@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);

    public static final String OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1";

    /** Gemini task types: documents are indexed, queries are searched. */
    public enum TaskType { RETRIEVAL_DOCUMENT, RETRIEVAL_QUERY }

    /** Max texts per embedding HTTP batch. */
    private static final int MAX_BATCH = 100;

    private static final int MAX_RETRIES = 5;
    /** Use a 65-second window so network latency never causes overlapping 60s windows on Google's side. */
    private static final long WINDOW_MS = 65_000;

    private static final ParameterizedTypeReference<Map<String, Object>> JSON =
            new ParameterizedTypeReference<>() { };

    private final RestClient geminiRest;
    private final RestClient openRouterRest;
    private final boolean hasGeminiKey;
    private final boolean useOpenRouter;
    private final String model;
    private final String openRouterModel;
    private final int dimensions;
    private final int textsPerMinute;
    private volatile boolean sendDimensionsToOpenRouter = true;

    /** Timestamps (ms) of texts sent in the last minute, for Gemini free-tier throttling. */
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

    public EmbeddingService(String apiKey, String model, int dimensions, int textsPerMinute) {
        this("", apiKey, model, dimensions, textsPerMinute);
    }

    @Autowired
    public EmbeddingService(@Value("${vietmate.openrouter.api-key:}") String openRouterApiKey,
                            @Value("${vietmate.gemini.api-key:}") String apiKey,
                            @Value("${vietmate.gemini.embedding-model:gemini-embedding-001}") String model,
                            @Value("${vietmate.gemini.embedding-dimensions:768}") int dimensions,
                            @Value("${vietmate.gemini.embedding-texts-per-minute:80}") int textsPerMinute) {
        String cleanOrKey = openRouterApiKey == null ? "" : openRouterApiKey.trim();
        String cleanGemKey = apiKey == null ? "" : apiKey.trim();
        this.useOpenRouter = !cleanOrKey.isEmpty();
        this.hasGeminiKey = !cleanGemKey.isEmpty();
        this.model = (model == null || model.isBlank()) ? "gemini-embedding-001" : model.trim();
        this.openRouterModel = this.model.contains("/") ? this.model : "google/" + this.model;
        this.dimensions = dimensions > 0 ? dimensions : 768;
        this.textsPerMinute = Math.max(1, textsPerMinute);

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(60));

        this.openRouterRest = this.useOpenRouter
                ? RestClient.builder()
                        .requestFactory(factory)
                        .baseUrl(OPENROUTER_BASE_URL)
                        .defaultHeader("Authorization", "Bearer " + cleanOrKey)
                        .defaultHeader("User-Agent", "VietMate-AI/1.0")
                        .build()
                : null;
        this.geminiRest = RestClient.builder()
                .requestFactory(factory)
                .baseUrl("https://generativelanguage.googleapis.com/v1beta")
                .defaultHeader("x-goog-api-key", cleanGemKey)
                .build();

        if (this.useOpenRouter) {
            log.info("EmbeddingService configured with paid OPEN_ROUTER_KEY (model={}, dims={}, unthrottled)",
                    this.openRouterModel, this.dimensions);
        } else {
            log.info("EmbeddingService configured with Gemini Direct API (model={}, dims={}, rpm={})",
                    this.model, this.dimensions, this.textsPerMinute);
        }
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
        List<Float> vec = List.copyOf(embedSingleOrBatch(List.of(text), TaskType.RETRIEVAL_QUERY, false).get(0));
        queryCache.put(key, new CachedVector(vec, now + QUERY_CACHE_TTL_MS));
        return vec;
    }

    /**
     * Embed documents; the result keeps the input order.
     * Uses full 100-item unthrottled batches when paid OPEN_ROUTER_KEY is active.
     */
    public List<List<Float>> embedDocuments(List<String> texts) {
        int batch = useOpenRouter ? MAX_BATCH : Math.min(MAX_BATCH, textsPerMinute);
        List<List<Float>> out = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += batch) {
            List<String> part = texts.subList(i, Math.min(i + batch, texts.size()));
            out.addAll(embedSingleOrBatch(part, TaskType.RETRIEVAL_DOCUMENT, true));
            log.info("Embedded {}/{} texts via {}", out.size(), texts.size(),
                    useOpenRouter ? "OpenRouter" : "Gemini");
        }
        return out;
    }

    private List<List<Float>> embedSingleOrBatch(List<String> texts, TaskType taskType, boolean allowRetry) {
        if (useOpenRouter) {
            int maxTries = allowRetry ? MAX_RETRIES : 2;
            RestClientException lastErr = null;
            for (int attempt = 1; attempt <= maxTries; attempt++) {
                try {
                    return callOpenRouter(texts);
                } catch (HttpClientErrorException.BadRequest badReq) {
                    if (sendDimensionsToOpenRouter) {
                        sendDimensionsToOpenRouter = false;
                        log.info("OpenRouter embedding route ignored/rejected dimensions param, truncating 3072->{} locally", dimensions);
                        return callOpenRouter(texts);
                    }
                    lastErr = badReq;
                    break;
                } catch (RestClientException e) {
                    lastErr = e;
                    if (attempt < maxTries) {
                        long backoffMs = Math.min(15_000L, 1_500L * (1L << (attempt - 1)));
                        log.warn("OpenRouter embeddings transient error (attempt {}/{}): {}; retrying in {} ms",
                                attempt, maxTries, e.getMessage(), backoffMs);
                        sleep(backoffMs);
                    }
                }
            }
            if (hasGeminiKey) {
                log.warn("OpenRouter embeddings failed ({}), falling back to Gemini Direct API",
                        lastErr != null ? lastErr.getMessage() : "unknown");
            } else if (lastErr != null) {
                throw lastErr;
            }
        }
        if (!allowRetry) {
            return callGemini(texts, taskType);
        }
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

    @SuppressWarnings("unchecked")
    private List<List<Float>> callOpenRouter(List<String> texts) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", openRouterModel);
        body.put("input", texts);
        body.put("encoding_format", "float");
        if (sendDimensionsToOpenRouter && dimensions > 0) {
            body.put("dimensions", dimensions);
        }

        Map<String, Object> res = openRouterRest.post()
                .uri("/embeddings")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JSON);

        if (res == null || !(res.get("data") instanceof List<?> rawList) || rawList.isEmpty()) {
            throw new IllegalStateException("OpenRouter /embeddings returned empty data: " + res);
        }
        List<Map<String, Object>> data = new ArrayList<>((List<Map<String, Object>>) rawList);
        data.sort(Comparator.comparingInt(d -> d.get("index") instanceof Number n ? n.intValue() : 0));

        List<List<Float>> vectors = new ArrayList<>(data.size());
        for (Map<String, Object> item : data) {
            List<Number> rawVec = (List<Number>) item.get("embedding");
            if (rawVec == null || rawVec.isEmpty()) {
                throw new IllegalStateException("Missing embedding vector in OpenRouter response");
            }
            List<Number> sliced = rawVec.size() > dimensions ? rawVec.subList(0, dimensions) : rawVec;
            vectors.add(normalize(sliced));
        }
        return vectors;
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

        Map<String, Object> res = geminiRest.post()
                .uri("/models/{model}:batchEmbedContents", model)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("requests", requests))
                .retrieve().body(JSON);

        List<Map<String, Object>> embeddings = (List<Map<String, Object>>) res.get("embeddings");
        return embeddings.stream()
                .map(e -> {
                    List<Number> raw = (List<Number>) e.get("values");
                    List<Number> sliced = raw.size() > dimensions ? raw.subList(0, dimensions) : raw;
                    return normalize(sliced);
                })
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
