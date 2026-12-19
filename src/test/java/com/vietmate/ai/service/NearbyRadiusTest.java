package com.vietmate.ai.service;

import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.ai.service.impl.AiItineraryServiceImplAccess;
import com.vietmate.place.dto.LatLng;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** "Gợi ý quán gần đây": only real places with coordinates, inside the radius, nearest first, at most 5. */
class NearbyRadiusTest {

    private static final LatLng HO_XUAN_HUONG = new LatLng(11.9420, 108.4380);

    private static CandidatePlace place(String id, double lat, double lng) {
        return new CandidatePlace(id, "Quán " + id, "nhà hàng, quán ăn", "RESTAURANT", "Lâm Đồng", "Đà Lạt",
                null, null, lat, lng, null, null);
    }

    @Test
    void keepsPlacesInsideTwoKilometresAndDropsPlacesWithoutCoordinates() {
        List<CandidatePlace> found = List.of(
                place("far", 11.99, 108.44),             // ~5.3 km
                place("a", 11.9430, 108.4390),           // ~0.15 km
                place("b", 11.9450, 108.4400),
                place("c", 11.9460, 108.4420),
                new CandidatePlace("noloc", "Quán không vị trí", "", "RESTAURANT", "Lâm Đồng", "Đà Lạt",
                        null, null, null, null, null, null));

        List<CandidatePlace> near = AiItineraryServiceImplAccess.withinRadius(found, HO_XUAN_HUONG, 2.0, 5.0);

        assertThat(near).extracting(CandidatePlace::placeId).containsExactly("a", "b", "c");
    }

    @Test
    void widensTheRadiusWhenFewerThanThreeAreClose() {
        List<CandidatePlace> found = List.of(place("a", 11.9430, 108.4390), place("mid", 11.9700, 108.4400));

        List<CandidatePlace> near = AiItineraryServiceImplAccess.withinRadius(found, HO_XUAN_HUONG, 2.0, 5.0);

        assertThat(near).extracting(CandidatePlace::placeId).containsExactly("a", "mid");
    }

    @Test
    void neverMoreThanFive() {
        List<CandidatePlace> found = List.of(place("1", 11.9421, 108.4381), place("2", 11.9422, 108.4382),
                place("3", 11.9423, 108.4383), place("4", 11.9424, 108.4384), place("5", 11.9425, 108.4385),
                place("6", 11.9426, 108.4386));

        assertThat(AiItineraryServiceImplAccess.withinRadius(found, HO_XUAN_HUONG, 2.0, 5.0)).hasSize(5);
    }

    @Test
    void excludesCityEntriesAndDeduplicatesSpacingVariants() {
        List<CandidatePlace> found = List.of(
                new CandidatePlace("city_dn", "Thành phố Đà Nẵng", "Khách sạn / chỗ nghỉ", "HOTEL", "Đà Nẵng",
                        "Thành phố Đà Nẵng, Việt Nam", null, null, 11.9421, 108.4381, null, null),
                new CandidatePlace("stay_1", "AnhTUẤN", "Khách sạn / chỗ nghỉ", "HOTEL", "Đà Nẵng",
                        "57 Nguyễn Chí Thanh, Đà Nẵng", null, null, 11.9430, 108.4390, null, null),
                new CandidatePlace("stay_2", "Anh TUẤN", "Khách sạn / chỗ nghỉ", "HOTEL", "Đà Nẵng",
                        "55F Đường Thanh Sơn 2, Đà Nẵng", null, null, 11.9435, 108.4395, null, null),
                new CandidatePlace("stay_3", "Otium hostel danang", "Khách sạn / chỗ nghỉ", "HOTEL", "Đà Nẵng",
                        "73 Nguyễn Chí Thanh, Đà Nẵng", null, null, 11.9440, 108.4400, null, null));

        List<CandidatePlace> near = AiItineraryServiceImplAccess.withinRadius(found, HO_XUAN_HUONG, 2.0, 5.0);

        assertThat(near).extracting(CandidatePlace::placeId).containsExactly("stay_1", "stay_3");
    }
}
