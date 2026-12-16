package com.vietmate.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import com.vietmate.ai.service.QdrantClient;

/**
 * Talks to the real Qdrant Cloud cluster from .env (QDRANT_URL, QDRANT_API_KEY).
 * Uses fake 4-dimensional vectors, so no embedding model is needed.
 * Run: ./mvnw test -Dtest=QdrantClientIT
 */
@SpringBootTest(classes = QdrantClient.class)
class QdrantClientIT {

    private static final String COLLECTION = "vietmate_test_" + System.currentTimeMillis();

    @org.springframework.beans.factory.annotation.Autowired
    private QdrantClient qdrant;

    @Test
    void connectCreateUpsertSearchDelete() {
        Assumptions.assumeTrue(qdrant.isWriteEnabled(),
                "DEF-87: Skipping Qdrant write IT unless QDRANT_WRITE_ENABLED=true against a dedicated test cluster");
        // 1. Connection + API key
        Map<String, Object> list = qdrant.listCollections();
        System.out.println("Collections: " + list.get("result"));
        assertEquals("ok", list.get("status"));

        try {
            // 2. Create collection
            assertEquals("ok", qdrant.createCollection(COLLECTION, 4).get("status"));

            // 3. Upsert 3 points with hand-made vectors
            qdrant.upsert(COLLECTION, List.of(
                    Map.of("id", 1, "vector", List.of(0.9f, 0.1f, 0.0f, 0.0f), "payload", Map.of("name", "Ha Long Bay")),
                    Map.of("id", 2, "vector", List.of(0.0f, 0.9f, 0.1f, 0.0f), "payload", Map.of("name", "Hoi An")),
                    Map.of("id", 3, "vector", List.of(0.0f, 0.0f, 0.1f, 0.9f), "payload", Map.of("name", "Da Lat"))));

            // 4. Search: vector close to point 1
            List<Map<String, Object>> hits = qdrant.search(COLLECTION, List.of(1.0f, 0.0f, 0.0f, 0.0f), 2);
            hits.forEach(h -> System.out.println("Hit: " + h));
            assertNotNull(hits);
            assertEquals(1, ((Number) hits.get(0).get("id")).intValue());
        } finally {
            // 5. Clean up
            qdrant.deleteCollection(COLLECTION);
        }
    }
}
