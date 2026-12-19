package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * In-memory LRU + TTL cache for popular AI itinerary skeletons (when the user provides no custom free-text note).
 * Stores only real-AI plans so repeated standard requests return in under 1 second without re-invoking the LLM.
 */
@Component
public class AiPlanCache {

    static final int MAX_ENTRIES = 100;
    static final long DEFAULT_TTL_MS = Duration.ofHours(2).toMillis();

    private final long ttlMs;
    private final Map<String, CacheEntry> store;

    public AiPlanCache() {
        this(DEFAULT_TTL_MS);
    }

    AiPlanCache(long ttlMs) {
        this.ttlMs = ttlMs > 0 ? ttlMs : DEFAULT_TTL_MS;
        this.store = Collections.synchronizedMap(new LinkedHashMap<>(MAX_ENTRIES + 1, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, CacheEntry> eldest) {
                return size() > MAX_ENTRIES;
            }
        });
    }

    public static String buildKey(
            String destination,
            int days,
            long budgetVnd,
            String pace,
            Collection<String> specialCodes,
            String interests) {
        String normDest = normalize(destination);
        String normPace = normalize(pace);
        long bucket = Math.max(0L, Math.round(budgetVnd / 500_000.0) * 500_000L);
        String normCodes = specialCodes == null ? "" : specialCodes.stream()
                .filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toLowerCase(Locale.ROOT))
                .sorted()
                .distinct()
                .collect(Collectors.joining(","));
        String normInterests = normalize(interests);
        return normDest + "|" + days + "|" + bucket + "|" + normPace + "|" + normCodes + "|" + normInterests;
    }

    public Optional<AiItineraryPlan> get(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        CacheEntry entry = store.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (System.currentTimeMillis() > entry.expiresAtMs) {
            store.remove(key);
            return Optional.empty();
        }
        return Optional.of(entry.plan);
    }

    public void put(String key, AiItineraryPlan plan) {
        if (key == null || key.isBlank() || plan == null || plan.days() == null || plan.days().isEmpty()) {
            return;
        }
        store.put(key, new CacheEntry(plan, System.currentTimeMillis() + ttlMs));
    }

    public void clear() {
        store.clear();
    }

    public int size() {
        return store.size();
    }

    private static String normalize(String s) {
        if (s == null) {
            return "";
        }
        return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private record CacheEntry(AiItineraryPlan plan, long expiresAtMs) {
    }
}
