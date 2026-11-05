package com.vietmate.itinerary.service;

import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.common.storage.StoredFile;
import com.vietmate.itinerary.service.impl.SharedTransportFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SharedTransportFileStoreTest {

    @Mock FileStorageService storage;

    private final MockMultipartFile file = new MockMultipartFile("f", "a.png", "image/png", new byte[] {1});

    @Test
    void savesInAPrivateFolder() {
        when(storage.store(file, "private/transports", FileRules.IMAGE_OR_PDF_5MB))
                .thenReturn(new StoredFile("private/transports/x.png", "a.png", "image/png", 1));

        assertThat(new SharedTransportFileStore(storage).save(file)).isEqualTo("private/transports/x.png");
    }

    @Test
    void aRefusedFileBecomesABusinessRuleError() {
        when(storage.store(any(), anyString(), any())).thenThrow(new FileStorageException("Tệp không hợp lệ"));

        assertThatThrownBy(() -> new SharedTransportFileStore(storage).save(file))
                .isInstanceOf(ItineraryRuleException.class).hasMessage("Tệp không hợp lệ");
    }

    @Test
    void aMissingFileIsNotFound() {
        when(storage.load("x")).thenThrow(new FileStorageException("missing"));

        assertThatThrownBy(() -> new SharedTransportFileStore(storage).load("x")).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void deleteIgnoresAnEmptyPath() {
        new SharedTransportFileStore(storage).delete(null);
        verifyNoInteractions(storage);

        new SharedTransportFileStore(storage).delete("private/transports/x.png");
        verify(storage).delete("private/transports/x.png");
    }
}
