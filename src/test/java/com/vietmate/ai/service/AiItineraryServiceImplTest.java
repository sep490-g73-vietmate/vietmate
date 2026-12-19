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

        @Mock
        TripRepository tripRepository;
        @Mock
        ActivityRepository activityRepository;
        @Mock
        FeasibilityCheckRepository checkRepository;
        @Mock
        PlaceRepository placeRepository;
        @Mock
        TripPermissionService permissionService;
        @Mock
        PlaceCandidateService candidateService;
        @Mock
        AiModelClient aiModelClient;
        @Mock
        FeasibilityService feasibilityService;
        @Mock
        JdbcTemplate jdbc;

        private AiItineraryServiceImpl service;

        @BeforeEach
        void setUp() {
                service = new AiItineraryServiceImpl(
                                tripRepository, activityRepository, checkRepository, placeRepository,
                                permissionService, candidateService, aiModelClient, feasibilityService, jdbc);
        }

        private List<CandidatePlace> sampleCandidates() {
                return List.of(
                                new CandidatePlace("dl_01", "Quảng trường Lâm Viên", "điểm tham quan", "ATTRACTION",
                                                "Lâm Đồng",
                                                "Đà Lạt", "Biểu tượng", "06:00-22:00", 11.9404, 108.4368,
                                                BigDecimal.ZERO, new BigDecimal("4.6")),
                                new CandidatePlace("dl_02", "Nhà hàng Cơm Niêu", "nhà hàng, quán ăn", "RESTAURANT",
                                                "Lâm Đồng",
                                                "Đà Lạt", "Cơm ngon", "10:00-21:00", 11.9420, 108.4400,
                                                new BigDecimal("150000"), new BigDecimal("4.5")),
                                new CandidatePlace("dl_03", "Vườn hoa Thành phố", "công viên", "PARK",
                                                "Lâm Đồng",
                                                "Phường 8, Đà Lạt", "Vườn hoa lớn", "07:00-18:00", 11.9488, 108.4480,
                                                new BigDecimal("100000"), new BigDecimal("4.5")));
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
                                                new AiItineraryPlan.PlanActivity("MORNING", "08:00", "09:30", "dl_01",
                                                                "Quảng trường Lâm Viên", 0L, "Mở đầu"),
                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "12:00", "13:30", "dl_02",
                                                                "Nhà hàng Cơm Niêu", 300000L, "Ăn trưa")))),
                                300000L, List.of());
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
                // Sightseeing stop + fixed-time unselected lunch slot (12:00 - 13:00)
                List<Activity> day1Acts = saved.getDays().get(0).getActivities();
                assertThat(day1Acts).extracting(Activity::getPlaceName)
                                .contains("Quảng trường Lâm Viên", "Ăn trưa (Chưa chọn nhà hàng)");
                Activity lunchSlot = day1Acts.stream()
                                .filter(a -> "PENDING_MEAL_LUNCH".equals(a.getPlaceId()))
                                .findFirst()
                                .orElseThrow();
                assertThat(lunchSlot.getStartTime()).isEqualTo(LocalTime.of(12, 0));
                assertThat(lunchSlot.getEndTime()).isEqualTo(LocalTime.of(13, 0));
                verify(feasibilityService).check(TRIP_ID, USER_ID, FeasibilityTriggerType.AI_GENERATE);
        }

        @Test
        void generateItineraryWithoutStartDateKeepsUndatedDaysAndRejectsTooLongTrips() {
                // DR-08: only the number of days is required; the dates are fixed when the trip
                // is published (UC046)
                ItineraryForm form = new ItineraryForm();
                form.setDestination("Đà Nẵng");
                form.setDayCount(2);
                form.setNightCount(1);
                form.setPartySize(2);
                form.setTravelStyle(TripTravelStyle.BALANCED);

                when(candidateService.retrieveCandidates(eq("Đà Nẵng"), any(), any(), anyInt(), anyLong()))
                                .thenReturn(sampleCandidates());
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any()))
                                .thenThrow(new AiServiceException("timeout"));
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                service.generateItinerary(USER_ID, form, null);

                ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
                verify(tripRepository).save(captor.capture());
                Trip saved = captor.getValue();
                assertThat(saved.getStartDate()).isNull();
                assertThat(saved.getEndDate()).isNull();
                assertThat(saved.getDayCount()).isEqualTo((byte) 2);
                assertThat(saved.getNightCount()).isEqualTo((byte) 1);
                assertThat(saved.getDays()).hasSize(2).allSatisfy(d -> assertThat(d.getDate()).isNull());

                ItineraryForm tooLong = new ItineraryForm();
                tooLong.setDestination("Đà Nẵng");
                tooLong.setDayCount(11);
                tooLong.setPartySize(2);
                assertThatThrownBy(() -> service.generateItinerary(USER_ID, tooLong, null))
                                .isInstanceOf(AiRuleException.class)
                                .hasMessage("Tạo bằng AI hỗ trợ chuyến từ 1 đến 10 ngày.");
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
                                                new AiItineraryPlan.PlanActivity("MORNING", "09:30", "11:00", "dl_03",
                                                                "Vườn hoa Thành phố", 100000L, "Mới")))),
                                100000L, List.of());
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any()))
                                .thenReturn(aiPlan);

                RegeneratePreview preview = service.previewRegenerate(
                                TRIP_ID, USER_ID, new RegenerateForm(1, RegenerateScope.MORNING, "Đổi điểm 2"));

                assertThat(preview.oldActivities()).hasSize(2);
                assertThat(preview.newActivities()).isNotEmpty();

                // Apply preview
                service.applyRegenerate(TRIP_ID, USER_ID, 1, RegenerateScope.MORNING, preview.planJson());
                assertThat(d1.getActivities()).extracting(Activity::getPlaceName)
                                .contains("Quảng trường Lâm Viên", "Vườn hoa Thành phố")
                                .doesNotContain("Điểm cũ");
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

        @Test
        void generateItineraryShiftsShortGapsToSatisfyMountainTravelMinutesAndThrowsOnTimeout() {
                com.vietmate.place.client.RoutesClient routesClient = mock(
                                com.vietmate.place.client.RoutesClient.class);
                service.setRoutesClient(routesClient);
                when(routesClient.travelMinutes(any(), any(), any())).thenReturn(java.util.OptionalInt.of(120));

                ItineraryForm form = new ItineraryForm();
                form.setDestination("Hà Giang");
                form.setDayCount(1);
                form.setNightCount(0);
                form.setStartDate(LocalDate.of(2026, 11, 25));
                form.setEndDate(LocalDate.of(2026, 11, 25));
                form.setPartySize(2);
                form.setBudgetPerPerson(new BigDecimal("1500000"));

                List<CandidatePlace> hgCands = List.of(
                                new CandidatePlace("hg_1", "Núi đôi Quản Bạ", "thiên nhiên", "NATURE", "Hà Giang",
                                                "Quản Bạ", "Cảnh đẹp", "07:00-18:00", 23.065, 104.992, BigDecimal.ZERO,
                                                new BigDecimal("4.7")),
                                new CandidatePlace("hg_2", "Cột cờ Lũng Cú", "di tích", "HISTORIC_SITE", "Hà Giang",
                                                "Đồng Văn", "Cực Bắc", "07:00-18:00", 23.363, 105.316,
                                                new BigDecimal("50000"), new BigDecimal("4.8")));
                when(candidateService.retrieveCandidates(eq("Hà Giang"), any(), any(), anyInt(), anyLong()))
                                .thenReturn(hgCands);

                // AI leaves only 30 min gap (10:00 -> 10:30) while route requires 120 min
                AiItineraryPlan rawPlan = new AiItineraryPlan(
                                "Hà Giang 1 ngày", "Tóm tắt",
                                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                                                new AiItineraryPlan.PlanActivity("MORNING", "08:30", "10:00", "hg_1",
                                                                "Núi đôi Quản Bạ", 0L, "Mở đầu"),
                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "10:30", "12:00", "hg_2",
                                                                "Cột cờ Lũng Cú", 100000L, "Điểm 2")))),
                                100000L, List.of());
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any()))
                                .thenReturn(rawPlan);
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                service.generateItinerary(USER_ID, form, null);

                ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
                verify(tripRepository).save(captor.capture());
                List<Activity> savedActs = captor.getValue().getDays().get(0).getActivities();
                long gapMins = java.time.Duration
                                .between(savedActs.get(0).getEndTime(), savedActs.get(1).getStartTime()).toMinutes();
                assertThat(gapMins).isGreaterThanOrEqualTo(120L);
                assertThat(captor.getValue().getBudgetMax()).isEqualByComparingTo("1500000");

                // Also verify FeasibilityReportView hides panel on AI_GENERATE and shows on
                // MANUAL_EDIT
                FeasibilityReportView aiCheckView = new FeasibilityReportView(
                                1L, TRIP_ID, 85, 1, 0, true, java.time.LocalDateTime.now(), "Msg", List.of(), List.of(),
                                FeasibilityTriggerType.AI_GENERATE);
                FeasibilityReportView manualCheckView = new FeasibilityReportView(
                                2L, TRIP_ID, 85, 1, 0, true, java.time.LocalDateTime.now(), "Msg", List.of(), List.of(),
                                FeasibilityTriggerType.MANUAL_EDIT);
                assertThat(aiCheckView.showPanel()).isFalse();
                assertThat(manualCheckView.showPanel()).isTrue();
        }

        @Test
        void candidateFilterRejectsStreetSpamAndCrossProvinceImpostorsAndSnapsFarDinner() {
                var allowed = java.util.Set.of("ha giang", "tuyen quang", "dong van");
                var subKws = List.of("ha giang", "dong van", "quan ba");
                var center = com.vietmate.place.client.PlacesClient.knownDestinationCenter("Hà Giang");

                CandidatePlace streetSpam = new CandidatePlace("s1", "Hoang Van Thu Street", "điểm tham quan",
                                "ATTRACTION",
                                "Hà Giang", "Hoang Van Thu, Phường Hà Giang 2, Hà Giang", "", null, 22.82, 104.98,
                                BigDecimal.ZERO, null);
                CandidatePlace frenchSpam = new CandidatePlace("s2", "Aucune attraction touristique", "điểm tham quan",
                                "ATTRACTION",
                                "Hà Giang", "Phường Hà Giang 2, Hà Giang", "", null, 23.06, 104.99, BigDecimal.ZERO,
                                null);
                CandidatePlace hoaBinhImpostor = new CandidatePlace("r_hb", "Nhà hàng Hải Hòa", "nhà hàng, quán ăn",
                                "RESTAURANT",
                                "Hòa Bình", "1102 Đê Hà Giang, Thành phố Hòa Bình, Hoà Bình", "", null, null, null,
                                BigDecimal.ZERO, null);
                CandidatePlace validSight = new CandidatePlace("hg_dv", "Dinh thự họ Vương", "di tích", "HISTORIC_SITE",
                                "Tuyên Quang", "Huyện Đồng Văn, Hà Giang", "", "07:30-17:30", 23.258, 105.263,
                                new BigDecimal("30000"), null);

                assertThat(PlaceCandidateService.isValidTourismCandidate(streetSpam, allowed, subKws, center))
                                .isFalse();
                assertThat(PlaceCandidateService.isValidTourismCandidate(frenchSpam, allowed, subKws, center))
                                .isFalse();
                assertThat(PlaceCandidateService.isValidTourismCandidate(hoaBinhImpostor, allowed, subKws, center))
                                .isFalse();
                assertThat(PlaceCandidateService.isValidTourismCandidate(validSight, allowed, subKws, center)).isTrue();

                // Verify 47km end-of-day dinner is snapped to nearby Đồng Văn restaurant
                CandidatePlace farCityDinner = new CandidatePlace("r_tp", "Cháo ấu tấu Ngân Hà", "nhà hàng, quán ăn",
                                "RESTAURANT",
                                "Tuyên Quang", "161 Trần Hưng Đạo, Thành phố Hà Giang, Hà Giang", "", null, 22.823,
                                104.984, BigDecimal.ZERO, null);
                CandidatePlace nearDongVanDinner = new CandidatePlace("r_dv", "Quán Bà Tú Lan", "nhà hàng, quán ăn",
                                "RESTAURANT",
                                "Tuyên Quang", "Số nhà 125, tổ 3, Đồng Văn, Huyện Đồng Văn, Hà Giang", "", null, 23.278,
                                105.362, BigDecimal.ZERO, null);

                ItineraryForm form = new ItineraryForm();
                form.setDestination("Hà Giang");
                form.setStartDate(LocalDate.of(2026, 11, 25));
                form.setEndDate(LocalDate.of(2026, 11, 25));
                form.setPartySize(2);

                List<CandidatePlace> pool = List.of(validSight, farCityDinner, nearDongVanDinner);
                when(candidateService.retrieveCandidates(eq("Hà Giang"), any(), any(), anyInt(), anyLong()))
                                .thenReturn(pool);

                AiItineraryPlan planWithFarDinner = new AiItineraryPlan(
                                "Hà Giang", "Tóm tắt",
                                List.of(new AiItineraryPlan.PlanDay(1, "Đồng Văn", List.of(
                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "14:00", "16:00", "hg_dv",
                                                                "Dinh thự họ Vương", 60000L, "Tham quan"),
                                                new AiItineraryPlan.PlanActivity("EVENING", "18:00", "19:30", "r_tp",
                                                                "Cháo ấu tấu Ngân Hà", 250000L, "Ăn tối")))),
                                310000L, List.of());
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any()))
                                .thenReturn(planWithFarDinner);
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                service.generateItinerary(USER_ID, form, null);

                ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
                verify(tripRepository).save(captor.capture());
                Trip savedhg = captor.getValue();
                List<Activity> acts = savedhg.getDays().get(0).getActivities();
                // Dinner starts unselected at fixed 18:30-19:30; listing options ranks nearby Đồng Văn restaurant first!
                assertThat(acts.get(1).getPlaceId()).isEqualTo("PENDING_MEAL_DINNER");
                assertThat(acts.get(1).getStartTime()).isEqualTo(LocalTime.of(18, 30));
                assertThat(acts.get(1).getEndTime()).isEqualTo(LocalTime.of(19, 30));

                acts.get(0).setId(501L);
                acts.get(1).setId(502L);
                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(savedhg));
                when(candidateService.findNearbyMealOptions(eq("Hà Giang"), any(), eq("DINNER"), any(), anyInt()))
                                .thenReturn(List.of(nearDongVanDinner, farCityDinner));

                var options = service.listPlaceOptionsForActivity(TRIP_ID, 502L, USER_ID);
                assertThat(options).isNotEmpty();
                assertThat(options.get(0).placeId()).isEqualTo("r_dv");
                assertThat(options.get(0).name()).isEqualTo("Quán Bà Tú Lan");
                assertThat(options.get(0).highlights()).isNotEmpty();
                assertThat(options.get(0).recommendationReason()).contains("Dinh thự họ Vương");

                // DEF-111: a restaurant that is closed at dinner time is not offered at all
                CandidatePlace lunchOnly = new CandidatePlace("r_closed", "Quán Chỉ Bán Trưa", nearDongVanDinner.typeLabel(),
                                nearDongVanDinner.placeTypeCode(), nearDongVanDinner.province(), nearDongVanDinner.address(), null,
                                "Mo-Su 10:00-14:00", nearDongVanDinner.latitude(), nearDongVanDinner.longitude(), null, null);
                when(candidateService.findNearbyMealOptions(eq("Hà Giang"), any(), eq("DINNER"), any(), anyInt()))
                                .thenReturn(List.of(lunchOnly, nearDongVanDinner));
                assertThat(service.listPlaceOptionsForActivity(TRIP_ID, 502L, USER_ID))
                                .extracting(com.vietmate.ai.dto.PlaceChoiceOption::placeId).containsExactly("r_dv");
        }

        @Test
        void timeoutInGenerateAndRegenerateFallsBackToGroundedPlannerInsteadOfFailing() {
                when(candidateService.retrieveCandidates(eq("Đà Lạt"), any(), any(), anyInt(), anyLong()))
                                .thenReturn(sampleCandidates());
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any()))
                                .thenThrow(new com.vietmate.ai.client.AiTimeoutException(
                                                "Python AI service timed out after 180s"));
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                ItineraryForm genForm = new ItineraryForm();
                genForm.setDestination("Đà Lạt");
                genForm.setStartDate(LocalDate.of(2026, 11, 25));
                genForm.setEndDate(LocalDate.of(2026, 11, 25));
                genForm.setPartySize(2);

                Long createdId = service.generateItinerary(USER_ID, genForm, "Cà phê");
                assertThat(createdId).isEqualTo(TRIP_ID);

                Trip existing = new Trip();
                existing.setId(TRIP_ID);
                existing.setOwnerId(USER_ID);
                existing.setDestination("Đà Lạt");
                existing.setPartySize((byte) 2);
                ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 25));
                d1.setId(100L);
                Activity oldAct = new Activity();
                oldAct.setId(10L);
                oldAct.setSequence((short) 1);
                oldAct.setPlaceName("Điểm cũ");
                oldAct.setStartTime(LocalTime.of(8, 0));
                oldAct.setEndTime(LocalTime.of(9, 30));
                d1.addActivity(oldAct);
                existing.addDay(d1);
                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(existing));

                RegeneratePreview preview = service.previewRegenerate(
                                TRIP_ID, USER_ID, new RegenerateForm(1, RegenerateScope.ALL_DAY, "Đổi lịch"));
                assertThat(preview.newActivities()).isNotEmpty();
        }

        @Test
        void generateItineraryChargesCoinsOnRealAiAndZeroCoinsWhenFallbackRuns() {
                AiCoinService coinService = mock(AiCoinService.class);
                service.setAiCoinService(coinService);

                when(candidateService.retrieveCandidates(eq("Đà Lạt"), any(), any(), anyInt(), anyLong()))
                                .thenReturn(sampleCandidates());
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                ItineraryForm form = new ItineraryForm();
                form.setDestination("Đà Lạt");
                form.setStartDate(LocalDate.of(2026, 11, 5));
                form.setEndDate(LocalDate.of(2026, 11, 7)); // 3 days -> 10 Xu
                form.setPartySize(2);

                // Case 1: Real AI succeeds -> charges 10 Xu
                AiItineraryPlan realPlan = new AiItineraryPlan(
                                "Đà Lạt 3N", "Tóm tắt",
                                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                                                new AiItineraryPlan.PlanActivity("MORNING", "08:00", "09:30", "dl_01",
                                                                "Quảng trường Lâm Viên", 0L, "")))),
                                0L, List.of());
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any()))
                                .thenReturn(realPlan);

                service.generateItinerary(USER_ID, form, "Cà phê");
                verify(coinService).requireBalance(USER_ID, 10);
                verify(coinService).spend(eq(USER_ID), eq(10), eq(com.vietmate.ai.entity.AiCoinTxType.AI_GENERATE),
                                eq(TRIP_ID), anyString(), anyString());

                // Case 2: AI model times out -> falls back to grounded planner -> charges 0 Xu!
                clearInvocations(coinService);
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any()))
                                .thenThrow(new com.vietmate.ai.client.AiTimeoutException("Timed out"));

                service.generateItinerary(USER_ID, form, "Cà phê");
                verify(coinService).requireBalance(USER_ID, 10);
                verify(coinService, never()).spend(anyLong(), anyInt(), any(), any(), anyString(), anyString());
        }

        @Test
        void previewAndApplyFullTripRegeneratePreservesLockedActivitiesAcrossAllDays() {
                Trip trip = new Trip();
                trip.setId(TRIP_ID);
                trip.setOwnerId(USER_ID);
                trip.setDestination("Đà Lạt");
                trip.setPartySize((byte) 2);

                ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 5));
                d1.setId(101L);
                Activity d1Locked = new Activity();
                d1Locked.setId(1L);
                d1Locked.setSequence((short) 1);
                d1Locked.setPlaceName("Điểm khóa Ngày 1");
                d1Locked.setStartTime(LocalTime.of(8, 0));
                d1Locked.setEndTime(LocalTime.of(9, 0));
                d1Locked.setLocked(true);
                d1.addActivity(d1Locked);

                Activity d1Unlocked = new Activity();
                d1Unlocked.setId(2L);
                d1Unlocked.setSequence((short) 2);
                d1Unlocked.setPlaceName("Điểm cũ Ngày 1");
                d1Unlocked.setStartTime(LocalTime.of(10, 0));
                d1Unlocked.setEndTime(LocalTime.of(11, 30));
                d1Unlocked.setLocked(false);
                d1.addActivity(d1Unlocked);
                trip.addDay(d1);

                ItineraryDay d2 = new ItineraryDay(2, LocalDate.of(2026, 11, 6));
                d2.setId(102L);
                Activity d2Unlocked = new Activity();
                d2Unlocked.setId(3L);
                d2Unlocked.setSequence((short) 1);
                d2Unlocked.setPlaceName("Điểm cũ Ngày 2");
                d2Unlocked.setStartTime(LocalTime.of(9, 0));
                d2Unlocked.setEndTime(LocalTime.of(10, 30));
                d2Unlocked.setLocked(false);
                d2.addActivity(d2Unlocked);
                trip.addDay(d2);

                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));
                when(candidateService.retrieveCandidates(eq("Đà Lạt"), any(), any(), anyInt(), anyLong()))
                                .thenReturn(sampleCandidates());

                AiItineraryPlan fullNewPlan = new AiItineraryPlan(
                                "Đà Lạt Mới", "Tóm tắt",
                                List.of(
                                                new AiItineraryPlan.PlanDay(1, "Ngày 1 mới", List.of(
                                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "12:00",
                                                                                "13:30", "dl_02", "Nhà hàng Cơm Niêu",
                                                                                200000L, "Mới N1"))),
                                                new AiItineraryPlan.PlanDay(2, "Ngày 2 mới", List.of(
                                                                new AiItineraryPlan.PlanActivity("MORNING", "08:30",
                                                                                "10:00", "dl_01",
                                                                                "Quảng trường Lâm Viên", 0L,
                                                                                "Mới N2")))),
                                200000L, List.of());
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any()))
                                .thenReturn(fullNewPlan);

                RegeneratePreview preview = service.previewRegenerate(
                                TRIP_ID, USER_ID, new RegenerateForm(1, RegenerateScope.ALL_TRIP, "Đổi toàn bộ"));
                assertThat(preview.isFullTrip()).isTrue();
                assertThat(preview.dayComparisons()).hasSize(2);

                service.applyRegenerate(TRIP_ID, USER_ID, 1, RegenerateScope.ALL_TRIP, preview.planJson());
                assertThat(d1.getActivities()).extracting(Activity::getPlaceName)
                                .contains("Điểm khóa Ngày 1", "Ăn trưa (Chưa chọn nhà hàng)")
                                .doesNotContain("Điểm cũ Ngày 1");
                assertThat(d2.getActivities()).extracting(Activity::getPlaceName)
                                .contains("Quảng trường Lâm Viên")
                                .doesNotContain("Điểm cũ Ngày 2");
                // Verify Day 1 ends at pending fixed-time lodging (21:00 - 22:00) until user chooses a hotel
                Activity day1Last = d1.getActivities().get(d1.getActivities().size() - 1);
                assertThat(day1Last.getPlaceName()).containsIgnoringCase("Khách sạn");
                assertThat(day1Last.getPlaceId()).isEqualTo("PENDING_LODGING");
                verify(feasibilityService).check(TRIP_ID, USER_ID, FeasibilityTriggerType.AI_REGENERATE);
        }

        @Test
        void multiDayGenerateItineraryEndsDay1AtHotelAndStartsDay2FromYesterdayHotel() {
                ItineraryForm form = new ItineraryForm();
                form.setDestination("Hà Giang");
                form.setStartDate(LocalDate.of(2026, 11, 25));
                form.setEndDate(LocalDate.of(2026, 11, 26)); // 2 days 1 night
                form.setPartySize(2);
                form.setBudgetPerPerson(new BigDecimal("2500000"));

                List<CandidatePlace> hgCands = List.of(
                                new CandidatePlace("hg_dv", "Phố cổ Đồng Văn", "điểm tham quan", "HISTORIC_SITE",
                                                "Hà Giang",
                                                "Thị trấn Đồng Văn, Huyện Đồng Văn, Hà Giang", "", "07:00-22:00",
                                                23.278, 105.362, BigDecimal.ZERO, new BigDecimal("4.7")),
                                new CandidatePlace("hg_eat", "Quán Bà Tú Lan", "nhà hàng, quán ăn", "RESTAURANT",
                                                "Hà Giang",
                                                "Số 125, Thị trấn Đồng Văn, Huyện Đồng Văn, Hà Giang", "",
                                                "10:00-22:00", 23.279, 105.363, new BigDecimal("150000"),
                                                new BigDecimal("4.6")),
                                new CandidatePlace("hg_mp", "Đèo Mã Pí Lèng", "thiên nhiên", "NATURE", "Hà Giang",
                                                "Pả Vi, Huyện Mèo Vạc, Hà Giang", "", "06:00-18:00", 23.241, 105.412,
                                                BigDecimal.ZERO, new BigDecimal("4.9")));
                when(candidateService.retrieveCandidates(eq("Hà Giang"), any(), any(), anyInt(), anyLong()))
                                .thenReturn(hgCands);

                AiItineraryPlan plan = new AiItineraryPlan(
                                "Hà Giang 2N1Đ", "Tóm tắt",
                                List.of(
                                                new AiItineraryPlan.PlanDay(1, "Ngày 1: Đồng Văn", List.of(
                                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "15:00",
                                                                                "17:00", "hg_dv", "Phố cổ Đồng Văn", 0L,
                                                                                "Tham quan"),
                                                                new AiItineraryPlan.PlanActivity("EVENING", "18:30",
                                                                                "20:00", "hg_eat", "Quán Bà Tú Lan",
                                                                                300000L, "Ăn tối"))),
                                                new AiItineraryPlan.PlanDay(2, "Ngày 2: Mã Pí Lèng", List.of(
                                                                new AiItineraryPlan.PlanActivity("MORNING", "09:00",
                                                                                "11:00", "hg_mp", "Đèo Mã Pí Lèng", 0L,
                                                                                "Ngắm đèo")))),
                                300000L, List.of());
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any())).thenReturn(plan);
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                service.generateItinerary(USER_ID, form, null);

                ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
                verify(tripRepository).save(captor.capture());
                Trip saved = captor.getValue();

                List<Activity> day1Acts = saved.getDays().get(0).getActivities();
                List<Activity> day2Acts = saved.getDays().get(1).getActivities();

                Activity day1Final = day1Acts.get(day1Acts.size() - 1);
                // 1. Before user chooses: Day 1 ends with unselected PENDING_LODGING at fixed 21:00 - 22:00
                assertThat(day1Final.getPlaceId()).isEqualTo("PENDING_LODGING");
                assertThat(day1Final.getStartTime()).isEqualTo(LocalTime.of(21, 0));
                assertThat(day1Final.getEndTime()).isEqualTo(LocalTime.of(22, 0));

                // 2. User actively chooses "Khách sạn Hoa Cương Đồng Văn" -> recalculates schedule & links Day 2 departure!
                long idSeq = 900L;
                for (ItineraryDay d : saved.getDays()) {
                        for (Activity a : d.getActivities()) {
                                a.setId(idSeq++);
                        }
                }
                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(saved));
                // A choice is accepted only from the list the server offered for this card
                when(candidateService.findNearbyLodgingOptions(any(), any(), any(), any(), anyInt())).thenReturn(List.of(
                                new CandidatePlace("hotel_dong_van", "Khách sạn Hoa Cương Đồng Văn", "khách sạn, nhà nghỉ",
                                                "HOTEL", "Hà Giang", "Thị trấn Đồng Văn, Huyện Đồng Văn, Hà Giang", null,
                                                null, 23.2785, 105.3625, null, null)));
                var offered = service.listPlaceOptionsForActivity(TRIP_ID, day1Final.getId(), USER_ID);
                assertThat(offered).extracting(com.vietmate.ai.dto.PlaceChoiceOption::placeId).contains("hotel_dong_van");
                service.choosePlaceForActivity(TRIP_ID, day1Final.getId(), USER_ID, new com.vietmate.ai.dto.PlaceChoiceOption(
                                "hotel_dong_van", "Khách sạn Hoa Cương Đồng Văn", "LODGING", "Khách sạn / Lưu trú",
                                "Thị trấn Đồng Văn, Huyện Đồng Văn, Hà Giang", 23.2785, 105.3625,
                                "4.5 ★", "00:00-23:59", 350000L, "~350.000 đ", 0.2, 5,
                                List.of("Gần phố cổ", "Đánh giá 4.5 ★"),
                                "Đề xuất lưu trú thuận tiện tại phố cổ Đồng Văn.", null));

                assertThat(day1Final.getPlaceId()).isEqualTo("hotel_dong_van");
                assertThat(day1Final.getPlaceName()).isEqualTo("Khách sạn Hoa Cương Đồng Văn");
                Activity day2Start = saved.getDays().get(1).getActivities().get(0);
                assertThat(day2Start.getPlaceId()).isEqualTo("hotel_dong_van");
                assertThat(day2Start.getPlaceName()).isEqualTo("Khách sạn Hoa Cương Đồng Văn");
                assertThat(day2Start.getStartTime()).isBefore(LocalTime.of(9, 0));
                assertThat(day2Start.getEndTime()).isBeforeOrEqualTo(saved.getDays().get(1).getActivities().get(1).getStartTime());
                assertThat(com.vietmate.ai.service.FixedSlotScheduleHelper.slotKindOf(
                                null, "Evelyn Hotel", null, "Trả phòng / Khởi hành ngày mới từ điểm nghỉ đêm cuối Ngày 1",
                                LocalTime.of(7, 30))).isNull();
        }

        @Test
        void aRestaurantTypedByHandKeepsTheNameAndThePinnedPoint() {
                Trip trip = new Trip();
                trip.setId(TRIP_ID);
                trip.setOwnerId(USER_ID);
                trip.setDestination("Đà Lạt");
                ItineraryDay day = new ItineraryDay(1, LocalDate.of(2026, 11, 5));
                Activity lunch = new Activity();
                lunch.setId(70L);
                lunch.setSequence((short) 1);
                lunch.setActivityType(com.vietmate.itinerary.entity.ActivityType.MEAL);
                lunch.setPlaceId("PENDING_MEAL_LUNCH");
                lunch.setPlaceName("Ăn trưa (Chưa chọn nhà hàng)");
                lunch.setStartTime(LocalTime.of(12, 0));
                lunch.setEndTime(LocalTime.of(13, 0));
                day.addActivity(lunch);
                trip.addDay(day);
                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));

                service.choosePlaceForActivity(TRIP_ID, 70L, USER_ID, manual("Quán nhà Lan", 11.94, 108.44));
                assertThat(lunch.getPlaceName()).isEqualTo("Ăn trưa – Quán nhà Lan");
                assertThat(lunch.getPlaceId()).isNull();
                assertThat(lunch.getActivityType()).isEqualTo(com.vietmate.itinerary.entity.ActivityType.MEAL);
                assertThat(lunch.getLatitude()).isEqualByComparingTo("11.94");
                assertThat(lunch.getLongitude()).isEqualByComparingTo("108.44");

                service.choosePlaceForActivity(TRIP_ID, 70L, USER_ID, manual("Quán không ghim", null, null));
                assertThat(lunch.getLatitude()).isNull();

                assertThatThrownBy(() -> service.choosePlaceForActivity(TRIP_ID, 70L, USER_ID, manual("X", 200.0, 108.44)))
                                .isInstanceOf(AiRuleException.class);
        }

        private static com.vietmate.ai.dto.PlaceChoiceOption manual(String name, Double lat, Double lng) {
                return new com.vietmate.ai.dto.PlaceChoiceOption("", name, "MEAL", null, "Đà Lạt", lat, lng, null, null, 0L,
                                null, null, null, List.of(), null, null);
        }

        @Test
        void generateItineraryValidatesDatesMaxDaysAndEmptyCandidates() {
                // 1. Abnormal: endDate before startDate
                ItineraryForm invalidDates = new ItineraryForm();
                invalidDates.setDestination("Đà Lạt");
                invalidDates.setStartDate(LocalDate.of(2026, 11, 10));
                invalidDates.setEndDate(LocalDate.of(2026, 11, 8));
                assertThatThrownBy(() -> service.generateItinerary(USER_ID, invalidDates, null))
                                .isInstanceOf(AiRuleException.class)
                                .hasMessageContaining("từ 1 đến 10 ngày");

                // 2. Boundary: > 10 days rejected
                ItineraryForm elevenDays = new ItineraryForm();
                elevenDays.setDestination("Đà Lạt");
                elevenDays.setStartDate(LocalDate.of(2026, 11, 1));
                elevenDays.setEndDate(LocalDate.of(2026, 11, 11)); // 11 days > MAX_AI_DAYS (10)
                assertThatThrownBy(() -> service.generateItinerary(USER_ID, elevenDays, null))
                                .isInstanceOf(AiRuleException.class)
                                .hasMessageContaining("từ 1 đến 10 ngày");

                // 3. Abnormal: empty candidate pool throws MSG01
                ItineraryForm emptyDest = new ItineraryForm();
                emptyDest.setDestination("Đảo Xa Lạ");
                emptyDest.setStartDate(LocalDate.of(2026, 11, 1));
                emptyDest.setEndDate(LocalDate.of(2026, 11, 2));
                when(candidateService.retrieveCandidates(eq("Đảo Xa Lạ"), any(), any(), anyInt(), anyLong()))
                                .thenReturn(List.of());
                assertThatThrownBy(() -> service.generateItinerary(USER_ID, emptyDest, null))
                                .isInstanceOf(AiRuleException.class)
                                .hasMessageContaining("Không tìm thấy địa điểm ứng viên");
        }

        @Test
        void applyRegenerateRejectsMalformedOrEmptyProposalJsonAndPreservesOutOfScopeSessions() {
                Trip trip = new Trip();
                trip.setId(TRIP_ID);
                trip.setOwnerId(USER_ID);
                trip.setDestination("Đà Lạt");
                ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 5));
                d1.setId(100L);

                Activity morningUnlocked = new Activity();
                morningUnlocked.setId(1L);
                morningUnlocked.setSequence((short) 1);
                morningUnlocked.setPlaceName("Điểm sáng cũ");
                morningUnlocked.setStartTime(LocalTime.of(8, 30));
                morningUnlocked.setEndTime(LocalTime.of(10, 0));
                morningUnlocked.setLocked(false);
                d1.addActivity(morningUnlocked);

                Activity eveningOutOfScope = new Activity();
                eveningOutOfScope.setId(2L);
                eveningOutOfScope.setSequence((short) 2);
                eveningOutOfScope.setPlaceName("Chợ đêm Đà Lạt");
                eveningOutOfScope.setStartTime(LocalTime.of(19, 0));
                eveningOutOfScope.setEndTime(LocalTime.of(21, 0));
                eveningOutOfScope.setLocked(false);
                d1.addActivity(eveningOutOfScope);
                trip.addDay(d1);

                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));

                // Abnormal: a proposal the server never showed (edited form, BR-04) is refused
                assertThatThrownBy(
                                () -> service.applyRegenerate(TRIP_ID, USER_ID, 1, RegenerateScope.MORNING, "{broken"))
                                .isInstanceOf(AiRuleException.class)
                                .hasMessageContaining("không còn hợp lệ");

                // Abnormal: broken JSON
                service.rememberPreview(TRIP_ID, USER_ID, "{broken");
                assertThatThrownBy(
                                () -> service.applyRegenerate(TRIP_ID, USER_ID, 1, RegenerateScope.MORNING, "{broken"))
                                .isInstanceOf(AiRuleException.class)
                                .hasMessageContaining("không hợp lệ");

                // Boundary: empty JSON array "[]"
                service.rememberPreview(TRIP_ID, USER_ID, "[]");
                assertThatThrownBy(() -> service.applyRegenerate(TRIP_ID, USER_ID, 1, RegenerateScope.MORNING, "[]"))
                                .isInstanceOf(AiRuleException.class)
                                .hasMessageContaining("Không có hoạt động mới");

                // Boundary: MORNING scope replaces morning unlocked stop while keeping EVENING
                // stop intact
                String validMorningJson = """
                                [{"session":"MORNING","start_time":"08:00","end_time":"09:30","place_id":"dl_01","place_name":"Quảng trường Lâm Viên","estimated_cost":0,"reason":"Mới"}]
                                """;
                service.rememberPreview(TRIP_ID, USER_ID, validMorningJson);
                service.applyRegenerate(TRIP_ID, USER_ID, 1, RegenerateScope.MORNING, validMorningJson);
                assertThat(d1.getActivities()).extracting(Activity::getPlaceName)
                                .containsExactly("Quảng trường Lâm Viên", "Chợ đêm Đà Lạt");
        }

        @Test
        void applyAfternoonProposalKeepsTheLunchCardOfThatDay() {
                // DEF-92: lunch (12:00) lies inside "Buổi chiều"; a proposal with sights only must not delete it
                Trip trip = new Trip();
                trip.setId(TRIP_ID);
                trip.setOwnerId(USER_ID);
                trip.setDestination("Đà Lạt");
                ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 5));
                d1.setId(100L);

                Activity lunch = new Activity();
                lunch.setId(1L);
                lunch.setSequence((short) 1);
                lunch.setPlaceId(FixedSlotScheduleHelper.PENDING_MEAL_LUNCH);
                lunch.setActivityType(com.vietmate.itinerary.entity.ActivityType.MEAL);
                lunch.setPlaceName("Ăn trưa (Chưa chọn nhà hàng)");
                lunch.setStartTime(LocalTime.of(12, 0));
                lunch.setEndTime(LocalTime.of(13, 0));
                d1.addActivity(lunch);

                Activity oldSight = new Activity();
                oldSight.setId(2L);
                oldSight.setSequence((short) 2);
                oldSight.setPlaceName("Ga Đà Lạt");
                oldSight.setStartTime(LocalTime.of(13, 30));
                oldSight.setEndTime(LocalTime.of(15, 0));
                d1.addActivity(oldSight);
                trip.addDay(d1);
                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));

                String afternoonJson = """
                                [{"session":"AFTERNOON","start_time":"14:00","end_time":"17:00","place_id":"dl_02","place_name":"Hồ Tuyền Lâm","estimated_cost":0,"reason":"Mới"}]
                                """;
                service.rememberPreview(TRIP_ID, USER_ID, afternoonJson);
                service.applyRegenerate(TRIP_ID, USER_ID, 1, RegenerateScope.AFTERNOON, afternoonJson);

                assertThat(d1.getActivities()).extracting(Activity::getPlaceName)
                                .containsExactly("Ăn trưa (Chưa chọn nhà hàng)", "Hồ Tuyền Lâm");
                assertThat(d1.getActivities().get(0).getStartTime()).isEqualTo(LocalTime.of(12, 0));
                assertThat(d1.getActivities().get(1).getStartTime()).isAfterOrEqualTo(LocalTime.of(13, 0));
        }

        @Test
        void chosenHotelIsUsedForEveryNightOfTheTripAndClearedTogether() {
                // Supervisor 19/12: a group keeps one hotel for the whole stay
                Trip trip = new Trip();
                trip.setId(TRIP_ID);
                trip.setOwnerId(USER_ID);
                trip.setDestination("Đà Lạt");
                trip.setDayCount((byte) 4);
                trip.setNightCount((byte) 3);
                Activity[] stays = new Activity[3];
                long id = 1L;
                for (int d = 1; d <= 4; d++) {
                        ItineraryDay day = new ItineraryDay(d, LocalDate.of(2026, 11, 4 + d));
                        day.setId(100L + d);
                        Activity sight = new Activity();
                        sight.setId(id++);
                        sight.setSequence((short) 1);
                        sight.setPlaceName("Điểm tham quan " + d);
                        sight.setStartTime(LocalTime.of(14, 0));
                        sight.setEndTime(LocalTime.of(16, 0));
                        day.addActivity(sight);
                        if (d <= 3) {
                                Activity stay = new Activity();
                                stay.setId(id++);
                                stay.setSequence((short) 2);
                                stay.setPlaceId(FixedSlotScheduleHelper.PENDING_LODGING);
                                stay.setActivityType(com.vietmate.itinerary.entity.ActivityType.STAY);
                                stay.setPlaceName("Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)");
                                stay.setStartTime(LocalTime.of(21, 0));
                                stay.setEndTime(LocalTime.of(22, 0));
                                day.addActivity(stay);
                                stays[d - 1] = stay;
                        }
                        trip.addDay(day);
                }
                // the owner fixed another place for the third night himself
                stays[2].setLocked(true);
                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));

                service.choosePlaceForActivity(TRIP_ID, stays[0].getId(), USER_ID, new com.vietmate.ai.dto.PlaceChoiceOption(
                                null, "Homestay Mây Ngàn", "LODGING", null, "12 Hoàng Diệu, Đà Lạt", null, null,
                                null, null, 0L, null, null, null, List.of(), null, null));

                assertThat(stays[0].getPlaceName()).isEqualTo("Homestay Mây Ngàn");
                assertThat(stays[1].getPlaceName()).isEqualTo("Homestay Mây Ngàn");
                assertThat(stays[1].getAddress()).isEqualTo("12 Hoàng Diệu, Đà Lạt");
                assertThat(stays[1].getStartTime()).isEqualTo(LocalTime.of(21, 0));
                assertThat(stays[2].getPlaceName()).startsWith("Nghỉ ngơi tại Khách sạn");

                service.clearPlaceForActivity(TRIP_ID, stays[1].getId(), USER_ID);

                assertThat(stays[0].getPlaceId()).isEqualTo(FixedSlotScheduleHelper.PENDING_LODGING);
                assertThat(stays[1].getPlaceId()).isEqualTo(FixedSlotScheduleHelper.PENDING_LODGING);
                assertThat(stays[0].getPlaceName()).startsWith("Nghỉ ngơi tại Khách sạn");
        }

        @Test
        void generateFixSuggestionsBuildsRankedPlaceTimeAndBudgetFixesAndCharges3Coins() {
                AiCoinService coinService = mock(AiCoinService.class);
                service.setAiCoinService(coinService);

                Trip trip = new Trip();
                trip.setId(TRIP_ID);
                trip.setOwnerId(USER_ID);
                trip.setDestination("Đà Lạt");
                trip.setPartySize((byte) 2);
                ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 5));
                d1.setId(100L);

                Activity act1 = new Activity();
                act1.setId(51L);
                act1.setSequence((short) 1);
                act1.setPlaceId("dl_01");
                act1.setPlaceName("Quảng trường Lâm Viên");
                act1.setStartTime(LocalTime.of(8, 0));
                act1.setEndTime(LocalTime.of(10, 0));
                act1.setLatitude(new BigDecimal("11.9404"));
                act1.setLongitude(new BigDecimal("108.4368"));
                act1.setEstimatedCost(new BigDecimal("800000"));
                d1.addActivity(act1);

                Activity act2 = new Activity();
                act2.setId(52L);
                act2.setSequence((short) 2);
                act2.setPlaceId("dl_closed");
                act2.setPlaceName("Bảo tàng đóng cửa");
                act2.setStartTime(LocalTime.of(9, 30));
                act2.setEndTime(LocalTime.of(11, 0));
                act2.setEstimatedCost(new BigDecimal("500000"));
                d1.addActivity(act2);
                trip.addDay(d1);

                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));

                FeasibilityReportView report = new FeasibilityReportView(
                                901L, TRIP_ID, 55, 3, 0, true, java.time.LocalDateTime.now(), "Có 3 lỗi",
                                List.of(
                                                new FeasibilityIssue("ERROR", "TIME_OVERLAP", 1, 52L,
                                                                "Bảo tàng đóng cửa", "Trùng giờ"),
                                                new FeasibilityIssue("ERROR", "PLACE_CLOSED", 1, 52L,
                                                                "Bảo tàng đóng cửa", "Đang đóng cửa"),
                                                new FeasibilityIssue("ERROR", "OVER_BUDGET", null, null, null,
                                                                "Vượt ngân sách")),
                                List.of());
                when(feasibilityService.latestOrCheck(TRIP_ID, USER_ID)).thenReturn(Optional.of(report));

                FeasibilityCheck latestCheck = new FeasibilityCheck();
                latestCheck.setId(901L);
                latestCheck.setTripId(TRIP_ID);
                when(checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(TRIP_ID))
                                .thenReturn(Optional.of(latestCheck));

                CandidatePlace alt1 = new CandidatePlace("dl_alt1", "Dinh Bảo Đại III", "di tích", "HISTORIC_SITE",
                                "Lâm Đồng", "Phường 4, Đà Lạt", "", "07:00-17:30", 11.9302, 108.4295,
                                new BigDecimal("40000"), new BigDecimal("4.5"));
                CandidatePlace alt2 = new CandidatePlace("dl_alt2", "Biệt điện Trần Lệ Xuân", "di tích",
                                "HISTORIC_SITE",
                                "Lâm Đồng", "Phường 4, Đà Lạt", "", "07:30-17:00", 11.9355, 108.4250,
                                new BigDecimal("30000"), new BigDecimal("4.6"));
                when(candidateService.findNearbyAlternatives(eq("Đà Lạt"), eq("Bảo tàng đóng cửa"), anyString(), any(),
                                any(), anyInt()))
                                .thenReturn(List.of(alt1, alt2));
                when(aiModelClient.isConfigured()).thenReturn(true);
                when(aiModelClient.rankAlternatives(eq("Đà Lạt"), eq("Bảo tàng đóng cửa"), anyString(), any(),
                                anyInt()))
                                .thenReturn(List.of(new AiModelClient.RankedAlternative("dl_alt1", "Dinh Bảo Đại III",
                                                80000L, "Mở cửa cả ngày và gần trung tâm")));

                List<FixSuggestion> fixes = service.generateFixSuggestions(TRIP_ID, USER_ID, null);

                assertThat(fixes).extracting(FixSuggestion::actionType)
                                .contains("ADJUST_TIME", "REPLACE_PLACE", "ADJUST_COST");
                assertThat(fixes).extracting(FixSuggestion::suggestedPlaceName)
                                .contains("Dinh Bảo Đại III", "Biệt điện Trần Lệ Xuân");
                verify(coinService).requireBalance(USER_ID, 3);
                verify(coinService).spend(eq(USER_ID), eq(3), eq(com.vietmate.ai.entity.AiCoinTxType.AI_FIX_SUGGEST),
                                eq(TRIP_ID), anyString(), anyString());
        }

        @Test
        void generateFixSuggestionsRejectsLockedTargetAndThrowsMsg80WhenNoNearbyCandidates() {
                AiCoinService coinService = mock(AiCoinService.class);
                service.setAiCoinService(coinService);

                Trip trip = new Trip();
                trip.setId(TRIP_ID);
                trip.setOwnerId(USER_ID);
                trip.setDestination("Điện Biên");
                ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 5));
                d1.setId(100L);

                Activity lockedAct = new Activity();
                lockedAct.setId(61L);
                lockedAct.setSequence((short) 1);
                lockedAct.setPlaceName("Đồi A1");
                lockedAct.setLocked(true);
                d1.addActivity(lockedAct);

                Activity unlockedAct = new Activity();
                unlockedAct.setId(62L);
                unlockedAct.setSequence((short) 2);
                unlockedAct.setPlaceName("Điểm vùng sâu");
                unlockedAct.setLocked(false);
                d1.addActivity(unlockedAct);
                trip.addDay(d1);

                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));
                FeasibilityReportView okReport = new FeasibilityReportView(
                                902L, TRIP_ID, 100, 0, 0, true, java.time.LocalDateTime.now(), "OK", List.of(),
                                List.of());
                when(feasibilityService.latestOrCheck(TRIP_ID, USER_ID)).thenReturn(Optional.of(okReport));

                // 1. Abnormal: target activity is locked -> throws AiRuleException without
                // charging coins
                assertThatThrownBy(() -> service.generateFixSuggestions(TRIP_ID, USER_ID, 61L))
                                .isInstanceOf(AiRuleException.class)
                                .hasMessageContaining("đang khóa");

                // 2. Abnormal: no nearby alternatives -> throws MSG80 without charging coins
                when(candidateService.findNearbyAlternatives(eq("Điện Biên"), eq("Điểm vùng sâu"), anyString(), any(),
                                any(), anyInt()))
                                .thenReturn(List.of());
                assertThatThrownBy(() -> service.generateFixSuggestions(TRIP_ID, USER_ID, 62L))
                                .isInstanceOf(AiRuleException.class)
                                .hasMessageContaining("Không tìm được địa điểm thay thế");

                FeasibilityCheck latestOk = new FeasibilityCheck();
                latestOk.setId(902L);
                latestOk.setTripId(TRIP_ID);
                when(checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(TRIP_ID))
                                .thenReturn(Optional.of(latestOk));

                // 3. Boundary: targetActivityId == null and report has 0 issues -> returns
                // empty list, 0 Xu spent
                List<FixSuggestion> empty = service.generateFixSuggestions(TRIP_ID, USER_ID, null);
                assertThat(empty).isEmpty();
                verify(coinService, never()).spend(anyLong(), anyInt(), any(), any(), anyString(), anyString());
        }

        @Test
        void generateAndRegenerateHonorExtraPromptStartTime11h() {
                ItineraryForm form = new ItineraryForm();
                form.setDestination("Đà Lạt");
                form.setStartDate(LocalDate.of(2026, 11, 5));
                form.setEndDate(LocalDate.of(2026, 11, 5));
                form.setPartySize(2);
                form.setBudget(new BigDecimal("2500000"));

                when(candidateService.retrieveCandidates(eq("Đà Lạt"), anyString(), anySet(), anyInt(), anyLong()))
                                .thenReturn(sampleCandidates());

                // Even when the model habitually emits an 08:00 activity, extraPrompt "tôi muốn
                // bắt đầu lúc 11h" shifts/enforces >= 11:00
                AiItineraryPlan habitual0800 = new AiItineraryPlan(
                                "Đà Lạt từ trưa",
                                "Khám phá Đà Lạt",
                                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                                                new AiItineraryPlan.PlanActivity("MORNING", "08:00", "09:30", "dl_01",
                                                                "Quảng trường Lâm Viên", 0L, "Mở đầu"),
                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "11:30", "12:45", "dl_02",
                                                                "Nhà hàng Cơm Niêu", 300000L, "Ăn trưa")))),
                                300000L,
                                List.of());
                when(aiModelClient.generateItinerary(anyString(), eq("Đà Lạt"), eq(1), anyLong(), anyString(), any()))
                                .thenReturn(habitual0800);
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                service.generateItinerary(USER_ID, form, "tôi muốn bắt đầu lúc 11h");

                ArgumentCaptor<Trip> savedCaptor = ArgumentCaptor.forClass(Trip.class);
                verify(tripRepository).save(savedCaptor.capture());
                Trip savedTrip = savedCaptor.getValue();
                assertThat(savedTrip.getDays().get(0).getActivities()).isNotEmpty();
                assertThat(savedTrip.getDays().get(0).getActivities().get(0).getStartTime())
                                .isAfterOrEqualTo(LocalTime.of(11, 0));

                // Now verify natural-language regeneration ("bắt đầu lúc 13h") also enforces >=
                // 13:00 on preview & apply
                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(savedTrip));
                RegenerateForm regenForm = new RegenerateForm();
                regenForm.setDayNumber(1);
                regenForm.setScope(RegenerateScope.ALL_DAY);
                regenForm.setNote("Tôi muốn bắt đầu lúc 13h");

                RegeneratePreview preview = service.previewRegenerate(TRIP_ID, USER_ID, regenForm);
                assertThat(preview.newActivities()).isNotEmpty();
                assertThat(LocalTime.parse(preview.newActivities().get(0).startTime()))
                                .isAfterOrEqualTo(LocalTime.of(13, 0));
        }

        @Test
        void consecutiveSightseeingStopsAlignExactStartTimeToPreviousEndPlusDisplayedTravelMinutes() {
                com.vietmate.place.client.RoutesClient routesClient = mock(
                                com.vietmate.place.client.RoutesClient.class);
                service.setRoutesClient(routesClient);
                when(routesClient.travelMinutes(any(), any(), any())).thenReturn(java.util.OptionalInt.of(16));

                ItineraryForm form = new ItineraryForm();
                form.setDestination("Nha Trang");
                form.setDayCount(1);
                form.setNightCount(0);
                form.setStartDate(LocalDate.of(2026, 11, 25));
                form.setEndDate(LocalDate.of(2026, 11, 25));
                form.setPartySize(2);

                List<CandidatePlace> ntCands = List.of(
                                new CandidatePlace("nt_1", "Khu du lịch Con Sẻ Tre", "điểm tham quan", "ATTRACTION",
                                                "Khánh Hòa",
                                                "Nha Trang", "Đảo đẹp", "07:00-18:00", 12.198, 109.225, BigDecimal.ZERO,
                                                new BigDecimal("4.5")),
                                new CandidatePlace("nt_2", "Nhà thờ Đá Nha Trang", "di tích", "HISTORIC_SITE",
                                                "Khánh Hòa",
                                                "Nha Trang", "Nhà thờ cổ", "07:00-18:00", 12.247, 109.188,
                                                BigDecimal.ZERO, new BigDecimal("4.6")));
                when(candidateService.retrieveCandidates(eq("Nha Trang"), any(), any(), anyInt(), anyLong()))
                                .thenReturn(ntCands);

                // AI leaves a 90-min dead gap (14:30 -> 16:00) while travel is 16 minutes
                AiItineraryPlan plan = new AiItineraryPlan(
                                "Nha Trang 1 ngày", "Tóm tắt",
                                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "12:00", "14:30", "nt_1",
                                                                "Khu du lịch Con Sẻ Tre", 0L, "Tham quan"),
                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "16:00", "18:30", "nt_2",
                                                                "Nhà thờ Đá Nha Trang", 0L, "Tham quan")))),
                                0L, List.of());
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any())).thenReturn(plan);
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                service.generateItinerary(USER_ID, form, null);

                ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
                verify(tripRepository).save(captor.capture());
                List<Activity> acts = captor.getValue().getDays().get(0).getActivities();
                assertThat(acts.get(0).getEndTime()).isEqualTo(LocalTime.of(14, 30));
                // Stop 2 must start at 14:30 + 16m = 14:46 (exact match with displayed ~16
                // phút!)
                assertThat(acts.get(1).getStartTime()).isEqualTo(LocalTime.of(14, 46));
        }

        @Test
        void lateNightOverlapFixNeverWrapsPastMidnightAndProducesValidScheduleOnApply() throws Exception {
                com.vietmate.place.client.RoutesClient routesClient = mock(
                                com.vietmate.place.client.RoutesClient.class);
                service.setRoutesClient(routesClient);
                when(routesClient.travelMinutes(any(), any(), any())).thenReturn(java.util.OptionalInt.of(10));

                Trip trip = new Trip();
                trip.setId(TRIP_ID);
                trip.setOwnerId(USER_ID);
                trip.setDestination("Nha Trang");
                trip.setDayCount((byte) 2);
                trip.setNightCount((byte) 1);

                ItineraryDay d1 = new ItineraryDay(1, LocalDate.of(2026, 11, 25));
                d1.setId(101L);
                Activity stop3 = new Activity();
                stop3.setId(301L);
                stop3.setSequence((short) 1);
                stop3.setPlaceName("Nhà Hàng Cánh Buồm Đại Dương");
                stop3.setLatitude(new BigDecimal("12.210"));
                stop3.setLongitude(new BigDecimal("109.205"));
                stop3.setStartTime(LocalTime.of(20, 30));
                stop3.setEndTime(LocalTime.of(23, 45));
                d1.addActivity(stop3);

                Activity stop4 = new Activity();
                stop4.setId(302L);
                stop4.setSequence((short) 2);
                stop4.setPlaceId("stay_nha_trang");
                stop4.setPlaceName("Khách sạn Nha Trang");
                stop4.setLatitude(new BigDecimal("12.238"));
                stop4.setLongitude(new BigDecimal("109.196"));
                stop4.setStartTime(LocalTime.of(23, 30));
                stop4.setEndTime(LocalTime.of(23, 55));
                stop4.setReason("Nhận phòng & nghỉ đêm cuối Ngày 1");
                d1.addActivity(stop4);

                ItineraryDay d2 = new ItineraryDay(2, LocalDate.of(2026, 11, 26));
                d2.setId(102L);
                trip.addDay(d1);
                trip.addDay(d2);

                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));
                FeasibilityReportView report = new FeasibilityReportView(
                                950L, TRIP_ID, 60, 1, 0, true, java.time.LocalDateTime.now(), "Trùng giờ",
                                List.of(new FeasibilityIssue("ERROR", "TIME_OVERLAP", 1, 302L, "Khách sạn Nha Trang",
                                                "Trùng giờ với hoạt động trước")),
                                List.of());
                when(feasibilityService.latestOrCheck(TRIP_ID, USER_ID)).thenReturn(Optional.of(report));
                FeasibilityCheck latestCheck = new FeasibilityCheck();
                latestCheck.setId(950L);
                latestCheck.setTripId(TRIP_ID);
                when(checkRepository.findTopByTripIdOrderByCreatedAtDescIdDesc(TRIP_ID))
                                .thenReturn(Optional.of(latestCheck));

                List<FixSuggestion> fixes = service.generateFixSuggestions(TRIP_ID, USER_ID, null);

                assertThat(fixes).isNotEmpty();
                // Must NEVER wrap around midnight to 00:15!
                for (FixSuggestion f : fixes) {
                        if (f.suggestedStartTime() != null && f.suggestedEndTime() != null) {
                                LocalTime st = LocalTime.parse(f.suggestedStartTime());
                                LocalTime et = LocalTime.parse(f.suggestedEndTime());
                                assertThat(et).isAfter(st);
                                assertThat(st).isAfter(LocalTime.of(20, 0));
                        }
                }
                assertThat(fixes).extracting(FixSuggestion::actionType).contains("SHORTEN_DURATION");

                // Apply the SHORTEN_DURATION suggestion -> trims stop3 end and sets stop4
                // without any overlap!
                latestCheck.setFixSuggestions(new ObjectMapper().writeValueAsString(fixes));
                FixSuggestion shorten = fixes.stream()
                                .filter(s -> "SHORTEN_DURATION".equals(s.actionType()))
                                .findFirst().orElseThrow();
                service.applyFixSuggestion(TRIP_ID, USER_ID, shorten.id());

                assertThat(stop3.getEndTime()).isAfter(stop3.getStartTime());
                assertThat(stop4.getStartTime()).isAfterOrEqualTo(stop3.getEndTime());
                assertThat(stop4.getEndTime()).isAfter(stop4.getStartTime());
                assertThat(stop4.getEndTime()).isBeforeOrEqualTo(LocalTime.of(23, 55));
        }

        @Test
        void overnightLodgingRuleEndsEveryOvernightDayIncludingFinalDayOf3N3DAndRegeneratePreview() {
                // Case A: 3 days 3 nights (nightCount == dayCount == 3) -> ALL 3 days must end
                // at lodging!
                ItineraryForm form3N3D = new ItineraryForm();
                form3N3D.setDestination("Nha Trang");
                form3N3D.setDayCount(3);
                form3N3D.setNightCount(3);
                form3N3D.setStartDate(LocalDate.of(2026, 11, 20));
                form3N3D.setEndDate(LocalDate.of(2026, 11, 22));
                form3N3D.setPartySize(2);

                List<CandidatePlace> cands = List.of(
                                new CandidatePlace("nt_s1", "Tháp Bà Ponagar", "di tích", "HISTORIC_SITE", "Khánh Hòa",
                                                "Nha Trang", "Di tích", "07:00-18:00", 12.265, 109.195, BigDecimal.ZERO,
                                                new BigDecimal("4.7")),
                                new CandidatePlace("nt_r1", "Buk Buk", "nhà hàng, quán ăn", "RESTAURANT", "Khánh Hòa",
                                                "Nha Trang", "Nướng ngon", "10:00-22:00", 12.245, 109.194,
                                                new BigDecimal("200000"), new BigDecimal("4.5")));
                when(candidateService.retrieveCandidates(eq("Nha Trang"), any(), any(), anyInt(), anyLong()))
                                .thenReturn(cands);
                when(candidateService.findNearbyLodging(eq("Nha Trang"), any(), any(), anyInt(), any()))
                                .thenReturn(new CandidatePlace(
                                                "hotel_nt_center", "Khách sạn Novotel Nha Trang", "khách sạn, nhà nghỉ",
                                                "HOTEL",
                                                "Khánh Hòa", "50 Trần Phú, Nha Trang", "Khách sạn ven biển",
                                                "00:00-23:59",
                                                12.239, 109.196, BigDecimal.ZERO, new BigDecimal("4.7")));

                AiItineraryPlan raw3DayPlan = new AiItineraryPlan(
                                "Nha Trang 3N3Đ", "Tóm tắt",
                                List.of(
                                                new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                                                                new AiItineraryPlan.PlanActivity("EVENING", "18:00",
                                                                                "19:30", "nt_r1", "Buk Buk", 200000L,
                                                                                "Ăn tối"))),
                                                new AiItineraryPlan.PlanDay(2, "Ngày 2", List.of(
                                                                new AiItineraryPlan.PlanActivity("EVENING", "18:30",
                                                                                "19:45", "nt_r1", "Buk Buk", 200000L,
                                                                                "Ăn tối"))),
                                                new AiItineraryPlan.PlanDay(3, "Ngày 3", List.of(
                                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "15:00",
                                                                                "17:00", "nt_s1", "Tháp Bà Ponagar", 0L,
                                                                                "Tham quan")))),
                                400000L, List.of());
                when(aiModelClient.generateItinerary(any(), any(), anyInt(), anyLong(), any(), any()))
                                .thenReturn(raw3DayPlan);
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                service.generateItinerary(USER_ID, form3N3D, null);

                ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
                verify(tripRepository).save(captor.capture());
                Trip saved3N3D = captor.getValue();
                assertThat(saved3N3D.getNightCount()).isEqualTo((byte) 3);
                for (int i = 0; i < 3; i++) {
                        List<Activity> acts = saved3N3D.getDays().get(i).getActivities();
                        Activity last = acts.get(acts.size() - 1);
                        assertThat(last.getPlaceName()).as("Day " + (i + 1) + " of 3N3Đ must end at hotel")
                                        .containsIgnoringCase("Khách sạn");
                }

                // Case B: previewRegenerate on Day 2 of an overnight trip MUST also end its
                // preview list at hotel (not Buk Buk!)
                saved3N3D.getDays().get(1).setId(202L);
                when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(saved3N3D));
                AiItineraryPlan regenDay2Plan = new AiItineraryPlan(
                                "Ngày 2 mới", "Tóm tắt",
                                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 2", List.of(
                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "14:00", "16:30", "nt_s1",
                                                                "Tháp Bà Ponagar", 0L, "Tham quan"),
                                                new AiItineraryPlan.PlanActivity("EVENING", "18:30", "19:45", "nt_r1",
                                                                "Buk Buk", 200000L, "Ăn tối")))),
                                200000L, List.of());
                when(aiModelClient.generateItinerary(any(), eq("Nha Trang"), eq(1), anyLong(), any(), any()))
                                .thenReturn(regenDay2Plan);

                RegeneratePreview previewDay2 = service.previewRegenerate(
                                TRIP_ID, USER_ID, new RegenerateForm(2, RegenerateScope.ALL_DAY, "Đổi lịch ngày 2"));
                assertThat(previewDay2.newActivities()).isNotEmpty();
                AiItineraryPlan.PlanActivity finalProposed = previewDay2.newActivities()
                                .get(previewDay2.newActivities().size() - 1);
                assertThat(finalProposed.placeName()).containsIgnoringCase("Khách sạn");
        }

        @Test
        void generateItineraryAppliesSpecialRequestCodesInPromptRagAndPostAiCheck() {
                ItineraryForm form = new ItineraryForm();
                form.setDestination("Đà Nẵng");
                form.setDayCount(1);
                form.setNightCount(0);
                form.setPartySize(4);
                form.setSpecialRequestCodes(List.of("elderly", "long_noon_rest", "vegetarian"));

                List<CandidatePlace> pool = List.of(
                                new CandidatePlace("dn_steep1", "Ngũ Hành Sơn", "thiên nhiên", "NATURE", "Đà Nẵng",
                                                "Ngũ Hành Sơn, Đà Nẵng", "Núi đá", "07:00-17:30",
                                                16.003, 108.263, new BigDecimal("40000"), new BigDecimal("4.7")),
                                new CandidatePlace("dn_steep2", "Đỉnh Bàn Cờ Núi Sơn Trà", "thiên nhiên", "NATURE", "Đà Nẵng",
                                                "Sơn Trà, Đà Nẵng", "Leo dốc cao", "07:00-18:00",
                                                16.118, 108.275, BigDecimal.ZERO, new BigDecimal("4.7")),
                                new CandidatePlace("dn_flat", "Bảo tàng Điêu khắc Chăm", "bảo tàng", "MUSEUM", "Đà Nẵng",
                                                "Hải Châu, Đà Nẵng", "Bằng phẳng", "07:30-17:00",
                                                16.060, 108.223, new BigDecimal("60000"), new BigDecimal("4.8")),
                                new CandidatePlace("dn_veg", "Quán Chay Hương Sen", "nhà hàng, quán ăn", "RESTAURANT", "Đà Nẵng",
                                                "Hải Châu, Đà Nẵng", "Món chay", "08:00-21:00",
                                                16.061, 108.221, BigDecimal.ZERO, new BigDecimal("4.6")));

                when(candidateService.retrieveCandidates(
                                eq("Đà Nẵng"), eq(1), any(), eq(List.of("elderly", "long_noon_rest", "vegetarian")),
                                any(), any(), anyInt(), anyLong()))
                                .thenReturn(pool);

                // AI returns 2 consecutive steep places + lunch
                AiItineraryPlan aiPlan = new AiItineraryPlan(
                                "Đà Nẵng gia đình", "Tóm tắt",
                                List.of(new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                                                new AiItineraryPlan.PlanActivity("MORNING", "08:30", "10:30",
                                                                "dn_steep1", "Ngũ Hành Sơn", 40000L, "Tham quan"),
                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "12:00", "13:00",
                                                                "dn_veg", "Quán Chay Hương Sen", 200000L, "Ăn trưa"),
                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "14:30", "16:30",
                                                                "dn_steep2", "Đỉnh Bàn Cờ Núi Sơn Trà", 0L, "Leo núi")))),
                                240000L, List.of());

                ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
                when(aiModelClient.generateItinerary(promptCaptor.capture(), eq("Đà Nẵng"), eq(1), anyLong(), any(), any()))
                                .thenReturn(aiPlan);
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                service.generateItinerary(USER_ID, form, "Đi thong thả");

                // (a) Prompt contains Vietnamese instructions for selected codes
                assertThat(promptCaptor.getValue())
                                .contains("YÊU CẦU ĐẶC BIỆT ĐÃ CHỌN")
                                .contains("Có người già")
                                .contains("Ăn chay");

                // (c) Post-AI replaces second consecutive steep stop with accessible museum and enforces 12:00-14:00 rest
                ArgumentCaptor<Trip> tripCaptor = ArgumentCaptor.forClass(Trip.class);
                verify(tripRepository).save(tripCaptor.capture());
                Trip saved = tripCaptor.getValue();
                assertThat(saved.getTravelStyle()).isEqualTo(com.vietmate.itinerary.entity.TripTravelStyle.RELAXED);
                List<Activity> acts = saved.getDays().get(0).getActivities();
                assertThat(acts).extracting(Activity::getPlaceName)
                                .contains("Bảo tàng Điêu khắc Chăm")
                                .doesNotContain("Đỉnh Bàn Cờ Núi Sơn Trà");
                Activity lunchRest = acts.stream()
                                .filter(a -> FixedSlotScheduleHelper.PENDING_MEAL_LUNCH.equals(a.getPlaceId()))
                                .findFirst()
                                .orElseThrow();
                assertThat(lunchRest.getStartTime()).isEqualTo(LocalTime.of(12, 0));
                assertThat(lunchRest.getEndTime()).isEqualTo(LocalTime.of(14, 0));
        }

        @Test
        void generateItineraryEnforcesLateNightNextDay0930CheckoutAndDressCode() {
                ItineraryForm form = new ItineraryForm();
                form.setDestination("Đà Lạt");
                form.setDayCount(2);
                form.setNightCount(1);
                form.setPartySize(2);
                form.setSpecialRequestCodes(List.of("late_night", "checkout", "dress_code", "avoid_noon_sun"));

                List<CandidatePlace> pool = List.of(
                                new CandidatePlace("dl_pagoda", "Chùa Linh Phước", "chùa, đền, nhà thờ", "RELIGIOUS_SITE",
                                                "Lâm Đồng", "120 Tự Phước, Đà Lạt", "Chùa cổ", "07:00-17:30",
                                                11.944, 108.499, BigDecimal.ZERO, new BigDecimal("4.8")),
                                new CandidatePlace("dl_night", "Chợ đêm Đà Lạt", "chợ, mua sắm", "MARKET",
                                                "Lâm Đồng", "Phường 1, Đà Lạt", "Chợ đêm", "17:00-23:30",
                                                11.942, 108.437, BigDecimal.ZERO, new BigDecimal("4.6")),
                                new CandidatePlace("dl_museum", "Bảo tàng Lâm Đồng", "bảo tàng", "MUSEUM",
                                                "Lâm Đồng", "4 Hùng Vương, Đà Lạt", "Trong nhà", "07:30-17:00",
                                                11.942, 108.458, new BigDecimal("40000"), new BigDecimal("4.6")),
                                new CandidatePlace("dl_garden", "Vườn hoa Đà Lạt", "công viên", "PARK",
                                                "Lâm Đồng", "Phường 8, Đà Lạt", "Ngoài trời", "07:00-18:00",
                                                11.948, 108.448, new BigDecimal("100000"), new BigDecimal("4.6")),
                                new CandidatePlace("dl_food", "Nhà hàng Cơm Niêu", "nhà hàng, quán ăn", "RESTAURANT",
                                                "Lâm Đồng", "Phường 2, Đà Lạt", "Cơm ngon", "10:00-22:00",
                                                11.941, 108.440, BigDecimal.ZERO, new BigDecimal("4.5")));

                when(candidateService.retrieveCandidates(
                                eq("Đà Lạt"), eq(2), any(), any(), any(), any(), anyInt(), anyLong()))
                                .thenReturn(pool);

                AiItineraryPlan aiPlan = new AiItineraryPlan(
                                "Đà Lạt 2N1Đ", "Tóm tắt",
                                List.of(
                                                new AiItineraryPlan.PlanDay(1, "Ngày 1", List.of(
                                                                new AiItineraryPlan.PlanActivity("MORNING", "09:00", "10:30",
                                                                                "dl_pagoda", "Chùa Linh Phước", 0L, "Viếng chùa"),
                                                                new AiItineraryPlan.PlanActivity("EVENING", "20:00", "22:30",
                                                                                "dl_night", "Chợ đêm Đà Lạt", 0L, "Đi chơi khuya"))),
                                                new AiItineraryPlan.PlanDay(2, "Ngày 2", List.of(
                                                                new AiItineraryPlan.PlanActivity("MORNING", "08:00", "09:30",
                                                                                "dl_garden", "Vườn hoa Đà Lạt", 100000L, "Dạo sớm"),
                                                                new AiItineraryPlan.PlanActivity("AFTERNOON", "15:30", "17:00",
                                                                                "dl_museum", "Bảo tàng Lâm Đồng", 40000L, "Bảo tàng")))),
                                140000L, List.of());

                when(aiModelClient.generateItinerary(any(), eq("Đà Lạt"), eq(2), anyLong(), any(), any()))
                                .thenReturn(aiPlan);
                when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
                        Trip t = inv.getArgument(0);
                        t.setId(TRIP_ID);
                        return t;
                });

                service.generateItinerary(USER_ID, form, null);

                ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
                verify(tripRepository).save(captor.capture());
                Trip saved = captor.getValue();
                assertThat(saved.getDays()).hasSize(2);

                // Dress code note on Chùa Linh Phước
                Activity pagoda = saved.getDays().get(0).getActivities().stream()
                                .filter(a -> a.getPlaceName().contains("Chùa Linh Phước"))
                                .findFirst()
                                .orElseThrow();
                assertThat(pagoda.getReason()).contains("kín đáo");

                // Late night: Day 2 must start >= 09:30 (>= 8h rest after Day 1)
                ItineraryDay day2 = saved.getDays().get(1);
                LocalTime earliestDay2 = day2.getActivities().stream()
                                .map(Activity::getStartTime)
                                .min(LocalTime::compareTo)
                                .orElseThrow();
                assertThat(earliestDay2).isAfterOrEqualTo(LocalTime.of(9, 30));

                // Checkout: Day 2 has 12:00 check-out reminder
                assertThat(day2.getNote()).contains("12:00");
        }
}
