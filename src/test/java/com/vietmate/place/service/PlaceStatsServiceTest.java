package com.vietmate.place.service;

import com.vietmate.place.repository.PlaceRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlaceStatsServiceTest {

    @Test
    void countsPlacesAndProvincesAndKeepsTheTopOnes() {
        PlaceRepository repo = mock(PlaceRepository.class);
        when(repo.countByProvince()).thenReturn(List.of(
                new Object[]{"Hà Nội", 300L}, new Object[]{"Đà Nẵng", 200L}, new Object[]{"Huế", 50L}));

        PlaceStatsService.Stats stats = new PlaceStatsService(repo).stats(2);

        assertThat(stats.places()).isEqualTo(550);
        assertThat(stats.provinces()).isEqualTo(3);
        assertThat(stats.topProvinces()).extracting(PlaceStatsService.ProvinceCount::province).containsExactly("Hà Nội", "Đà Nẵng");
    }

    @Test
    void anEmptyDatabaseGivesZeros() {
        PlaceRepository repo = mock(PlaceRepository.class);
        when(repo.countByProvince()).thenReturn(List.of());
        assertThat(new PlaceStatsService(repo).stats(6)).isEqualTo(new PlaceStatsService.Stats(0, 0, List.of()));
    }

    @Test
    void mergesLegacyPre2025ProvinceNamesIntoCanonicalProvinces() {
        PlaceRepository repo = mock(PlaceRepository.class);
        when(repo.countByProvince()).thenReturn(List.of(
                new Object[]{"Tuyên Quang", 65L},
                new Object[]{"Hà Giang", 37L},
                new Object[]{"An Giang", 187L},
                new Object[]{"Kiên Giang", 21L},
                new Object[]{"Đà Nẵng", 156L},
                new Object[]{"Quảng Nam", 3L}));

        PlaceStatsService.Stats stats = new PlaceStatsService(repo).stats(3);

        assertThat(stats.places()).isEqualTo(469);
        assertThat(stats.provinces()).isEqualTo(3);
        assertThat(stats.topProvinces()).containsExactly(
                new PlaceStatsService.ProvinceCount("An Giang", 208L),
                new PlaceStatsService.ProvinceCount("Đà Nẵng", 159L),
                new PlaceStatsService.ProvinceCount("Tuyên Quang", 102L));
    }
}
