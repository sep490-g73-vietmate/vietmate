package com.vietmate.ai.service;

import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.ai.dto.PlaceSearchResult;
import com.vietmate.place.client.PlaceSearchClient;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.when;

/**
 * Unit tests for PlaceCandidateService.retrieveCandidates (GBR-04, BR-24, BR-25).
 */
@ExtendWith(MockitoExtension.class)
class PlaceCandidateServiceTest {

    @Mock PlaceEmbeddingService embeddingService;
    @Mock PlaceSearchClient placeSearchClient;
    @Mock JdbcTemplate jdbc;

    private PlaceCandidateService service;

    @BeforeEach
    void setUp() {
        service = new PlaceCandidateService(embeddingService, placeSearchClient, jdbc);
    }

    @Test
    void retrieveCandidatesCombinesQdrantSightsAndRestaurantsAndFiltersExcludedOrSpam() {
        List<PlaceSearchResult> qdrantHits = List.of(
                new PlaceSearchResult(1L, 0.92, "Hồ Xuân Hương", "Lâm Đồng", "NATURE",
                        "Phường 1, Thành phố Đà Lạt, Lâm Đồng", "Hồ trung tâm", BigDecimal.ZERO, new BigDecimal("4.8")),
                new PlaceSearchResult(2L, 0.89, "Quảng trường Lâm Viên", "Lâm Đồng", "ATTRACTION",
                        "Phường 10, Thành phố Đà Lạt, Lâm Đồng", "Biểu tượng", BigDecimal.ZERO, new BigDecimal("4.7")),
                new PlaceSearchResult(3L, 0.87, "Vườn hoa Thành phố Đà Lạt", "Lâm Đồng", "ATTRACTION",
                        "Phường 8, Thành phố Đà Lạt, Lâm Đồng", "Vườn hoa", new BigDecimal("100000"), new BigDecimal("4.6")),
                new PlaceSearchResult(4L, 0.85, "Thiền viện Trúc Lâm Đà Lạt", "Lâm Đồng", "SPIRITUAL",
                        "Phường 3, Thành phố Đà Lạt, Lâm Đồng", "Thiền viện", BigDecimal.ZERO, new BigDecimal("4.8")),
                new PlaceSearchResult(5L, 0.83, "Đồi chè Cầu Đất", "Lâm Đồng", "NATURE",
                        "Xã Xuân Trường, Thành phố Đà Lạt, Lâm Đồng", "Đồi chè", BigDecimal.ZERO, new BigDecimal("4.7")),
                new PlaceSearchResult(6L, 0.82, "Núi Langbiang", "Lâm Đồng", "NATURE",
                        "Huyện Lạc Dương, Lâm Đồng", "Đỉnh núi", new BigDecimal("50000"), new BigDecimal("4.7")),
                new PlaceSearchResult(7L, 0.90, "Nhà hàng Cơm Niêu Hương Việt", "Lâm Đồng", "RESTAURANT",
                        "Phường 2, Thành phố Đà Lạt, Lâm Đồng", "Cơm niêu", new BigDecimal("150000"), new BigDecimal("4.5")),
                new PlaceSearchResult(8L, 0.88, "Lẩu gà lá é Tao Ngộ Đà Lạt", "Lâm Đồng", "RESTAURANT",
                        "Đường 3/4, Thành phố Đà Lạt, Lâm Đồng", "Đặc sản", new BigDecimal("180000"), new BigDecimal("4.6")),
                new PlaceSearchResult(9L, 0.86, "Bánh ướt lòng gà Trang Đà Lạt", "Lâm Đồng", "RESTAURANT",
                        "Tăng Bạt Hổ, Thành phố Đà Lạt, Lâm Đồng", "Ăn sáng", new BigDecimal("60000"), new BigDecimal("4.5")),
                // Excluded ID and OSM street spam must be dropped
                new PlaceSearchResult(10L, 0.84, "Điểm đã khóa", "Lâm Đồng", "ATTRACTION",
                        "Phường 1, Thành phố Đà Lạt, Lâm Đồng", "", BigDecimal.ZERO, new BigDecimal("4.5")),
                new PlaceSearchResult(11L, 0.80, "Hoang Van Thu Street", "Lâm Đồng", "ATTRACTION",
                        "Phường 5, Thành phố Đà Lạt, Lâm Đồng", "", BigDecimal.ZERO, new BigDecimal("4.0"))
        );

        when(embeddingService.search(anyString(), anyString(), anyInt())).thenReturn(qdrantHits);
        when(jdbc.queryForList(contains("SELECT id, google_place_id"), any(Object[].class)))
                .thenReturn(List.of(
                        Map.of("id", 1L, "google_place_id", "dl_01", "opening_hours", "00:00-23:59", "latitude", 11.9404, "longitude", 108.4368),
                        Map.of("id", 10L, "google_place_id", "dl_locked", "opening_hours", "08:00-17:00", "latitude", 11.9410, "longitude", 108.4370)
                ));

        List<CandidatePlace> result = service.retrieveCandidates(
                "Đà Lạt", "thiên nhiên, ẩm thực", Set.of("dl_locked"), 8, 42L);

        assertThat(result).hasSize(8);
        assertThat(result).extracting(CandidatePlace::placeId).doesNotContain("dl_locked");
        assertThat(result).extracting(CandidatePlace::name).doesNotContain("Hoang Van Thu Street", "Điểm đã khóa");
        assertThat(result.stream().filter(CandidatePlace::isRestaurant).count()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void retrieveCandidatesFallsBackToDatabaseAndBundledCatalogWhenQdrantFails() {
        when(embeddingService.search(anyString(), anyString(), anyInt()))
                .thenThrow(new RuntimeException("Qdrant connection refused"));
        when(embeddingService.detectLocation(anyString(), anyString()))
                .thenReturn(new PlaceEmbeddingService.DetectedLocation(List.of("Đà Nẵng"), null, null, "da nang"));

        when(jdbc.queryForList(contains("FROM places"), any(Object[].class)))
                .thenReturn(List.of(
                        Map.ofEntries(
                                Map.entry("google_place_id", "dn_01"),
                                Map.entry("name", "Bãi biển Mỹ Khê"),
                                Map.entry("province", "Đà Nẵng"),
                                Map.entry("place_type", "BEACH"),
                                Map.entry("address", "Sơn Trà, Đà Nẵng"),
                                Map.entry("description", "Biển đẹp"),
                                Map.entry("opening_hours", "05:00-22:00"),
                                Map.entry("latitude", 16.0598),
                                Map.entry("longitude", 108.2456),
                                Map.entry("ticket_price", BigDecimal.ZERO),
                                Map.entry("rating", new BigDecimal("4.8"))),
                        Map.ofEntries(
                                Map.entry("google_place_id", "dn_impostor"),
                                Map.entry("name", "Nhà hàng Hải Hòa"),
                                Map.entry("province", "Hòa Bình"),
                                Map.entry("place_type", "RESTAURANT"),
                                Map.entry("address", "1102 Đê Đà Nẵng, Thành phố Hòa Bình, Hoà Bình"),
                                Map.entry("description", ""),
                                Map.entry("opening_hours", "09:00-21:00"),
                                Map.entry("latitude", 20.813),
                                Map.entry("longitude", 105.338),
                                Map.entry("ticket_price", BigDecimal.ZERO),
                                Map.entry("rating", new BigDecimal("4.2")))
                ));

        List<CandidatePlace> result = service.retrieveCandidates(
                "Đà Nẵng", "biển, hải sản", null, 6, 7L);

        assertThat(result).hasSize(6);
        assertThat(result).extracting(CandidatePlace::placeId)
                .contains("dn_01")
                .doesNotContain("dn_impostor");
        assertThat(result.stream().filter(CandidatePlace::isRestaurant).count()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void retrieveCandidatesUsesDefaultCount20WhenTotalCountIsNonPositive() {
        List<PlaceSearchResult> many = new ArrayList<>();
        for (int i = 1; i <= 18; i++) {
            many.add(new PlaceSearchResult(i, 0.90 - i * 0.01, "Điểm tham quan Huế " + i, "Huế", "HISTORIC_SITE",
                    "Thành phố Huế, Huế", "Di tích", BigDecimal.ZERO, new BigDecimal("4.6")));
        }
        for (int i = 19; i <= 26; i++) {
            many.add(new PlaceSearchResult(i, 0.85, "Quán bún bò Huế " + i, "Huế", "RESTAURANT",
                    "Thành phố Huế, Huế", "Đặc sản", new BigDecimal("50000"), new BigDecimal("4.5")));
        }
        when(embeddingService.search(anyString(), anyString(), anyInt())).thenReturn(many);
        when(jdbc.queryForList(contains("SELECT id, google_place_id"), any(Object[].class))).thenReturn(List.of());

        List<CandidatePlace> defaultSized = service.retrieveCandidates("Huế", "", Set.of(), 0, 99L);

        assertThat(defaultSized).hasSize(PlaceCandidateService.DEFAULT_CANDIDATE_COUNT);
        assertThat(defaultSized.stream().filter(CandidatePlace::isRestaurant).count())
                .isEqualTo(PlaceCandidateService.DEFAULT_RESTAURANT_QUOTA);
    }
}
