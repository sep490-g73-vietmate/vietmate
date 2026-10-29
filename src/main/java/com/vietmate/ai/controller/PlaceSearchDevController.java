package com.vietmate.ai.controller;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.vietmate.ai.dto.PlaceSearchResult;
import com.vietmate.ai.service.PlaceEmbeddingService;

/**
 * Development only: manual testing of Gemini embeddings + Qdrant place search.
 * Open under /dev/** (no login). Remove or restrict to ADMIN before the release.
 */
@RestController
@RequestMapping("/dev/ai/places")
public class PlaceSearchDevController {

    private final PlaceEmbeddingService placeService;

    public PlaceSearchDevController(PlaceEmbeddingService placeService) {
        this.placeService = placeService;
    }

    /** Re-read PLACE_DB places from MySQL and upsert them into Qdrant. */
    @GetMapping("/reindex")
    public Map<String, Object> reindex(@RequestParam(defaultValue = "false") boolean recreate) {
        int count = placeService.indexAllPlaces(recreate);
        return Map.of("collection", placeService.collection(), "indexed", count, "recreated", recreate);
    }

    /** Semantic search, e.g. /dev/ai/places/search?q=biển đẹp&province=Đà Nẵng&limit=5 */
    @GetMapping("/search")
    public List<PlaceSearchResult> search(@RequestParam String q,
                                          @RequestParam(required = false) String province,
                                          @RequestParam(defaultValue = "5") int limit) {
        return placeService.search(q, province, Math.min(Math.max(limit, 1), 50));
    }
}
