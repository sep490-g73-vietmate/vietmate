package com.vietmate.ai.job;

import com.vietmate.ai.service.PlaceEmbeddingService;
import com.vietmate.common.config.SchedulingConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * JOB-06 Sync Place Index, daily at 03:30: sends new or changed PLACE_DB places to Qdrant and removes
 * points of deleted places (same incremental sync as the admin re-index button, never recreates the collection).
 * Skipped when Qdrant is not configured or a sync is already running. Owner: Tùng.
 */
@Component
public class PlaceIndexSyncJob {

    private static final Logger log = LoggerFactory.getLogger(PlaceIndexSyncJob.class);

    private final PlaceEmbeddingService places;
    private final String qdrantUrl;

    public PlaceIndexSyncJob(PlaceEmbeddingService places, @Value("${vietmate.qdrant.url:}") String qdrantUrl) {
        this.places = places;
        this.qdrantUrl = qdrantUrl;
    }

    @Scheduled(cron = "0 30 3 * * *", zone = SchedulingConfig.ZONE)
    public void run() {
        if (qdrantUrl == null || qdrantUrl.isBlank()) {
            log.debug("Place index sync skipped: Qdrant is not configured");
            return;
        }
        if (!places.isWriteEnabled()) {
            log.info("Place index sync skipped: Qdrant write is disabled on this machine (vietmate.qdrant.write-enabled=false)");
            return;
        }
        try {
            if (places.startAsyncIndex(false)) {
                log.info("Place index sync started");
            } else {
                log.info("Place index sync skipped: a sync is already running");
            }
        } catch (RuntimeException e) {
            log.error("Place index sync could not start", e);
        }
    }
}
