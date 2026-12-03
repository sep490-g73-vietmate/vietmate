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
    void retrieveCandidatesUsesDefaultCountAndPrioritizesSightsOverRestaurants() {
        List<PlaceSearchResult> many = new ArrayList<>();
        for (int i = 1; i <= 25; i++) {
            many.add(new PlaceSearchResult(i, 0.95 - i * 0.01, "Điểm tham quan Huế " + i, "Huế", "HISTORIC_SITE",
                    "Thành phố Huế, Huế", "Di tích", BigDecimal.ZERO, new BigDecimal("4.6")));
        }
        for (int i = 26; i <= 33; i++) {
            many.add(new PlaceSearchResult(i, 0.85, "Quán bún bò Huế " + i, "Huế", "RESTAURANT",
                    "Thành phố Huế, Huế", "Đặc sản", new BigDecimal("50000"), new BigDecimal("4.5")));
        }
        when(embeddingService.search(anyString(), anyString(), anyInt())).thenReturn(many);
        when(jdbc.queryForList(contains("SELECT id, google_place_id"), any(Object[].class))).thenReturn(List.of());

        List<CandidatePlace> defaultSized = service.retrieveCandidates("Huế", "", Set.of(), 0, 99L);

        assertThat(defaultSized).hasSize(PlaceCandidateService.DEFAULT_CANDIDATE_COUNT);
        assertThat(defaultSized.stream().filter(CandidatePlace::isRestaurant).count())
                .isEqualTo(PlaceCandidateService.DEFAULT_RESTAURANT_QUOTA);
        assertThat(defaultSized.stream().filter(c -> !c.isRestaurant()).count()).isGreaterThanOrEqualTo(20);
    }

    @Test
    void retrieveCandidatesExcludesCafesUnlessRequestedAndAvoidsMixingBaViWithMyDucInHanoi() {
        List<PlaceSearchResult> hanoiHits = List.of(
                new PlaceSearchResult(1L, 0.94, "Văn Miếu - Quốc Tử Giám", "Hà Nội", "HISTORIC_SITE",
                        "58 Quốc Tử Giám, Quận Đống Đa, Thành phố Hà Nội", "Di tích", new BigDecimal("70000"), new BigDecimal("4.8")),
                new PlaceSearchResult(2L, 0.93, "Hồ Hoàn Kiếm", "Hà Nội", "NATURE",
                        "Phường Hàng Trống, Quận Hoàn Kiếm, Thành phố Hà Nội", "Hồ trung tâm", BigDecimal.ZERO, new BigDecimal("4.8")),
                new PlaceSearchResult(3L, 0.92, "Tiệm cà phê Túi Mơ To", "Hà Nội", "CAFE",
                        "Quận Hoàn Kiếm, Thành phố Hà Nội", "Quán cà phê", BigDecimal.ZERO, new BigDecimal("4.7")),
                new PlaceSearchResult(4L, 0.91, "Vườn Quốc gia Ba Vì", "Hà Nội", "NATURE",
                        "Xã Tản Lĩnh, Huyện Ba Vì, Thành phố Hà Nội", "Núi rừng", new BigDecimal("60000"), new BigDecimal("4.6")),
                new PlaceSearchResult(5L, 0.90, "Thắng cảnh Hương Sơn", "Hà Nội", "HISTORIC_SITE",
                        "Xã Hương Sơn, Huyện Mỹ Đức, Thành phố Hà Nội", "Chùa Hương", new BigDecimal("120000"), new BigDecimal("4.6")),
                new PlaceSearchResult(6L, 0.89, "Bảo tàng Dân tộc học Việt Nam", "Hà Nội", "MUSEUM",
                        "Đường Nguyễn Văn Huyên, Quận Cầu Giấy, Thành phố Hà Nội", "Bảo tàng", new BigDecimal("40000"), new BigDecimal("4.8")),
                new PlaceSearchResult(7L, 0.88, "Chùa Trấn Quốc", "Hà Nội", "RELIGIOUS_SITE",
                        "Đường Thanh Niên, Quận Tây Hồ, Thành phố Hà Nội", "Chùa cổ", BigDecimal.ZERO, new BigDecimal("4.8")),
                new PlaceSearchResult(8L, 0.87, "Nhà tù Hỏa Lò", "Hà Nội", "HISTORIC_SITE",
                        "1 Hỏa Lò, Quận Hoàn Kiếm, Thành phố Hà Nội", "Di tích", new BigDecimal("50000"), new BigDecimal("4.8")),
                new PlaceSearchResult(9L, 0.86, "Hoàng thành Thăng Long", "Hà Nội", "HISTORIC_SITE",
                        "19C Hoàng Diệu, Quận Ba Đình, Thành phố Hà Nội", "Di sản", new BigDecimal("100000"), new BigDecimal("4.8")),
                new PlaceSearchResult(10L, 0.85, "Phở Gia Truyền Bát Đàn", "Hà Nội", "RESTAURANT",
                        "49 Bát Đàn, Quận Hoàn Kiếm, Thành phố Hà Nội", "Phở", new BigDecimal("60000"), new BigDecimal("4.6")),
                new PlaceSearchResult(11L, 0.84, "Bún chả Hàng Quạt", "Hà Nội", "RESTAURANT",
                        "74 Hàng Quạt, Quận Hoàn Kiếm, Thành phố Hà Nội", "Bún chả", new BigDecimal("60000"), new BigDecimal("4.6"))
        );

        when(embeddingService.search(anyString(), anyString(), anyInt())).thenReturn(hanoiHits);
        when(jdbc.queryForList(contains("SELECT id, google_place_id"), any(Object[].class))).thenReturn(List.of(
                Map.of("id", 1L, "google_place_id", "hn_vm", "opening_hours", "08:00-17:00", "latitude", 21.0281, "longitude", 105.8355),
                Map.of("id", 2L, "google_place_id", "hn_hk", "opening_hours", "00:00-23:59", "latitude", 21.0288, "longitude", 105.8522),
                Map.of("id", 4L, "google_place_id", "hn_bv", "opening_hours", "07:00-17:00", "latitude", 21.0810, "longitude", 105.3620),
                Map.of("id", 5L, "google_place_id", "hn_md", "opening_hours", "06:00-18:00", "latitude", 20.6190, "longitude", 105.7480)
        ));

        List<CandidatePlace> picked = service.retrieveCandidates(
                "Hà Nội", 2, "văn hóa lịch sử", List.of(), null, Set.of(), 8, 1L);

        // Cafe excluded when user did not ask for cafe
        assertThat(picked).extracting(CandidatePlace::name).doesNotContain("Tiệm cà phê Túi Mơ To");
        // Never select BOTH Ba Vì (west) and Mỹ Đức (south) together on a 2-day trip
        boolean hasBaVi = picked.stream().anyMatch(c -> c.name().contains("Ba Vì"));
        boolean hasMyDuc = picked.stream().anyMatch(c -> c.name().contains("Hương Sơn"));
        assertThat(hasBaVi && hasMyDuc).isFalse();
    }

    @Test
    void hueAddressesEndingWithDistrictsLikeHuongThuyAreAccepted() {
        when(placeSearchClient.search(any())).thenReturn(List.of(
                new PlaceSummary("geo_hue_1", "Thiên Nhân",
                        "46 Điện Biên Phủ, Phường Thuận Hoá, Hương Thuỷ",
                        new LatLng(16.453, 107.584), 4.7, 120, "Nhà hàng", true, "OPERATIONAL"),
                new PlaceSummary("geo_hue_2", "Bún Bò Bà Tuyết",
                        "Phường Phú Xuân, Hương Trà",
                        new LatLng(16.469, 107.578), 4.6, 85, "Nhà hàng", true, "OPERATIONAL")
        ));
        when(embeddingService.search(anyString(), anyString(), anyInt())).thenReturn(List.of());

        List<CandidatePlace> mealOptions = service.findNearbyMealOptions(
                "Huế", new LatLng(16.460, 107.580), "LUNCH", Set.of(), 5);

        assertThat(mealOptions).extracting(CandidatePlace::name)
                .contains("Thiên Nhân", "Bún Bò Bà Tuyết");
    }

    @Test
    void retrieveCandidatesExcludesPermanentlyAndTemporarilyClosedPlaces() {
        List<PlaceSearchResult> dnHits = List.of(
                new PlaceSearchResult(1L, 0.95, "Công viên Châu Á", "Đà Nẵng", "PARK",
                        "01 Phan Đăng Lưu, Hòa Cường, Quận Hải Châu, Thành phố Đà Nẵng", "Công viên giải trí",
                        BigDecimal.ZERO, new BigDecimal("4.5")),
                new PlaceSearchResult(2L, 0.94, "Bảo tàng Điêu khắc Chăm", "Đà Nẵng", "MUSEUM",
                        "Số 2 Đường 2 Tháng 9, Quận Hải Châu, Thành phố Đà Nẵng", "Bảo tàng",
                        new BigDecimal("60000"), new BigDecimal("4.6")),
                new PlaceSearchResult(3L, 0.93, "Điểm đang tạm dừng", "Đà Nẵng", "ATTRACTION",
                        "Quận Sơn Trà, Thành phố Đà Nẵng", "Khu tham quan",
                        BigDecimal.ZERO, new BigDecimal("4.2"))
        );
        when(embeddingService.search(anyString(), anyString(), anyInt())).thenReturn(dnHits);
        when(jdbc.queryForList(contains("SELECT id, google_place_id"), any(Object[].class))).thenReturn(List.of(
                Map.of("id", 1L, "google_place_id", "VNT-DEST-955", "opening_hours", "15:00-22:00",
                        "latitude", 16.040, "longitude", 108.226, "business_status", "CLOSED_TEMPORARILY"),
                Map.of("id", 2L, "google_place_id", "dn_cham", "opening_hours", "07:00-17:00",
                        "latitude", 16.060, "longitude", 108.223, "business_status", "OPERATIONAL"),
                Map.of("id", 3L, "google_place_id", "dn_closed_txt", "opening_hours", "Đóng cửa tạm thời",
                        "latitude", 16.080, "longitude", 108.240, "business_status", "OPERATIONAL")
        ));
        when(jdbc.queryForList(contains("WHERE business_status IN"))).thenReturn(List.of(
                Map.of("google_place_id", "VNT-DEST-955")
        ));

        List<CandidatePlace> picked = service.retrieveCandidates("Đà Nẵng", "", Set.of(), 10, 1L);

        assertThat(picked).extracting(CandidatePlace::name)
                .contains("Bảo tàng Điêu khắc Chăm")
                .doesNotContain("Công viên Châu Á", "Điểm đang tạm dừng");
        assertThat(PlaceCandidateService.isClosedStatus("CLOSED_PERMANENTLY")).isTrue();
        assertThat(PlaceCandidateService.isClosedStatus("CLOSED_TEMPORARILY")).isTrue();
        assertThat(PlaceCandidateService.isClosedStatus("OPERATIONAL")).isFalse();
    }

    @Test
    void findNearbyLodgingOptionsExcludesCityHitsAndDuplicatesWithSpacingDifferences() {
        when(placeSearchClient.search(any())).thenReturn(List.of(
                new PlaceSummary("city_dn", "Thành phố Đà Nẵng", "Thành phố Đà Nẵng, Việt Nam",
                        new LatLng(16.0680, 108.2120), null, null, "Nơi lưu trú", null, "OPERATIONAL"),
                new PlaceSummary("dn_plain", "Đà Nẵng", "Thành phố Đà Nẵng, Việt Nam",
                        new LatLng(16.0680, 108.2120), null, null, "Nơi lưu trú", null, "OPERATIONAL"),
                new PlaceSummary("dn_stay_1", "AnhTUẤN",
                        "57 Đường Nguyễn Chí Thanh, Hải Châu, Thành phố Đà Nẵng",
                        new LatLng(16.0710, 108.2190), null, null, "Khách sạn", null, "OPERATIONAL"),
                new PlaceSummary("dn_stay_2", "Anh TUẤN",
                        "55F Đường Thanh Sơn 2, Hải Châu, Thành phố Đà Nẵng",
                        new LatLng(16.0720, 108.2180), null, null, "Khách sạn", null, "OPERATIONAL"),
                new PlaceSummary("dn_stay_3", "Otium hostel danang",
                        "73 Đường Nguyễn Chí Thanh, Hải Châu, Thành phố Đà Nẵng",
                        new LatLng(16.0705, 108.2195), null, null, "Nhà nghỉ / Hostel", null, "OPERATIONAL")
        ));

        List<CandidatePlace> lodgingOptions = service.findNearbyLodgingOptions(
                "Đà Nẵng", new LatLng(16.0680, 108.2150), "Phường Hải Châu", Set.of(), 5);

        assertThat(lodgingOptions).extracting(CandidatePlace::name)
                .containsExactly("AnhTUẤN", "Otium hostel danang")
                .doesNotContain("Thành phố Đà Nẵng", "Đà Nẵng", "Anh TUẤN");
    }
}
