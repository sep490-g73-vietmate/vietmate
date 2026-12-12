package com.vietmate.ai.job;

import com.vietmate.ai.service.PlaceEmbeddingService;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlaceIndexSyncJobTest {

    @Test
    void startsIncrementalSyncWhenQdrantIsConfigured() {
        PlaceEmbeddingService places = mock(PlaceEmbeddingService.class);
        when(places.startAsyncIndex(false)).thenReturn(true);

        new PlaceIndexSyncJob(places, "https://qdrant.example").run();

        verify(places).startAsyncIndex(false);
    }

    @Test
    void skipsWhenQdrantIsNotConfigured() {
        PlaceEmbeddingService places = mock(PlaceEmbeddingService.class);

        new PlaceIndexSyncJob(places, "").run();

        verifyNoInteractions(places);
    }
}
