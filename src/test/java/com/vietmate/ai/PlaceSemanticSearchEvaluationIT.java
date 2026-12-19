package com.vietmate.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.vietmate.ai.dto.PlaceSearchResult;
import com.vietmate.ai.service.EmbeddingService;
import com.vietmate.ai.service.PlaceEmbeddingService;

/**
 * Evaluates Gemini embeddings + Qdrant on the real place database.
 * Needs MySQL, GEMINI_API_KEY and QDRANT_* in .env.
 * Run: ./mvnw test -Dtest=PlaceSemanticSearchEvaluationIT
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlaceSemanticSearchEvaluationIT {

    @Autowired
    private EmbeddingService embeddingService;

    @Autowired
    private PlaceEmbeddingService placeService;

    @BeforeAll
    void indexPlaces() {
        if (!placeService.isWriteEnabled()) {
            System.out.println("DEF-87: Qdrant writes disabled — running read-only evaluation against existing index");
            return;
        }
        int count = placeService.indexAllPlaces(false).totalPlaces();
        System.out.println("Indexed places: " + count);
        assertTrue(count > 0, "places table has no PLACE_DB rows");
    }

    @Test
    void embeddingHas768Dimensions() {
        List<Float> v = embeddingService.embedQuery("Biển đẹp ở Đà Nẵng");
        assertEquals(768, v.size());
    }

    /** Query -> place expected in the top 3 (paraphrased, no exact names). */
    @Test
    void vietnameseQueriesFindExpectedPlaces() {
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("bãi tắm cát trắng để bơi", "Bãi biển Mỹ Khê");
        cases.put("cây cầu có bàn tay khổng lồ trên núi", "Sun World Bà Nà Hills");
        cases.put("khu phố cổ thắp đèn lồng về đêm", "Phố cổ Hội An");
        cases.put("ngắm mây sớm mai giữa đồi trà", "Đồi chè Cầu Đất");
        cases.put("cung đường đèo hiểm trở nhìn xuống hẻm sông", "Đèo Mã Pì Lèng");
        cases.put("tìm hiểu lịch sử, kiến trúc dinh thự của người H'Mông", "Dinh thự họ Vương");
        cases.put("dạo quanh hồ giữa lòng thành phố sương mù", "Hồ Xuân Hương");
        cases.put("chỗ hẹn hò lãng mạn có rừng thông", "Thung lũng Tình Yêu");

        int top1 = 0;
        int top3 = 0;
        for (Map.Entry<String, String> c : cases.entrySet()) {
            List<PlaceSearchResult> hits = placeService.search(c.getKey(), 3);
            List<String> names = hits.stream().map(PlaceSearchResult::name).toList();
            boolean first = !names.isEmpty() && names.get(0).equals(c.getValue());
            boolean inTop3 = names.contains(c.getValue());
            top1 += first ? 1 : 0;
            top3 += inTop3 ? 1 : 0;

            System.out.printf("%n[%s] \"%s\" (expected: %s)%n", inTop3 ? "OK" : "MISS", c.getKey(), c.getValue());
            hits.forEach(h -> System.out.printf("   %.4f  %s (%s)%n", h.score(), h.name(), h.province()));
        }
        System.out.printf("%nHit@1 = %d/%d, Hit@3 = %d/%d%n", top1, cases.size(), top3, cases.size());

        assertTrue(top3 >= cases.size() * 0.75, "Hit@3 below 75%");
    }

    @Test
    void provinceFilterOnlyReturnsThatProvince() {
        List<PlaceSearchResult> hits = placeService.search("điểm check-in đẹp", "Hà Giang", 5);
        hits.forEach(h -> System.out.printf("   [Hà Giang filter] %.4f  %s%n", h.score(), h.name()));
        assertTrue(!hits.isEmpty());
        assertTrue(hits.stream().allMatch(h -> "Hà Giang".equals(h.province())));
    }
}
