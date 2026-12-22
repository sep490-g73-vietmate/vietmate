package com.vietmate.place.service;

import com.vietmate.place.repository.PlaceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Read-only figures of the place database for the home page (SCR-01, W10-3.16):
 * how many places and provinces it covers and the provinces with the most places.
 */
@Service
public class PlaceStatsService {

    /** Legacy pre-2025 province names mapped to their canonical post-merger 34-province names. */
    private static final Map<String, String> LEGACY_TO_CANONICAL_PROVINCE = Map.ofEntries(
            Map.entry("ha giang", "Tuyên Quang"),
            Map.entry("kien giang", "An Giang"),
            Map.entry("quang nam", "Đà Nẵng"),
            Map.entry("thua thien hue", "Huế"),
            Map.entry("tp. hue", "Huế"),
            Map.entry("thanh pho hue", "Huế"),
            Map.entry("ba ria - vung tau", "Hồ Chí Minh"),
            Map.entry("ba ria vung tau", "Hồ Chí Minh"),
            Map.entry("binh duong", "Hồ Chí Minh"),
            Map.entry("binh thuan", "Lâm Đồng"),
            Map.entry("dak nong", "Lâm Đồng"),
            Map.entry("yen bai", "Lào Cai"),
            Map.entry("bac kan", "Thái Nguyên"),
            Map.entry("hoa binh", "Phú Thọ"),
            Map.entry("vinh phuc", "Phú Thọ"),
            Map.entry("bac giang", "Bắc Ninh"),
            Map.entry("hai duong", "Hải Phòng"),
            Map.entry("thai binh", "Hưng Yên"),
            Map.entry("ha nam", "Ninh Bình"),
            Map.entry("nam dinh", "Ninh Bình"),
            Map.entry("quang binh", "Quảng Trị"),
            Map.entry("kon tum", "Quảng Ngãi"),
            Map.entry("binh dinh", "Gia Lai"),
            Map.entry("phu yen", "Đắk Lắk"),
            Map.entry("ninh thuan", "Khánh Hòa"),
            Map.entry("binh phuoc", "Đồng Nai"),
            Map.entry("long an", "Tây Ninh"),
            Map.entry("tien giang", "Đồng Tháp"),
            Map.entry("ben tre", "Vĩnh Long"),
            Map.entry("tra vinh", "Vĩnh Long"),
            Map.entry("hau giang", "Cần Thơ"),
            Map.entry("soc trang", "Cần Thơ"),
            Map.entry("bac lieu", "Cà Mau")
    );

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
        Map<String, Long> merged = new LinkedHashMap<>();
        for (Object[] r : placeRepository.countByProvince()) {
            String raw = (String) r[0];
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String canonical = canonicalProvince(raw);
            merged.merge(canonical, ((Number) r[1]).longValue(), Long::sum);
        }
        List<ProvinceCount> all = merged.entrySet().stream()
                .map(e -> new ProvinceCount(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingLong(ProvinceCount::places).reversed()
                        .thenComparing(ProvinceCount::province))
                .toList();
        long total = all.stream().mapToLong(ProvinceCount::places).sum();
        return new Stats(total, all.size(), all.stream().limit(Math.max(0, top)).toList());
    }

    static String canonicalProvince(String raw) {
        String trimmed = raw.trim();
        return LEGACY_TO_CANONICAL_PROVINCE.getOrDefault(fold(trimmed), trimmed);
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
