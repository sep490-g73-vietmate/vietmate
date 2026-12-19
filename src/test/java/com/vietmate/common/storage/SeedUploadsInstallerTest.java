package com.vietmate.common.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class SeedUploadsInstallerTest {

    @TempDir
    Path root;

    @Test
    void copiesEveryPictureOfSeedSqlAndKeepsExistingFiles() throws Exception {
        Path kept = root.resolve("banners/seed-hue-1.jpg");
        Files.createDirectories(kept.getParent());
        Files.writeString(kept, "mine");

        SeedUploadsInstaller installer = new SeedUploadsInstaller(root.toString());
        assertThat(installer.install()).isGreaterThan(20);

        assertThat(Files.readString(kept)).isEqualTo("mine");
        Matcher m = Pattern.compile("'(?:uploads/)?((?:banners|posts|private)/[^']+\\.(?:jpg|png))'")
                .matcher(Files.readString(Path.of("database/seed.sql")));
        int checked = 0;
        while (m.find()) {
            assertThat(root.resolve(m.group(1))).as(m.group(1)).exists();
            checked++;
        }
        assertThat(checked).isGreaterThan(20);
        assertThat(installer.install()).as("second start").isZero();
    }
}
