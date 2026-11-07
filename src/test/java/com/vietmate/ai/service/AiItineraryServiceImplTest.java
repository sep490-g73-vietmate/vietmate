package com.vietmate.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.ai.client.AiModelClient;
import com.vietmate.ai.client.AiServiceException;
import com.vietmate.ai.dto.*;
import com.vietmate.ai.service.impl.AiItineraryServiceImpl;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.entity.*;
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
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for UC041, UC042, UC044, UC045 in AiItineraryServiceImpl.
 */
@ExtendWith(MockitoExtension.class)
class AiItineraryServiceImplTest {

    private static final Long USER_ID = 1L;
    private static final Long TRIP_ID = 10L;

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
        service = new AiItineraryServiceImpl(
                tripRepository, activityRepository, checkRepository, placeRepository,
                permissionService, candidateService, aiModelClient, feasibilityService, jdbc);
    }

    private List<CandidatePlace> sampleCandidates() {
        return List.of(
                new CandidatePlace("dl_01", "Quảng trường Lâm Viên", "điểm tham quan", "ATTRACTION", "Lâm Đồng",
                        "Đà Lạt", "Biểu tượng", "06:00-22:00", 11.9404, 108.4368, BigDecimal.ZERO, new BigDecimal("4.6")),
                new CandidatePlace("dl_02", "Nhà hàng Cơm Niêu", "nhà hàng, quán ăn", "RESTAURANT", "Lâm Đồng",
                        "Đà Lạt", "Cơm ngon", "10:00-21:00", 11.9420, 108.4400, new BigDecimal("150000"), new BigDecimal("4.5"))
        );
    }

    @Test
    void generateItineraryCreatesTripWithAiActivitiesAndRunsFeasibilityCheck() {
        ItineraryForm form = new ItineraryForm();
        form.setTitle("Đà Lạt AI");
        form.setDestination("Đà Lạt");
        form.setStartDate(LocalDate.of(2026, 11, 5));
        form.setEndDate(LocalDate.of(2026, 11, 5));
        form.setPartySize(2);
        form.setBudget(new BigDecimal("2000000"));
        form.setTravelStyle(TripTravelStyle.BALANCED);

        when(candidateService.retrieveCandidates(eq("Đà Lạt"), any(), any(), anyInt(), anyLong()))
                .thenReturn(sampleCandidates());

        AiItineraryPlan plan = new AiItineraryPlan(
                "Đà Lạt AI", "Tóm tắt chuyến đi",
                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                        new AiItineraryPlan.PlanActivity("MORNING", "08:00", "09:30", "dl_01", "Quảng trường Lâm Viên", 0L, "Mở đầu"),
                        new AiItineraryPlan.PlanActivity("AFTERNOON", "12:00", "13:30", "dl_02", "Nhà hàng Cơm Niêu", 300000L, "Ăn trưa")
                ))),
                300000L, List.of()
        );
        when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any())).thenReturn(plan);
        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(TRIP_ID);
            return t;
        });

        Long tripId = service.generateItinerary(USER_ID, form, "Ưu tiên ăn ngon");

        assertThat(tripId).isEqualTo(TRIP_ID);
        ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(captor.capture());
        Trip saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo(TripStatus.DRAFT);
        assertThat(saved.getDays()).hasSize(1);
        assertThat(saved.getDays().get(0).getActivities()).hasSize(2);
        verify(feasibilityService).check(TRIP_ID, USER_ID, FeasibilityTriggerType.AI_GENERATE);
    }

    @Test
    void generateItineraryFallsBackToGroundedPlannerWhenAiModelIsRateLimited() {
        ItineraryForm form = new ItineraryForm();
        form.setDestination("Đà Nẵng");
        form.setStartDate(LocalDate.of(2026, 11, 8));
        form.setEndDate(LocalDate.of(2026, 11, 9));
        form.setPartySize(2);
        form.setBudget(new BigDecimal("4000000"));
        form.setTravelStyle(TripTravelStyle.BALANCED);

        when(candidateService.retrieveCandidates(eq("Đà Nẵng"), any(), any(), anyInt(), anyLong()))
                .thenReturn(sampleCandidates());
        when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any()))
                .thenThrow(new AiServiceException("Gemini HTTP 429 quota exceeded"));
        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(TRIP_ID);
            return t;
        });

        Long tripId = service.generateItinerary(USER_ID, form, "Thích biển và hải sản");

        assertThat(tripId).isEqualTo(TRIP_ID);
        ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(captor.capture());
        Trip saved = captor.getValue();
        assertThat(saved.getTitle()).contains("Đà Nẵng");
        assertThat(saved.getDays()).hasSize(2);
        assertThat(saved.getDays().get(0).getActivities()).isNotEmpty();
        verify(feasibilityService).check(TRIP_ID, USER_ID, FeasibilityTriggerType.AI_GENERATE);
    }

    @Test
    void previewRegenerateThrowsMsg85WhenAllActivitiesInScopeAreLocked() {
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setOwnerId(USER_ID);
        trip.setDestination("Đà Lạt");
        ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 5));
        d1.setId(100L);
        Activity lockedAct = new Activity();
        lockedAct.setId(1L);
        lockedAct.setSequence((short) 1);
        lockedAct.setPlaceName("Bánh mì Phượng");
        lockedAct.setStartTime(LocalTime.of(8, 0));
        lockedAct.setEndTime(LocalTime.of(9, 0));
        lockedAct.setLocked(true);
        d1.addActivity(lockedAct);
        trip.addDay(d1);

        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));

        RegenerateForm form = new RegenerateForm(1, RegenerateScope.MORNING, "Đổi quán");

        assertThatThrownBy(() -> service.previewRegenerate(TRIP_ID, USER_ID, form))
                .isInstanceOf(AiRuleException.class)
                .hasMessageContaining("đã khóa");
    }

    @Test
    void previewAndApplyRegeneratePreservesLockedActivitiesAndUpdatesUnlocked() {
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setOwnerId(USER_ID);
        trip.setDestination("Đà Lạt");
        trip.setPartySize((byte) 2);
        ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 5));
        d1.setId(100L);

        Activity lockedAct = new Activity();
        lockedAct.setId(1L);
        lockedAct.setSequence((short) 1);
        lockedAct.setPlaceName("Quảng trường Lâm Viên");
        lockedAct.setStartTime(LocalTime.of(8, 0));
        lockedAct.setEndTime(LocalTime.of(9, 0));
        lockedAct.setLocked(true);
        d1.addActivity(lockedAct);

        Activity unlockedAct = new Activity();
        unlockedAct.setId(2L);
        unlockedAct.setSequence((short) 2);
        unlockedAct.setPlaceName("Điểm cũ");
        unlockedAct.setStartTime(LocalTime.of(9, 30));
        unlockedAct.setEndTime(LocalTime.of(11, 0));
        unlockedAct.setLocked(false);
        d1.addActivity(unlockedAct);
        trip.addDay(d1);

        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(candidateService.retrieveCandidates(eq("Đà Lạt"), any(), any(), anyInt(), anyLong()))
                .thenReturn(sampleCandidates());

        AiItineraryPlan aiPlan = new AiItineraryPlan(
                "Ngày 1", "Summary",
                List.of(new AiItineraryPlan.PlanDay(1, "Sáng mới", List.of(
                        new AiItineraryPlan.PlanActivity("MORNING", "09:30", "11:00", "dl_02", "Nhà hàng Cơm Niêu", 200000L, "Mới")
                ))),
                200000L, List.of()
        );
        when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any())).thenReturn(aiPlan);

        RegeneratePreview preview = service.previewRegenerate(
                TRIP_ID, USER_ID, new RegenerateForm(1, RegenerateScope.MORNING, "Đổi điểm 2"));

        assertThat(preview.oldActivities()).hasSize(2);
        assertThat(preview.newActivities()).isNotEmpty();

        // Apply preview
        service.applyRegenerate(TRIP_ID, USER_ID, 1, RegenerateScope.MORNING, preview.planJson());
        assertThat(d1.getActivities()).extracting(Activity::getPlaceName)
                .contains("Quảng trường Lâm Viên", "Nhà hàng Cơm Niêu");
        verify(feasibilityService).check(TRIP_ID, USER_ID, FeasibilityTriggerType.AI_REGENERATE);
    }

    @Test
    void applyFixSuggestionKeepsOriginalTimesWhenReplacingPlaceAndRunsRecheck() throws Exception {
        Trip trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setOwnerId(USER_ID);
        trip.setDestination("Đà Lạt");
        ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 5));
        d1.setId(100L);
        Activity act = new Activity();
        act.setId(55L);
        act.setSequence((short) 1);
        act.setPlaceName("Quán đóng cửa");
        act.setStartTime(LocalTime.of(8, 30));
        act.setEndTime(LocalTime.of(9, 45));
        d1.addActivity(act);
        trip.addDay(d1);

        FixSuggestion sug = new FixSuggestion(
                "sug-1", 55L, 1, "Quán đóng cửa", "PLACE_CLOSED", "REPLACE_PLACE",
                "p_tung", "Quán Cà Phê Tùng", "6 Khu Hòa Bình",
                11.943, 108.437, 4.6, 1.2,
                null, null, new BigDecimal("80000"),
                "Đánh giá cao và đang mở cửa");

        FeasibilityCheck check = new FeasibilityCheck();
        check.setId(900L);
        check.setTripId(TRIP_ID);
        check.setScore((byte) 85);
        check.setTriggerType(FeasibilityTriggerType.SUGGESTION);
        check.setIssues("[]");
        check.setFixSuggestions(new ObjectMapper().writeValueAsString(List.of(sug)));

        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(TRIP_ID)).thenReturn(Optional.of(check));

        service.applyFixSuggestion(TRIP_ID, USER_ID, "sug-1");

        // UC044 step 6 / UC045: Replace place while keeping original start/end times
        assertThat(act.getPlaceName()).isEqualTo("Quán Cà Phê Tùng");
        assertThat(act.getStartTime()).isEqualTo(LocalTime.of(8, 30));
        assertThat(act.getEndTime()).isEqualTo(LocalTime.of(9, 45));
        assertThat(act.getEstimatedCost()).isEqualByComparingTo("80000");
        verify(feasibilityService).check(TRIP_ID, USER_ID, FeasibilityTriggerType.APPLY_FIX);
    }
}
