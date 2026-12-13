package com.vietmate.place.client;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Names of nearby restaurants / hotels shown to Vietnamese users (OpenStreetMap tags from Geoapify). */
class PlaceDisplayNameTest {

    @Test
    void vietnameseTagWinsOverTheMainName() {
        assertThat(PlaceSearchClient.displayName("Be Anh Seafood",
                Map.of("name:vi", "Nhà hàng hải sản Bé Anh", "name:ko", "베안")))
                .isEqualTo("Nhà hàng hải sản Bé Anh");
    }

    @Test
    void latinMainNameIsKeptWhenThereIsNoVietnameseTag() {
        assertThat(PlaceSearchClient.displayName("Hilton Da Nang", Map.of())).isEqualTo("Hilton Da Nang");
        assertThat(PlaceSearchClient.displayName("Phở Hồng ", null)).isEqualTo("Phở Hồng");
    }

    @Test
    void koreanOnlyNameFallsBackToEnglishOrIsHidden() {
        assertThat(PlaceSearchClient.displayName("고기집", Map.of("name:en", "Gogi House"))).isEqualTo("Gogi House");
        assertThat(PlaceSearchClient.displayName("한국관", Map.of("name:ko", "한국관"))).isNull();
        assertThat(PlaceSearchClient.displayName("海底捞", null)).isNull();
    }

    @Test
    void mixedNameKeepsOnlyItsLatinPart() {
        assertThat(PlaceSearchClient.displayName("XÓM MỚI GARDEN ĐÀ NẴNG (씀모이가든 다낭)", Map.of()))
                .isEqualTo("XÓM MỚI GARDEN ĐÀ NẴNG");
        assertThat(PlaceSearchClient.readableName("Bánh mì AA 반미")).isEqualTo("Bánh mì AA");
        assertThat(PlaceSearchClient.readableName("반미 해피 브레드")).isNull();
    }

    @Test
    void vietnameseLettersCountAsLatin() {
        assertThat(PlaceSearchClient.isLatin("Khách sạn Mường Thanh Đà Nẵng")).isTrue();
        assertThat(PlaceSearchClient.isLatin("Lotte ホテル")).isFalse();
    }
}
