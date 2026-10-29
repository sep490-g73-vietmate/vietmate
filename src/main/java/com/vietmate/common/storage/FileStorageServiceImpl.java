package com.vietmate.common.storage;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.UUID;

@Service
public class FileStorageServiceImpl implements FileStorageService {

    private final Path privateStorageLocation;

    public FileStorageServiceImpl() {
        this.privateStorageLocation = Paths.get(ID_CARD_FOLDER).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.privateStorageLocation);
        } catch (IOException e) {
            throw new RuntimeException("Could not initialize private storage directory", e);
        }
    }

    public FileStorageServiceImpl(Path customLocation) {
        this.privateStorageLocation = customLocation.toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.privateStorageLocation);
        } catch (IOException e) {
            throw new RuntimeException("Could not initialize private storage directory", e);
        }
    }

    @Override
    public String storePrivateIdFile(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File must not be null or empty");
        }

        String extension = determineExtension(file);
        String randomFilename = UUID.randomUUID().toString() + "." + extension;

        Path targetLocation = this.privateStorageLocation.resolve(randomFilename).normalize();
        if (!targetLocation.startsWith(this.privateStorageLocation)) {
            throw new SecurityException("Cannot store file outside target directory");
        }

        try (InputStream inputStream = file.getInputStream()) {
            Files.copy(inputStream, targetLocation, StandardCopyOption.REPLACE_EXISTING);
        }

        // Return relative path matching seed convention: private/id-cards/<uuid>.<ext>
        return "private/id-cards/" + randomFilename;
    }

    @Override
    public void deletePrivateFile(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return;
        }
        try {
            String filename = Paths.get(relativePath).getFileName().toString();
            Path filePath = this.privateStorageLocation.resolve(filename).normalize();
            if (filePath.startsWith(this.privateStorageLocation)) {
                Files.deleteIfExists(filePath);
            }
        } catch (IOException ignored) {
            // Silently ignore to avoid leaking details or failing caller
        }
    }

    private String determineExtension(MultipartFile file) {
        String originalName = file.getOriginalFilename();
        if (originalName != null && originalName.contains(".")) {
            String ext = originalName.substring(originalName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            if ("jpeg".equals(ext)) return "jpg";
            if ("jpg".equals(ext) || "png".equals(ext) || "webp".equals(ext)) {
                return ext;
            }
        }
        String contentType = file.getContentType();
        if (contentType != null) {
            String lower = contentType.toLowerCase(Locale.ROOT);
            if (lower.contains("png")) return "png";
            if (lower.contains("webp")) return "webp";
            if (lower.contains("jpeg") || lower.contains("jpg")) return "jpg";
        }
        return "jpg";
    }
}

