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

    /**
     * Start syncing PLACE_DB places from MySQL to Qdrant in the background.
     * Returns immediately so the browser never times out and retries a second thread.
     */
    @GetMapping("/reindex")
    public Map<String, Object> reindex(@RequestParam(defaultValue = "false") boolean recreate) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("collection", placeService.collection());
        if (!placeService.isWriteEnabled()) {
            body.put("startedNewRun", false);
            body.put("running", false);
            body.put("error", com.vietmate.ai.service.QdrantClient.WRITE_DISABLED_MESSAGE);
            body.put("progress", com.vietmate.ai.service.QdrantClient.WRITE_DISABLED_MESSAGE);
            return body;
        }
        boolean started = placeService.startAsyncIndex(recreate);
        body.put("startedNewRun", started);
        body.put("running", placeService.isRunning());
        body.put("progress", placeService.progressMessage());
        return body;
    }

    /** Semantic search, e.g. /dev/ai/places/search?q=bãi biển miền nam&limit=5&minScore=0.25&explain=true */
    @GetMapping("/search")
    public List<PlaceSearchResult> search(@RequestParam String q,
                                          @RequestParam(required = false) String province,
                                          @RequestParam(defaultValue = "5") int limit,
                                          @RequestParam(defaultValue = "0.25") double minScore,
                                          @RequestParam(defaultValue = "false") boolean explain) {
        return placeService.search(q, province, Math.min(Math.max(limit, 1), 50), minScore, explain);
    }

    /** Show the real cause (incl. the Gemini / Qdrant error body) instead of a bare 500 page. */
    @org.springframework.web.bind.annotation.ExceptionHandler(Exception.class)
    public org.springframework.http.ResponseEntity<Map<String, Object>> onError(Exception ex) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("error", ex.getClass().getSimpleName());
        body.put("message", String.valueOf(ex.getMessage()));
        if (ex instanceof org.springframework.web.client.RestClientResponseException r) {
            body.put("remoteStatus", r.getStatusCode().value());
            body.put("remoteBody", r.getResponseBodyAsString());
        }
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        if (root != ex) {
            body.put("rootCause", root.getClass().getSimpleName() + ": " + root.getMessage());
        }
        return org.springframework.http.ResponseEntity.internalServerError().body(body);
    }
}
