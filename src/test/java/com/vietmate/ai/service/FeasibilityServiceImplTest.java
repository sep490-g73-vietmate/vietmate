package com.vietmate.ai.service;

import com.vietmate.ai.dto.FeasibilityIssue;
import com.vietmate.ai.dto.FeasibilityReportView;
import com.vietmate.ai.dto.FeasibilityResult;
import com.vietmate.ai.service.impl.FeasibilityServiceImpl;
import com.vietmate.itinerary.entity.*;
import com.vietmate.itinerary.repository.FeasibilityCheckRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.client.MapsApiException;
import com.vietmate.place.client.PlacesClient;
import com.vietmate.place.client.RoutesClient;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.OpeningPeriod;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.repository.PlaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for UC043 & GBR-01 (FeasibilityServiceImpl).
 */
@ExtendWith(MockitoExtension.class)
class FeasibilityServiceImplTest {

    private static final Long TRIP_ID = 10L;
    private static final Long USER_ID = 1L;

    @Mock TripRepository tripRepository;
    @Mock FeasibilityCheckRepository checkRepository;
    @Mock PlaceRepository placeRepository;
    @Mock PlacesClient placesClient;
    @Mock RoutesClient routesClient;
    @Mock TripPermissionService permissionService;

    private FeasibilityServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new FeasibilityServiceImpl(
                tripRepository, checkRepository, placeRepository,
                placesClient, routesClient, permissionService);
        lenient().when(checkRepository.save(any(FeasibilityCheck.class))).thenAnswer(inv -> {
            FeasibilityCheck c = inv.getArgument(0);
            c.setId(500L);
            return c;
        });
    }

    @Test
    void ownStopOutsideTheDestinationKeepsItsPoint() { // DEF-112
        Trip trip = createBaseTrip();
        Activity station = addActivity(trip.getDays().get(0), 1L, 1, "Bến xe Mỹ Đình",
                LocalTime.of(20, 0), LocalTime.of(21, 0), 21.0284, 105.7782, 0L, ActivityType.CUSTOM, null);
        station.setPlaceId(null);
        station.setAddress("Bến xe Mỹ Đình, Hà Nội");

        service.evaluate(trip);

        assertThat(station.getLatitude()).isEqualByComparingTo("21.0284");
        assertThat(station.getLongitude()).isEqualByComparingTo("105.7782");
    }

    private Trip createBaseTrip() {
        Trip t = new Trip();
        t.setId(TRIP_ID);
        t.setOwnerId(USER_ID);
        t.setTitle("Đà Lạt 1 ngày");
        t.setDestination("Đà Lạt");
        t.setStartDate(LocalDate.of(2026, 11, 2)); // Monday
        t.setEndDate(LocalDate.of(2026, 11, 2));
        t.setPartySize((byte) 2);
        t.setBudget(new BigDecimal("2000000"));
        t.setTravelStyle(TripTravelStyle.BALANCED);

        ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 2));
        d1.setId(100L);
        t.addDay(d1);
        return t;
    }

    private Activity addActivity(ItineraryDay day, long id, int order, String name,
                                 LocalTime start, LocalTime end, double lat, double lng,
                                 long cost, ActivityType type, String placeId) {
        Activity a = new Activity();
        a.setId(id);
        a.setSequence((short) order);
        a.setPlaceName(name);
        a.setStartTime(start);
        a.setEndTime(end);
        a.setLatitude(BigDecimal.valueOf(lat));
        a.setLongitude(BigDecimal.valueOf(lng));
        a.setEstimatedCost(BigDecimal.valueOf(cost));
        a.setActivityType(type);
        a.setPlaceId(placeId);
        day.addActivity(a);
        return a;
    }

    @Test
    void checkReturnsScore100WhenItineraryHasNoIssues() {
        Trip t = createBaseTrip();
        ItineraryDay d1 = t.getDays().get(0);
        addActivity(d1, 1L, 0, "Phở sáng Đà Lạt", LocalTime.of(7, 30), LocalTime.of(8, 30), 11.940, 108.436, 100000, ActivityType.PLACE, "p1");
        addActivity(d1, 2L, 1, "Quảng trường Lâm Viên", LocalTime.of(9, 0), LocalTime.of(10, 30), 11.941, 108.437, 0, ActivityType.PLACE, "p2");
        addActivity(d1, 3L, 2, "Nhà hàng Cơm Niêu", LocalTime.of(12, 0), LocalTime.of(13, 30), 11.942, 108.438, 300000, ActivityType.PLACE, "p3");

        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(t));
        when(routesClient.travelMinutes(any(LatLng.class), any(LatLng.class), any(TravelMode.class)))
                .thenReturn(OptionalInt.of(10));

        FeasibilityReportView report = service.check(TRIP_ID, USER_ID, FeasibilityTriggerType.RECHECK);

        assertThat(report.score()).isEqualTo(100);
        assertThat(report.errorCount()).isZero();
        assertThat(report.warningCount()).isZero();
        assertThat(report.issues()).isEmpty();
        verify(checkRepository).save(any(FeasibilityCheck.class));
    }

    @Test
    void checkDetectsTimeOverlapAndTravelTimeAndOverBudget() {
        Trip t = createBaseTrip();
        t.setBudget(new BigDecimal("500000"));
        ItineraryDay d1 = t.getDays().get(0);

        // Activity 1 and 2 overlap in time (09:00-10:30 vs 10:00-11:00)
        addActivity(d1, 1L, 0, "Nhà hàng ăn sáng", LocalTime.of(9, 0), LocalTime.of(10, 30), 11.940, 108.436, 300000, ActivityType.PLACE, "p1");
        addActivity(d1, 2L, 1, "Nhà hàng ăn trưa", LocalTime.of(10, 0), LocalTime.of(11, 0), 11.941, 108.437, 400000, ActivityType.PLACE, "p2");
        // Activity 2 and 3 have 15 min gap (11:00 -> 11:15), but travel takes 40 min
        addActivity(d1, 3L, 2, "Đồi chè Cầu Đất", LocalTime.of(11, 15), LocalTime.of(13, 0), 11.830, 108.550, 100000, ActivityType.PLACE, "p3");

        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(t));
        when(routesClient.travelMinutes(any(LatLng.class), any(LatLng.class), any(TravelMode.class)))
                .thenReturn(OptionalInt.of(40));

        FeasibilityReportView report = service.check(TRIP_ID, USER_ID, FeasibilityTriggerType.MANUAL_EDIT);

        assertThat(report.issues())
                .extracting(FeasibilityIssue::code)
                .contains("TIME_OVERLAP", "TRAVEL_TIME", "OVER_BUDGET");
        // 3 errors * 15 = 45 deducted -> score = 55
        assertThat(report.errorCount()).isGreaterThanOrEqualTo(3);
        assertThat(report.score()).isLessThanOrEqualTo(55);
    }

    @Test
    void checkDetectsClosedPlaceAndOutsideOpeningHours() {
        Trip t = createBaseTrip();
        ItineraryDay d1 = t.getDays().get(0); // Monday

        addActivity(d1, 1L, 0, "Bảo tàng đóng cửa", LocalTime.of(8, 0), LocalTime.of(9, 30), 11.94, 108.44, 50000, ActivityType.PLACE, "closed_id");
        addActivity(d1, 2L, 1, "Quán ăn mở muộn", LocalTime.of(10, 0), LocalTime.of(11, 0), 11.941, 108.441, 100000, ActivityType.PLACE, "late_id");
        addActivity(d1, 3L, 2, "Nhà hàng tối", LocalTime.of(18, 0), LocalTime.of(19, 30), 11.942, 108.442, 150000, ActivityType.PLACE, "dinner_id");

        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(t));
        when(routesClient.travelMinutes(any(), any(), any())).thenReturn(OptionalInt.of(10));

        PlaceInfo closedPlace = new PlaceInfo(
                "closed_id", "Bảo tàng đóng cửa", "Đà Lạt", new LatLng(11.94, 108.44),
                "CLOSED_PERMANENTLY", List.of());
        PlaceInfo latePlace = new PlaceInfo(
                "late_id", "Quán ăn mở muộn", "Đà Lạt", new LatLng(11.941, 108.441),
                "OPERATIONAL",
                List.of(new OpeningPeriod(DayOfWeek.MONDAY, LocalTime.of(11, 30), DayOfWeek.MONDAY, LocalTime.of(21, 0))));

        when(placesClient.searchPlace(eq("Bảo tàng đóng cửa"), any())).thenReturn(Optional.of(closedPlace));
        when(placesClient.searchPlace(eq("Quán ăn mở muộn"), any())).thenReturn(Optional.of(latePlace));

        FeasibilityReportView report = service.check(TRIP_ID, USER_ID, FeasibilityTriggerType.RECHECK);

        assertThat(report.issues())
                .extracting(FeasibilityIssue::code)
                .contains("PLACE_CLOSED", "OPENING_HOURS");
    }

    @Test
    void checkDetectsWarningsForCustomPlaceMissingMealsPaceDensityAndMapsFailure() {
        Trip t = createBaseTrip();
        t.setTravelStyle(TripTravelStyle.RELAXED); // Max 4 sightseeing activities/day
        ItineraryDay d1 = t.getDays().get(0);

        // 5 sightseeing activities (no meals), 1 custom without coordinates, and PlacesClient throws MapsApiException
        Activity custom = addActivity(d1, 1L, 0, "Điểm tự thêm", LocalTime.of(7, 0), LocalTime.of(8, 0), 0, 0, 0, ActivityType.CUSTOM, null);
        custom.setLatitude(null);
        custom.setLongitude(null);

        addActivity(d1, 2L, 1, "Điểm tham quan 1", LocalTime.of(8, 30), LocalTime.of(9, 30), 11.940, 108.436, 50000, ActivityType.PLACE, "p1");
        addActivity(d1, 3L, 2, "Điểm tham quan 2", LocalTime.of(10, 0), LocalTime.of(11, 0), 11.941, 108.437, 50000, ActivityType.PLACE, "p2");
        addActivity(d1, 4L, 3, "Điểm tham quan 3", LocalTime.of(13, 30), LocalTime.of(14, 30), 11.942, 108.438, 50000, ActivityType.PLACE, "p3");
        addActivity(d1, 5L, 4, "Điểm tham quan 4", LocalTime.of(15, 0), LocalTime.of(16, 0), 11.943, 108.439, 50000, ActivityType.PLACE, "p4");
        addActivity(d1, 6L, 5, "Điểm tham quan 5", LocalTime.of(16, 30), LocalTime.of(17, 30), 11.944, 108.440, 50000, ActivityType.PLACE, "p5");

        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(t));
        when(placesClient.searchPlace(any(), any())).thenThrow(new MapsApiException("Timeout"));
        when(routesClient.travelMinutes(any(), any(), any())).thenReturn(OptionalInt.of(10));

        FeasibilityReportView report = service.check(TRIP_ID, USER_ID, FeasibilityTriggerType.RECHECK);

        assertThat(report.issues())
                .extracting(FeasibilityIssue::code)
                .contains("CUSTOM_PLACE", "PACE_DENSITY", "MISSING_MEALS", "MAPS_UNAVAILABLE");
        // MSG72 is a note on each activity the map service could not check, not a warning (no points)
        assertThat(report.issues()).filteredOn(i -> "MAPS_UNAVAILABLE".equals(i.rule()))
                .hasSize(5).allMatch(i -> "INFO".equals(i.level()) && i.activityId() != null);
        assertThat(report.warningCount()).isEqualTo(3);
        assertThat(report.score()).isEqualTo(85);
        assertThat(report.checkedWithMaps()).isFalse();
    }

    @Test
    void routeServiceDownSkipsTravelTimeButStillChecksOverlapAndBudget() {
        Trip t = createBaseTrip();
        t.setBudget(new BigDecimal("100000"));
        ItineraryDay d1 = t.getDays().get(0);
        addActivity(d1, 1L, 0, "Nhà hàng ăn sáng", LocalTime.of(7, 0), LocalTime.of(8, 0), 11.940, 108.436, 100000, ActivityType.PLACE, "p1");
        addActivity(d1, 2L, 1, "Hồ Tuyền Lâm", LocalTime.of(8, 5), LocalTime.of(9, 0), 11.900, 108.420, 50000, ActivityType.PLACE, "p2");
        addActivity(d1, 3L, 2, "Nhà hàng trưa", LocalTime.of(8, 30), LocalTime.of(10, 0), 11.941, 108.437, 50000, ActivityType.PLACE, "p3");
        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(t));
        when(placeRepository.findByGooglePlaceId(any())).thenReturn(Optional.empty());
        when(placesClient.searchPlace(any(), any())).thenReturn(Optional.empty());
        when(routesClient.travelMinutes(any(), any(), any())).thenThrow(new MapsApiException("Geoapify down"));

        FeasibilityReportView report = service.check(TRIP_ID, USER_ID, FeasibilityTriggerType.MANUAL_EDIT);

        assertThat(report.issues()).extracting(FeasibilityIssue::code)
                .contains("TIME_OVERLAP", "OVER_BUDGET", "MAPS_UNAVAILABLE")
                .doesNotContain("TRAVEL_TIME");
        assertThat(report.issues()).filteredOn(i -> "MAPS_UNAVAILABLE".equals(i.rule()))
                .extracting(FeasibilityIssue::activityId).containsExactly(2L);
        assertThat(report.checkedWithMaps()).isFalse();
        assertThat(report.summaryMessage()).isEqualTo(String.format(FeasibilityRules.MSG70_HAS_ISSUES, 2, 0));
    }

    @Test
    void mapServiceFailingInTwoChecksInARowShowsMsg73() {
        Trip t = createBaseTrip();
        ItineraryDay d1 = t.getDays().get(0);
        addActivity(d1, 1L, 0, "Bảo tàng Lâm Đồng", LocalTime.of(8, 0), LocalTime.of(9, 0), 11.94, 108.44, 0, ActivityType.PLACE, "p1");
        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(t));
        when(placesClient.searchPlace(any(), any())).thenThrow(new MapsApiException("Timeout"));
        FeasibilityCheck earlierFailure = new FeasibilityCheck();
        earlierFailure.setCheckedWithMaps(false);
        when(checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(TRIP_ID)).thenReturn(Optional.of(earlierFailure));

        assertThat(service.check(TRIP_ID, USER_ID, FeasibilityTriggerType.RECHECK).summaryMessage())
                .isEqualTo(FeasibilityRules.MSG73_MAPS_DOWN);

        FeasibilityCheck earlierOk = new FeasibilityCheck();
        earlierOk.setCheckedWithMaps(true);
        when(checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(TRIP_ID)).thenReturn(Optional.of(earlierOk));
        assertThat(service.check(TRIP_ID, USER_ID, FeasibilityTriggerType.RECHECK).summaryMessage())
                .isNotEqualTo(FeasibilityRules.MSG73_MAPS_DOWN);
    }

    @Test
    void evaluateRunsTheRulesOnADraftWithoutSaving() {
        Trip draft = createBaseTrip();
        ItineraryDay d1 = draft.getDays().get(0);
        addActivity(d1, 1L, 0, "Phở sáng", LocalTime.of(7, 0), LocalTime.of(8, 0), 11.940, 108.436, 50000, ActivityType.PLACE, "p1");
        addActivity(d1, 2L, 1, "Cơm trưa", LocalTime.of(7, 30), LocalTime.of(9, 0), 11.941, 108.437, 50000, ActivityType.PLACE, "p2");

        FeasibilityResult result = service.evaluate(draft);

        assertThat(result.passes()).isFalse();
        assertThat(result.issues()).extracting(FeasibilityIssue::code).containsExactly("TIME_OVERLAP");
        assertThat(result.score()).isEqualTo(85);
        verifyNoInteractions(checkRepository, tripRepository, permissionService);
    }
}
