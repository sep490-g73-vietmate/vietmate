package com.vietmate.common.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.PathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Stores files on the local disk of the server. */
@Service
public class LocalFileStorageService implements FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorageService.class);

    private static final Pattern SAFE_FOLDER = Pattern.compile("[a-z0-9_-]+(/[a-z0-9_-]+)*");
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp",
            "application/pdf", ".pdf");

    private final Path root;

    public LocalFileStorageService(@Value("${vietmate.storage.root:uploads}") String root) {
        this.root = Paths.get(root).toAbsolutePath().normalize();
    }

    @Override
    public StoredFile store(MultipartFile file, String folder, FileRules rules) {
        if (file == null || file.isEmpty()) {
            throw new FileStorageException("Vui lòng chọn tệp để tải lên.");
        }
        if (file.getSize() > rules.maxBytes()) {
            throw new FileStorageException("Tệp vượt quá dung lượng cho phép (" + rules.maxBytes() / (1024 * 1024) + " MB).");
        }
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!rules.allowedTypes().contains(type) || !EXTENSIONS.containsKey(type)) {
            throw new FileStorageException("Định dạng tệp không được hỗ trợ.");
        }
        if (folder == null || !SAFE_FOLDER.matcher(folder).matches()) {
            throw new IllegalArgumentException("Invalid storage folder: " + folder);
        }

        byte[] head;
        try (InputStream in = file.getInputStream()) {
            head = in.readNBytes(12);
        } catch (IOException e) {
            throw new FileStorageException("Không đọc được tệp tải lên.", e);
        }
        if (!contentMatches(type, head)) {
            throw new FileStorageException("Nội dung tệp không khớp với định dạng của tệp.");
        }

        String relative = folder + "/" + UUID.randomUUID() + EXTENSIONS.get(type);
        Path target = resolve(relative);
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new FileStorageException("Không lưu được tệp. Vui lòng thử lại.", e);
        }
        String original = file.getOriginalFilename() == null ? "" : Paths.get(file.getOriginalFilename()).getFileName().toString();
        log.info("Stored upload {} ({} bytes, {})", relative, file.getSize(), type);
        return new StoredFile(relative, original, type, file.getSize());
    }

    @Override
    public Resource load(String path) {
        Path file = resolve(path);
        if (!Files.isRegularFile(file)) {
            throw new FileStorageException("Không tìm thấy tệp.");
        }
        return new PathResource(file);
    }

    @Override
    public boolean delete(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        try {
            return Files.deleteIfExists(resolve(path));
        } catch (IOException e) {
            log.warn("Could not delete stored file {}: {}", path, e.getMessage());
            return false;
        }
    }

    /** Resolves a stored path and refuses anything that would leave the storage root ("../", absolute paths). */
    Path resolve(String path) {
        if (path == null || path.isBlank()) {
            throw new FileStorageException("Đường dẫn tệp không hợp lệ.");
        }
        Path resolved = root.resolve(path).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            throw new FileStorageException("Đường dẫn tệp không hợp lệ.");
        }
        return resolved;
    }

    /** Checks the first bytes so that a renamed .exe is not accepted as a photo. */
    static boolean contentMatches(String type, byte[] head) {
        return switch (type) {
            case "image/jpeg" -> startsWith(head, 0xFF, 0xD8, 0xFF);
            case "image/png" -> startsWith(head, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A);
            case "image/webp" -> startsWith(head, 'R', 'I', 'F', 'F') && head.length >= 12
                    && Arrays.equals(Arrays.copyOfRange(head, 8, 12), new byte[]{'W', 'E', 'B', 'P'});
            case "application/pdf" -> startsWith(head, '%', 'P', 'D', 'F');
            default -> false;
        };
    }

    private static boolean startsWith(byte[] data, int... prefix) {
        if (data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((data[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
