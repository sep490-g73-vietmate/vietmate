package com.vietmate.place.service;

import com.vietmate.place.repository.PlaceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Read-only figures of the place database for the home page (SCR-01, W10-3.16):
 * how many places and provinces it covers and the provinces with the most places.
 */
@Service
public class PlaceStatsService {

    /** @param topProvinces provinces with the most places, most first */
    public record Stats(long places, int provinces, List<ProvinceCount> topProvinces) {
        public static final Stats EMPTY = new Stats(0, 0, List.of());
    }

    public record ProvinceCount(String province, long places) {
    }

    private final PlaceRepository placeRepository;

    public PlaceStatsService(PlaceRepository placeRepository) {
        this.placeRepository = placeRepository;
    }

    @Transactional(readOnly = true)
    public Stats stats(int top) {
        List<ProvinceCount> all = placeRepository.countByProvince().stream()
                .map(r -> new ProvinceCount((String) r[0], ((Number) r[1]).longValue()))
                .toList();
        long total = all.stream().mapToLong(ProvinceCount::places).sum();
        return new Stats(total, all.size(), all.stream().limit(Math.max(0, top)).toList());
    }
}
