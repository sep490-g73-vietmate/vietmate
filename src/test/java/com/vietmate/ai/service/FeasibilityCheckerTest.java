package com.vietmate.ai.service;

import com.vietmate.ai.AiTestData;
import com.vietmate.ai.dto.FeasibilityIssue.Severity;
import com.vietmate.ai.dto.FeasibilityIssue.Type;
import com.vietmate.ai.dto.FeasibilityReport;
import com.vietmate.ai.dto.ItineraryDraft;
import com.vietmate.ai.dto.ItineraryDraft.DayPlan;
import com.vietmate.ai.dto.Pace;
import com.vietmate.place.client.MapsApiException;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.OpeningPeriod;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.service.PlaceLookupService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import static com.vietmate.ai.AiTestData.act;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FeasibilityCheckerTest {

    @Mock
    private PlaceLookupService places;

    @InjectMocks
    private FeasibilityChecker checker;

    private static PlaceInfo open(String name, double lat, int openHour, int closeHour) {
        List<OpeningPeriod> week = java.util.Arrays.stream(DayOfWeek.values())
                .map(d -> new OpeningPeriod(d, LocalTime.of(openHour, 0), d, LocalTime.of(closeHour, 0))).toList();
        return new PlaceInfo("id-" + name, name, "Đà Lạt", new LatLng(lat, 108.4), "OPERATIONAL", week);
    }

    @Test
    @DisplayName("Without Google Maps a feasible plan scores 100 and says real data was not used")
    void feasibleWithoutMaps() {
        when(places.available()).thenReturn(false);

        FeasibilityReport report = checker.check(AiTestData.request(1, 2_000_000, Pace.SLOW), AiTestData.goodOneDay());

        assertThat(report.score()).isEqualTo(100);
        assertThat(report.feasible()).isTrue();
        assertThat(report.realDataUsed()).isFalse();
        assertThat(report.issues()).extracting(i -> i.type()).containsExactly(Type.CHECK_SKIPPED);
        verify(places, never()).findPlace(anyString(), anyString());
    }

    @Test
    @DisplayName("Overlap, too little travel time and budget overrun are errors")
    void timeAndBudgetErrors() {
        when(places.available()).thenReturn(false);
        ItineraryDraft draft = new ItineraryDraft("x", null, List.of(new DayPlan(1, List.of(
                act("08:00", "09:00", "Quán A", "MEAL", 0, 500_000),
                act("08:30", "10:00", "Hồ Xuân Hương", "SIGHTSEEING", 10, 0),      // overlap
                act("10:10", "11:00", "Thung lũng C", "SIGHTSEEING", 40, 600_000), // needs 40 min, has 10
                act("12:00", "13:00", "Quán B", "MEAL", 20, 300_000)))), List.of());

        FeasibilityReport report = checker.check(AiTestData.request(1, 1_000_000, Pace.SLOW), draft);

        assertThat(report.issues()).extracting(i -> i.type())
                .contains(Type.OVERLAP, Type.TRAVEL_TIME, Type.BUDGET);
        assertThat(report.errors()).isEqualTo(3);
        assertThat(report.score()).isEqualTo(100 - 3 * FeasibilityChecker.ERROR_PENALTY);
        assertThat(report.feasible()).isFalse();
    }

    @Test
    @DisplayName("Too many activities for the pace and a missing meal are warnings")
    void paceAndMealWarnings() {
        when(places.available()).thenReturn(false);
        ItineraryDraft draft = new ItineraryDraft("x", null, List.of(new DayPlan(1, List.of(
                act("08:00", "09:00", "A", "SIGHTSEEING", 0, 0),
                act("09:10", "10:00", "B", "SIGHTSEEING", 5, 0),
                act("10:10", "11:00", "C", "SIGHTSEEING", 5, 0),
                act("11:10", "12:00", "D", "SIGHTSEEING", 5, 0),
                act("12:10", "13:00", "E", "SIGHTSEEING", 5, 0),
                act("13:10", "14:00", "Quán", "MEAL", 5, 0)))), List.of());

        FeasibilityReport report = checker.check(AiTestData.request(1, 1_000_000, Pace.SLOW), draft);

        assertThat(report.issues()).filteredOn(i -> i.severity() == Severity.WARNING).extracting(i -> i.type())
                .contains(Type.TOO_MANY_ACTIVITIES, Type.MISSING_MEAL);
        assertThat(report.feasible()).isTrue();
        assertThat(report.score()).isEqualTo(100 - 2 * FeasibilityChecker.WARNING_PENALTY);
    }

    @Test
    @DisplayName("With Google Maps: real travel time, opening hours, closed and unknown places are checked")
    void realDataChecks() {
        when(places.available()).thenReturn(true);
        when(places.findPlace(eq("Quán A"), anyString())).thenReturn(Optional.of(open("Quán A", 11.94, 6, 22)));
        when(places.findPlace(eq("Hồ Xuân Hương"), anyString())).thenReturn(Optional.of(open("Hồ", 11.95, 10, 17)));
        when(places.findPlace(eq("Quán B"), anyString())).thenReturn(Optional.empty());
        when(places.travelMinutes(any(), any(), eq(TravelMode.DRIVE))).thenReturn(OptionalInt.of(45));
        ItineraryDraft draft = new ItineraryDraft("x", null, List.of(new DayPlan(1, List.of(
                act("08:00", "09:00", "Quán A", "MEAL", 0, 0),
                act("09:15", "11:00", "Hồ Xuân Hương", "SIGHTSEEING", 10, 0), // AI says 10 min, Maps says 45; opens at 10
                act("12:00", "13:00", "Quán B", "MEAL", 20, 0)))), List.of());

        FeasibilityReport report = checker.check(AiTestData.request(1, 1_000_000, Pace.SLOW), draft);

        assertThat(report.realDataUsed()).isTrue();
        assertThat(report.issues()).extracting(i -> i.type())
                .containsExactlyInAnyOrder(Type.OPENING_HOURS, Type.TRAVEL_TIME, Type.PLACE_NOT_FOUND);
        assertThat(report.issues()).filteredOn(i -> i.type() == Type.TRAVEL_TIME)
                .singleElement().satisfies(i -> assertThat(i.message()).contains("45 phút").contains("Google Maps"));
    }

    @Test
    @DisplayName("A place marked closed on Google Maps is an error")
    void closedPlace() {
        when(places.available()).thenReturn(true);
        PlaceInfo closed = new PlaceInfo("id", "Quán A", "", new LatLng(1, 1), "CLOSED_PERMANENTLY", List.of());
        when(places.findPlace(anyString(), anyString())).thenReturn(Optional.of(closed));
        ItineraryDraft draft = new ItineraryDraft("x", null, List.of(new DayPlan(1, List.of(
                act("08:00", "09:00", "Quán A", "MEAL", 0, 0)))), List.of());

        FeasibilityReport report = checker.check(AiTestData.request(1, 1_000_000, Pace.SLOW), draft);

        assertThat(report.issues()).extracting(i -> i.type()).contains(Type.PLACE_CLOSED);
    }

    @Test
    @DisplayName("When Google Maps fails the check falls back to the AI estimates instead of failing")
    void mapsFailureFallsBack() {
        when(places.available()).thenReturn(true);
        when(places.findPlace(anyString(), anyString())).thenThrow(new MapsApiException("quota"));

        FeasibilityReport report = checker.check(AiTestData.request(1, 2_000_000, Pace.SLOW), AiTestData.goodOneDay());

        assertThat(report.realDataUsed()).isFalse();
        assertThat(report.score()).isEqualTo(100);
        verify(places, never()).travelMinutes(any(), any(), any());
    }
}
