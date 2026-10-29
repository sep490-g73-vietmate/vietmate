package com.vietmate.itinerary.service;

import com.vietmate.itinerary.service.impl.LocalTransportFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalTransportFileStoreTest {

    @TempDir Path dir;

    @Test
    void saveLoadAndDeleteAFile() throws Exception {
        LocalTransportFileStore store = new LocalTransportFileStore(dir.toString());
        MockMultipartFile f = new MockMultipartFile("receipt", "Ve Tau.PDF", "application/pdf", "pdf".getBytes());

        String path = store.save(f);
        Resource r = store.load(path);

        assertThat(path).endsWith(".pdf").doesNotContain("Ve Tau");
        assertThat(r.getContentAsByteArray()).isEqualTo("pdf".getBytes());

        store.delete(path);
        assertThat(Files.exists(dir.resolve(path))).isFalse();
        store.delete(path);
        store.delete(null);
    }

    @Test
    void pathsCannotLeaveTheFolder() {
        LocalTransportFileStore store = new LocalTransportFileStore(dir.toString());

        assertThatThrownBy(() -> store.load("../secret.txt")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.load("missing.png")).isInstanceOf(NoSuchElementException.class);
    }
}
