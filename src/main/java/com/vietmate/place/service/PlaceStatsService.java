package com.vietmate.place.service;

import com.vietmate.place.repository.PlaceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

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

    /** All provinces / cities of the place database, A – Z (advertising targets, UC136). */
    @Transactional(readOnly = true)
    public List<String> provinces() {
        return placeRepository.findProvinces();
    }

    /**
     * Province / city of a free-text destination such as "Đà Lạt" or "Phú Quốc": a province named in the text, otherwise the
     * province of most places whose name or address mentions it (advertising on trip pages, BR-30).
     */
    @Transactional(readOnly = true)
    public Optional<String> provinceOf(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String wanted = fold(text);
        Optional<String> named = placeRepository.findProvinces().stream()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .filter(p -> wanted.contains(fold(p)))
                .findFirst();
        if (named.isPresent()) {
            return named;
        }
        return placeRepository.findProvincesMentioning(text.trim()).stream().findFirst();
    }

    /** Lower case without Vietnamese accents. */
    static String fold(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace('đ', 'd'), Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}", "").trim();
    }
}
