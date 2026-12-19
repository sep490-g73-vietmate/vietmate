package com.vietmate.common.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Puts the pictures used by database/seed.sql (banners, posts, sample ID card, sample licences) into the upload folder
 * when the application starts, so a fresh clone or a new server shows them without copying a zip by hand. They are
 * part of the code (src/main/resources/seed-uploads, same folders as uploads/). An existing file is never overwritten.
 * Pictures uploaded by users stay outside Git.
 */
@Component
public class SeedUploadsInstaller implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedUploadsInstaller.class);
    private static final String FOLDER = "seed-uploads/";

    private final Path root;

    public SeedUploadsInstaller(@Value("${vietmate.storage.root:uploads}") String root) {
        this.root = Paths.get(root).toAbsolutePath().normalize();
    }

    @Override
    public void run(ApplicationArguments args) {
        install();
    }

    /** Returns how many files were copied. Never stops the start-up: a missing sample picture is not an error. */
    int install() {
        int copied = 0;
        try {
            for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath*:" + FOLDER + "**/*.*")) {
                String url = r.getURL().toString();
                Path target = root.resolve(url.substring(url.lastIndexOf(FOLDER) + FOLDER.length())).normalize();
                if (!r.isReadable() || !target.startsWith(root) || Files.exists(target)) {
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (InputStream in = r.getInputStream()) {
                    Files.copy(in, target);
                    copied++;
                }
            }
            if (copied > 0) {
                log.info("Copied {} sample picture(s) to {}", copied, root);
            }
        } catch (IOException | RuntimeException e) {
            log.warn("Sample pictures were not copied to {}: {}", root, e.getMessage());
        }
        return copied;
    }
}
