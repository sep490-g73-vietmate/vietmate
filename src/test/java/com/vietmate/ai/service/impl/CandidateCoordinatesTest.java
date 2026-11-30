package com.vietmate.ai.service.impl;

import com.vietmate.ai.client.AiModelClient;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.ai.service.FeasibilityRules;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.ai.service.PlaceCandidateService;
import com.vietmate.itinerary.repository.ActivityRepository;
import com.vietmate.itinerary.repository.FeasibilityCheckRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.client.PlacesClient;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.repository.PlaceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Sights get map points before planning; generic meal cards never count as a repeated place. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CandidateCoordinatesTest {

    @Mock TripRepository tripRepository;
    @Mock ActivityRepository activityRepository;
    @Mock FeasibilityCheckRepository checkRepository;
    @Mock PlaceRepository placeRepository;
    @Mock TripPermissionService permissionService;
    @Mock PlaceCandidateService candidateService;
    @Mock AiModelClient aiModelClient;
    @Mock FeasibilityService feasibilityService;
    @Mock JdbcTemplate jdbc;
    @Mock PlacesClient placesClient;

    private static CandidatePlace place(String id, String name, String type, Double lat, Double lng) {
        return new CandidatePlace(id, name, "x", type, "Lâm Đồng", name + ", Đà Lạt", "", null, lat, lng,
                BigDecimal.ZERO, null);
    }

    @Test
    void sightsWithoutCoordinatesAreLookedUpRestaurantsAreNot() {
        AiItineraryServiceImpl service = new AiItineraryServiceImpl(tripRepository, activityRepository,
                checkRepository, placeRepository, permissionService, candidateService, aiModelClient,
                feasibilityService, jdbc);
        service.setPlacesClient(placesClient);
        when(placeRepository.findByGooglePlaceId(anyString())).thenReturn(Optional.empty());
        when(placesClient.searchPlace(eq("Thác Prenn"), any())).thenReturn(Optional.of(
                new PlaceInfo("g1", "Thác Prenn", "Đà Lạt", new LatLng(11.8765, 108.4701), "OPERATIONAL", List.of())));
        when(placesClient.searchPlace(eq("Thác Prenn, Đà Lạt"), any())).thenReturn(Optional.empty());

        List<CandidatePlace> out = service.withCoordinates(List.of(
                place("p1", "Thác Prenn", "NATURE", null, null),
                place("p2", "Hồ Xuân Hương", "NATURE", 11.942, 108.441),
                place("r1", "Nhà hàng A", "RESTAURANT", null, null)), "Đà Lạt");

        assertThat(out.get(0).latitude()).isEqualTo(11.8765);
        assertThat(out.get(1).latitude()).isEqualTo(11.942);
        assertThat(out.get(2).latitude()).isNull();
        verify(placesClient, never()).searchPlace(eq("Nhà hàng A"), any());
        verify(placesClient, never()).searchPlace(eq("Hồ Xuân Hương"), any());
    }

    @Test
    void genericMealCardsAreNotARepeatedPlace() {
        List<FeasibilityRules.Day> days = new java.util.ArrayList<>();
        for (int d = 1; d <= 3; d++) {
            days.add(new FeasibilityRules.Day(d, null, List.of(new FeasibilityRules.Stop(
                    (long) d, "Ăn trưa (Chưa chọn nhà hàng)", LocalTime.of(12, 0), LocalTime.of(13, 0),
                    BigDecimal.ZERO, FeasibilityRules.StopKind.MEAL, false, false, true, List.of(), null,
                    null, true))));
        }
        var result = FeasibilityRules.evaluate(new FeasibilityRules.Plan(null, null, days));
        assertThat(result.issues()).noneMatch(i -> "REPEATED_PLACE".equals(i.rule()));
    }
}
