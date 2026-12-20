package com.vietmate.place.service;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DestinationPhotoServiceTest {

    @Test
    void cleanKeepsTheFirstPlaceAndKnownAliases() {
        assertThat(DestinationPhotoService.clean("Đà Nẵng – Hội An")).isEqualTo("Đà Nẵng");
        assertThat(DestinationPhotoService.clean("Sa Pa, Lào Cai")).isEqualTo("Sa Pa");
        assertThat(DestinationPhotoService.clean("Thành phố Hồ Chí Minh")).isEqualTo("Thành phố Hồ Chí Minh");
        assertThat(DestinationPhotoService.clean("sapa")).isEqualTo("Sa Pa");
        assertThat(DestinationPhotoService.clean("Hạ Long")).isEqualTo("Vịnh Hạ Long");
        assertThat(DestinationPhotoService.clean("  ")).isEmpty();
        assertThat(DestinationPhotoService.clean(null)).isEmpty();
    }

    @Test
    void imageSourceTakesAJpegPhotoAndSkipsMapsAndDrawings() {
        assertThat(DestinationPhotoService.imageSource(Map.of("thumbnail",
                Map.of("source", "https://upload.wikimedia.org/x/330px-Da_Lat.jpg"))))
                .isEqualTo("https://upload.wikimedia.org/x/330px-Da_Lat.jpg");
        assertThat(DestinationPhotoService.imageSource(Map.of("thumbnail",
                Map.of("source", "https://upload.wikimedia.org/x/330px-Vietnam_location_map.jpg")))).isNull();
        assertThat(DestinationPhotoService.imageSource(Map.of("thumbnail",
                Map.of("source", "https://upload.wikimedia.org/x/330px-Flag.svg.png")))).isNull();
        assertThat(DestinationPhotoService.imageSource(null)).isNull();
    }
}
