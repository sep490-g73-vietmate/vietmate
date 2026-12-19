package com.vietmate.ai.job;

import com.vietmate.ai.service.PlaceEmbeddingService;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlaceIndexSyncJobTest {

    @Test
    void startsIncrementalSyncWhenQdrantIsConfiguredAndWriteEnabled() {
        PlaceEmbeddingService places = mock(PlaceEmbeddingService.class);
        when(places.isWriteEnabled()).thenReturn(true);
        when(places.startAsyncIndex(false)).thenReturn(true);

        new PlaceIndexSyncJob(places, "https://qdrant.example").run();

        verify(places).startAsyncIndex(false);
    }

    @Test
    void skipsWhenWriteIsDisabledOnDeveloperMachine() {
        PlaceEmbeddingService places = mock(PlaceEmbeddingService.class);
        when(places.isWriteEnabled()).thenReturn(false);

        new PlaceIndexSyncJob(places, "https://qdrant.example").run();

        verify(places).isWriteEnabled();
        org.mockito.Mockito.verifyNoMoreInteractions(places);
    }

    @Test
    void skipsWhenQdrantIsNotConfigured() {
        PlaceEmbeddingService places = mock(PlaceEmbeddingService.class);

        new PlaceIndexSyncJob(places, "").run();

        verifyNoInteractions(places);
    }
}
