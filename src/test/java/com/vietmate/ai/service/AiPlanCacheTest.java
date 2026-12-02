package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiPlanCacheTest {

    @Test
    void buildKeyNormalizesCaseBudgetBucketAndSpecialCodeOrder() {
        String k1 = AiPlanCache.buildKey("  Đà Lạt ", 3, 2_900_000L, "BALANCED", List.of("elderly", "kids"), "thiên nhiên");
        String k2 = AiPlanCache.buildKey("đà lạt", 3, 3_100_000L, "balanced", List.of("kids", "elderly", "kids"), "Thiên nhiên");
        assertEquals(k1, k2);
    }

    @Test
    void putAndGetReturnsCachedPlanAndExpiresAfterTtl() throws InterruptedException {
        AiPlanCache cache = new AiPlanCache(40L);
        AiItineraryPlan sample = new AiItineraryPlan(
                "Khám phá Huế",
                "Lịch trình 1 ngày",
                List.of(new AiItineraryPlan.PlanDay(1, "Di sản", List.of())),
                null,
                List.of());
        String key = AiPlanCache.buildKey("Huế", 1, 1_500_000L, "BALANCED", List.of(), "");

        cache.put(key, sample);
        assertTrue(cache.get(key).isPresent());
        assertEquals("Khám phá Huế", cache.get(key).get().title());

        Thread.sleep(60L);
        assertTrue(cache.get(key).isEmpty());
    }
}
