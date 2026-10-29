package com.vietmate.common.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalFileStorageServiceTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1};
    private static final byte[] PDF = "%PDF-1.7 test".getBytes();

    @TempDir Path root;

    private LocalFileStorageService service() {
        return new LocalFileStorageService(root.toString());
    }

    @Test
    void storesUnderARandomNameAndLoadsIt() throws Exception {
        StoredFile f = service().store(new MockMultipartFile("file", "../../cccd.jpg", "image/jpeg", JPEG),
                FileStorageService.ID_CARD_FOLDER, FileRules.IMAGE_5MB);

        assertThat(f.path()).startsWith("private/id-cards/").endsWith(".jpg").doesNotContain("cccd");
        assertThat(f.originalName()).isEqualTo("cccd.jpg");
        assertThat(Files.readAllBytes(root.resolve(f.path()))).isEqualTo(JPEG);
        assertThat(service().load(f.path()).exists()).isTrue();
        assertThat(service().delete(f.path())).isTrue();
        assertThat(service().delete(f.path())).isFalse();
    }

    @Test
    void refusesWrongTypeTooLargeEmptyAndFakeContent() {
        LocalFileStorageService s = service();
        assertThatThrownBy(() -> s.store(new MockMultipartFile("f", "a.pdf", "application/pdf", PDF), "x", FileRules.IMAGE_5MB))
                .isInstanceOf(FileStorageException.class);
        assertThatThrownBy(() -> s.store(new MockMultipartFile("f", "a.jpg", "image/jpeg", new byte[0]), "x", FileRules.IMAGE_5MB))
                .isInstanceOf(FileStorageException.class);
        assertThatThrownBy(() -> s.store(new MockMultipartFile("f", "a.jpg", "image/jpeg", new byte[(int) FileRules.FIVE_MB + 1]), "x", FileRules.IMAGE_5MB))
                .isInstanceOf(FileStorageException.class);
        // an executable renamed to .jpg
        assertThatThrownBy(() -> s.store(new MockMultipartFile("f", "a.jpg", "image/jpeg", "MZ\u0090\u0000rest".getBytes()), "x", FileRules.IMAGE_5MB))
                .isInstanceOf(FileStorageException.class);
        assertThat(s.store(new MockMultipartFile("f", "ve.pdf", "application/pdf", PDF), "trips/1", FileRules.IMAGE_OR_PDF_5MB).path())
                .endsWith(".pdf");
    }

    @Test
    void pathsCannotLeaveTheStorageRoot() {
        LocalFileStorageService s = service();
        assertThatThrownBy(() -> s.load("../secret.txt")).isInstanceOf(FileStorageException.class);
        assertThatThrownBy(() -> s.load("/etc/passwd")).isInstanceOf(FileStorageException.class);
        assertThatThrownBy(() -> s.store(new MockMultipartFile("f", "a.jpg", "image/jpeg", JPEG), "../up", FileRules.IMAGE_5MB))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
