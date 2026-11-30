package com.vietmate.ai.service.impl;

import com.vietmate.ai.client.AiModelClient;
import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.ai.service.PlaceCandidateService;
import com.vietmate.ai.service.TripLegs;
import com.vietmate.ai.service.UserPromptConstraints;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ActivityType;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.repository.ActivityRepository;
import com.vietmate.itinerary.repository.FeasibilityCheckRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.repository.PlaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** UC041: AI trip over two destinations (legs, day areas, morning drive, nights). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AiTwoDestinationsTest {

    @Mock TripRepository tripRepository;
    @Mock ActivityRepository activityRepository;
    @Mock FeasibilityCheckRepository checkRepository;
    @Mock PlaceRepository placeRepository;
    @Mock TripPermissionService permissionService;
    @Mock PlaceCandidateService candidateService;
    @Mock AiModelClient aiModelClient;
    @Mock FeasibilityService feasibilityService;
    @Mock JdbcTemplate jdbc;

    private AiItineraryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AiItineraryServiceImpl(tripRepository, activityRepository, checkRepository, placeRepository,
                permissionService, candidateService, aiModelClient, feasibilityService, jdbc);
    }

    private static CandidatePlace sight(String id, String name, String province, double lat, double lng) {
        return new CandidatePlace(id, name, "điểm tham quan", "ATTRACTION", province, name + ", " + province,
                "", "07:00-18:00", lat, lng, BigDecimal.ZERO, new BigDecimal("4.5"));
    }

    private static AiItineraryPlan.PlanDay day(int n, String id, String name) {
        return new AiItineraryPlan.PlanDay(n, "Ngày " + n, List.of(
                new AiItineraryPlan.PlanActivity("MORNING", "08:00", "10:00", id, name, 0L, "Tham quan")));
    }

    @Test
    void twoDestinationsArePlannedLegByLegWithTheMorningDrive() {
        ItineraryForm form = new ItineraryForm();
        form.setDestination("Hà Nội");
        form.setSecondDestination("Ninh Bình");
        form.setSecondDays(1);
        form.setDayCount(3);
        form.setNightCount(2);
        form.setPartySize(2);

        when(candidateService.retrieveCandidates(eq("Hà Nội"), any(), any(), anyInt(), anyLong()))
                .thenReturn(List.of(sight("hn1", "Văn Miếu", "Hà Nội", 21.0277, 105.8355),
                        sight("hn2", "Hồ Hoàn Kiếm", "Hà Nội", 21.0287, 105.8524)));
        when(candidateService.retrieveCandidates(eq("Ninh Bình"), any(), any(), anyInt(), anyLong()))
                .thenReturn(List.of(sight("nb1", "Tràng An", "Ninh Bình", 20.2546, 105.8921)));
        when(aiModelClient.generateItinerary(any(), eq("Hà Nội"), eq(2), anyLong(), any(), any()))
                .thenReturn(new AiItineraryPlan("Hà Nội – Ninh Bình", "Tóm tắt",
                        List.of(day(1, "hn1", "Văn Miếu"), day(2, "hn2", "Hồ Hoàn Kiếm")), null, List.of()));
        when(aiModelClient.generateItinerary(any(), eq("Ninh Bình"), eq(1), anyLong(), any(), any()))
                .thenReturn(new AiItineraryPlan(null, null, List.of(day(1, "nb1", "Tràng An")), null, List.of()));
        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(7L);
            return t;
        });

        service.generateItinerary(1L, form, null);

        ArgumentCaptor<String> request = ArgumentCaptor.forClass(String.class);
        verify(aiModelClient).generateItinerary(request.capture(), eq("Ninh Bình"), eq(1), anyLong(), any(), any());
        assertThat(request.getValue()).contains("chỉ chọn địa điểm ở Ninh Bình").contains("di chuyển từ Hà Nội");

        ArgumentCaptor<Trip> saved = ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(saved.capture());
        Trip trip = saved.getValue();
        assertThat(trip.getDestination()).isEqualTo("Hà Nội – Ninh Bình");
        assertThat(trip.getTitle()).isEqualTo("Khám phá Hà Nội – Ninh Bình");
        assertThat(trip.getDays()).extracting(ItineraryDay::getDestination)
                .containsExactly("Hà Nội", "Hà Nội", "Ninh Bình");

        ItineraryDay day3 = trip.getDays().get(2);
        Activity drive = day3.getActivities().stream()
                .filter(a -> a.getPlaceName().startsWith("Di chuyển")).findFirst().orElseThrow();
        assertThat(drive.getPlaceName()).isEqualTo("Di chuyển Hà Nội → Ninh Bình");
        assertThat(drive.isLocked()).isTrue();
        assertThat(drive.getStartTime()).isEqualTo(LocalTime.of(7, 30));
        // the sight of the day starts after the drive
        Activity trangAn = day3.getActivities().stream()
                .filter(a -> "Tràng An".equals(a.getPlaceName())).findFirst().orElseThrow();
        assertThat(trangAn.getStartTime()).isAfterOrEqualTo(drive.getEndTime());
        // day 2 has a night (in Hà Nội), the last day has none
        assertThat(trip.getDays().get(1).getActivities()).anyMatch(a -> a.getActivityType() == ActivityType.STAY
                || (a.getPlaceName() != null && a.getPlaceName().contains("Khách sạn")));
    }

    @Test
    void legsOfASavedTripFollowTheDayAreas() {
        Trip trip = new Trip();
        trip.setDestination("Hà Nội – Ninh Bình");
        trip.setNightCount((byte) 3);
        String[] areas = {"Hà Nội", "Hà Nội", "Ninh Bình", "Ninh Bình"};
        for (int i = 0; i < areas.length; i++) {
            ItineraryDay d = new ItineraryDay(i + 1, null);
            d.setDestination(areas[i]);
            trip.addDay(d);
        }
        assertThat(AiItineraryServiceImpl.legsOf(trip)).containsExactly(
                new TripLegs.Leg("Hà Nội", 1, 2, 2),
                new TripLegs.Leg("Ninh Bình", 3, 4, 1));
        assertThat(AiItineraryServiceImpl.destOf(trip, 3)).isEqualTo("Ninh Bình");
    }

    @Test
    void laterLegStartsAfterTheDriveUnlessTheUserAskedLater() {
        LocalTime arrival = LocalTime.of(9, 45);
        UserPromptConstraints none = AiItineraryServiceImpl.startingFrom(UserPromptConstraints.NONE, 3, 4, arrival);
        assertThat(none.earliestStartForDay(3, 4, null)).contains(arrival);
        assertThat(none.earliestStartForDay(4, 4, null)).isEmpty();

        UserPromptConstraints late = UserPromptConstraints.parse("mỗi ngày bắt đầu từ 11h");
        assertThat(AiItineraryServiceImpl.startingFrom(late, 3, 4, arrival).earliestStartForDay(3, 4, null))
                .contains(LocalTime.of(11, 0));
    }

    @Test
    void transferCardMovesBreakfastBeforeTheDrive() {
        ItineraryDay d = new ItineraryDay(3, null);
        Activity breakfast = new Activity();
        breakfast.setActivityType(ActivityType.MEAL);
        breakfast.setPlaceName("Ăn sáng");
        breakfast.setStartTime(LocalTime.of(7, 0));
        breakfast.setEndTime(LocalTime.of(7, 45));
        d.addActivity(breakfast);

        AiItineraryServiceImpl.addTransferCard(d, new AiItineraryServiceImpl.Transfer(
                "Hà Nội", "Ninh Bình", LocalTime.of(7, 30), LocalTime.of(9, 30), 120));

        assertThat(breakfast.getStartTime()).isEqualTo(LocalTime.of(6, 45));
        assertThat(breakfast.getEndTime()).isEqualTo(LocalTime.of(7, 30));
        List<Activity> acts = new ArrayList<>(d.getActivities());
        assertThat(acts).extracting(Activity::getPlaceName).contains("Di chuyển Hà Nội → Ninh Bình");
        assertThat(acts.stream().filter(a -> a.getPlaceName().startsWith("Di chuyển")).findFirst().orElseThrow()
                .getReason()).contains("2 giờ");
    }
}
