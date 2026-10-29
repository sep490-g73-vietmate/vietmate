package com.vietmate.itinerary.service.impl;

import com.vietmate.itinerary.service.TransportFileStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.UUID;

/** Stores transport files under vietmate.upload.transport-dir (default uploads/transports, not served as static content). */
@Component
public class LocalTransportFileStore implements TransportFileStore {

    private final Path root;

    public LocalTransportFileStore(@Value("${vietmate.upload.transport-dir:uploads/transports}") String dir) {
        this.root = Paths.get(dir).toAbsolutePath().normalize();
    }

    @Override
    public String save(MultipartFile file) {
        String name = UUID.randomUUID().toString().replace("-", "") + extension(file.getOriginalFilename());
        try (InputStream in = file.getInputStream()) {
            Files.createDirectories(root);
            Files.copy(in, root.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not store the transport file", e);
        }
        return name;
    }

    @Override
    public Resource load(String path) {
        Path file = resolve(path);
        if (!Files.isRegularFile(file)) {
            throw new NoSuchElementException("Transport file " + path + " not found");
        }
        try {
            return new UrlResource(file.toUri());
        } catch (MalformedURLException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void delete(String path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(resolve(path));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not delete the transport file " + path, e);
        }
    }

    /** Paths always stay inside the storage folder. */
    private Path resolve(String path) {
        Path file = root.resolve(path).normalize();
        if (!file.startsWith(root)) {
            throw new IllegalArgumentException("Invalid transport file path " + path);
        }
        return file;
    }

    private static String extension(String original) {
        if (original == null || original.lastIndexOf('.') < 0) {
            return "";
        }
        return original.substring(original.lastIndexOf('.')).toLowerCase(Locale.ROOT);
    }
}
