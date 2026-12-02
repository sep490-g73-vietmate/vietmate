package com.vietmate.ai.service.impl;

import com.vietmate.ai.client.AiModelClient;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.ai.dto.PlaceChoiceOption;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.ai.service.PlaceCandidateService;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ActivityType;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.repository.ActivityRepository;
import com.vietmate.itinerary.repository.FeasibilityCheckRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.client.TripadvisorTerraClient;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.repository.PlaceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiNearbyTripadvisorEnrichmentTest {

    @Mock TripRepository tripRepository;
    @Mock ActivityRepository activityRepository;
    @Mock FeasibilityCheckRepository checkRepository;
    @Mock PlaceRepository placeRepository;
    @Mock TripPermissionService permissionService;
    @Mock PlaceCandidateService candidateService;
    @Mock AiModelClient aiModelClient;
    @Mock FeasibilityService feasibilityService;
    @Mock JdbcTemplate jdbc;
    @Mock TripadvisorTerraClient tripadvisorClient;

    private AiItineraryServiceImpl buildService() {
        AiItineraryServiceImpl service = new AiItineraryServiceImpl(
                tripRepository, activityRepository, checkRepository, placeRepository,
                permissionService, candidateService, aiModelClient, feasibilityService, jdbc);
        service.setTripadvisorClient(tripadvisorClient);
        return service;
    }

    private Trip buildTripWithPendingLunch(Long tripId, Long mealActivityId) {
        Trip trip = new Trip();
        trip.setId(tripId);
        trip.setDestination("Hà Nội");
        trip.setPartySize((byte) 2);

        ItineraryDay day = new ItineraryDay();
        day.setDayNumber((short) 1);
        day.setDate(LocalDate.of(2026, 6, 1));
        day.setTrip(trip);

        Activity anchor = new Activity();
        anchor.setId(10L);
        anchor.setDay(day);
        anchor.setActivityType(ActivityType.PLACE);
        anchor.setPlaceId("P-ANCHOR");
        anchor.setPlaceName("Hồ Hoàn Kiếm");
        anchor.setAddress("Hoàn Kiếm, Hà Nội");
        anchor.setLatitude(new BigDecimal("21.0285000"));
        anchor.setLongitude(new BigDecimal("105.8542000"));
        anchor.setStartTime(LocalTime.of(9, 0));
        anchor.setEndTime(LocalTime.of(11, 30));

        Activity lunch = new Activity();
        lunch.setId(mealActivityId);
        lunch.setDay(day);
        lunch.setActivityType(ActivityType.MEAL);
        lunch.setPlaceId("PENDING:LUNCH");
        lunch.setPlaceName("Ăn trưa (Chưa chọn quán)");
        lunch.setEstimatedCost(new BigDecimal("300000"));
        lunch.setStartTime(LocalTime.of(12, 0));
        lunch.setEndTime(LocalTime.of(13, 0));

        day.getActivities().add(anchor);
        day.getActivities().add(lunch);
        trip.getDays().add(day);
        return trip;
    }

    @Test
    void enrichesRatingOpeningHoursPriceLevelAndFiltersClosedPlaces() {
        AiItineraryServiceImpl service = buildService();
        Trip trip = buildTripWithPendingLunch(100L, 20L);

        when(tripRepository.findById(100L)).thenReturn(Optional.of(trip));

        CandidatePlace openSpot = new CandidatePlace(
                "GA-1", "Bún Chả Hương Liên", "nhà hàng, quán ăn", "RESTAURANT",
                "Hà Nội", "24 Lê Văn Hưu, Hà Nội", null, null,
                21.0180, 105.8520, null, null);
        CandidatePlace closedSpot = new CandidatePlace(
                "GA-2", "Quán Đã Đóng Cửa", "nhà hàng, quán ăn", "RESTAURANT",
                "Hà Nội", "10 Hàng Bài, Hà Nội", null, null,
                21.0250, 105.8530, null, null);
        CandidatePlace errorFallbackSpot = new CandidatePlace(
                "GA-3", "Phở Gia Truyền", "nhà hàng, quán ăn", "RESTAURANT",
                "Hà Nội", "49 Bát Đàn, Hà Nội", null, "06:00-10:00",
                21.0330, 105.8470, null, new BigDecimal("4.5"));

        when(candidateService.findNearbyMealOptions(anyString(), any(LatLng.class), anyString(), anySet(), anyInt()))
                .thenReturn(List.of(openSpot, closedSpot, errorFallbackSpot));

        when(tripadvisorClient.isEnrichPlacesEnabled()).thenReturn(true);
        when(tripadvisorClient.lookupBestMatch("Bún Chả Hương Liên", "Hà Nội")).thenReturn(Optional.of(
                new TripadvisorTerraClient.TerraPlaceDetail(
                        7903373L, "Bún Chả Hương Liên", "24 Lê Văn Hưu, Hà Nội",
                        new LatLng(21.0180, 105.8520), "OPERATIONAL", List.of(),
                        "08:00–20:30", 4.1, 1003, "$", null, "https://tripadvisor.com/7903373")));
        when(tripadvisorClient.lookupBestMatch("Quán Đã Đóng Cửa", "Hà Nội")).thenReturn(Optional.of(
                new TripadvisorTerraClient.TerraPlaceDetail(
                        9999999L, "Quán Đã Đóng Cửa", "10 Hàng Bài, Hà Nội",
                        new LatLng(21.0250, 105.8530), "CLOSED_PERMANENTLY", List.of(),
                        null, 3.8, 40, "$", null, null)));
        when(tripadvisorClient.lookupBestMatch("Phở Gia Truyền", "Hà Nội"))
                .thenThrow(new RuntimeException("Simulated network timeout"));

        List<PlaceChoiceOption> options = service.listPlaceOptionsForActivity(100L, 20L, 1L);

        assertThat(options).extracting(PlaceChoiceOption::placeId)
                .containsExactlyInAnyOrder("GA-1", "GA-3")
                .doesNotContain("GA-2");

        PlaceChoiceOption bunCha = options.stream()
                .filter(o -> "GA-1".equals(o.placeId()))
                .findFirst()
                .orElseThrow();
        assertThat(bunCha.ratingLabel()).isEqualTo("4.1 ★ (1003 đánh giá)");
        assertThat(bunCha.openHours()).isEqualTo("08:00–20:30");
        assertThat(bunCha.highlights())
                .contains("Đánh giá 4.1 ★ (1003 đánh giá)")
                .contains("Giờ mở cửa: 08:00–20:30")
                .contains("Mức giá tham khảo: $");

        PlaceChoiceOption pho = options.stream()
                .filter(o -> "GA-3".equals(o.placeId()))
                .findFirst()
                .orElseThrow();
        assertThat(pho.ratingLabel()).isEqualTo("4.5 ★");
        assertThat(pho.openHours()).isEqualTo("06:00-10:00");
    }
}
