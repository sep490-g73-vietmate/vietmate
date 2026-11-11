package com.vietmate.groupplan.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.groupplan.dto.ApproveSuggestionForm;
import com.vietmate.groupplan.dto.CreateSuggestionForm;
import com.vietmate.groupplan.dto.SuggestionPageViewDto;
import com.vietmate.groupplan.entity.ActivitySuggestion;
import com.vietmate.groupplan.entity.SuggestionStatus;
import com.vietmate.groupplan.repository.ActivitySuggestionRepository;
import com.vietmate.groupplan.service.impl.ActivitySuggestionServiceImpl;
import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ActivitySuggestionServiceTest {

    @Mock
    private ActivitySuggestionRepository suggestionRepository;

    @Mock
    private TripPermissionService tripPermissionService;

    @Mock
    private ItineraryService itineraryService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationService notificationService;

    private ActivitySuggestionService suggestionService;

    @BeforeEach
    void setUp() {
        suggestionService = new ActivitySuggestionServiceImpl(
                suggestionRepository,
                tripPermissionService,
                itineraryService,
                userRepository,
                notificationService
        );
    }

    @Test
    @DisplayName("UC070/DR-30: Active member loads suggestions page with status counts and accepted itinerary day label")
    void shouldLoadSuggestionsPageWithCountsAndAcceptedDayLabelForActiveMember() {
        Long tripId = 2L;
        Long ownerId = 3L;
        Long memberId = 7L;

        ItineraryView.Item existingActivity = new ItineraryView.Item(
                15L, 1, "Chèo thuyền sông Nho Quế", "Mã Pí Lèng",
                LocalTime.of(8, 0), LocalTime.of(10, 0), BigDecimal.valueOf(150000),
                "Đi thuyền", null, false, false, null
        );
        ItineraryView.Day day1 = new ItineraryView.Day(5L, 1, LocalDate.of(2026, 12, 1), null, BigDecimal.ZERO, List.of());
        ItineraryView.Day day2 = new ItineraryView.Day(6L, 2, LocalDate.of(2026, 12, 2), null, BigDecimal.ZERO, List.of(existingActivity));
        ItineraryView itinerary = new ItineraryView(
                tripId, "Đà Lạt mộng mơ", "Khám phá Đà Lạt", "Đà Lạt",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3),
                BigDecimal.valueOf(3000000), 5, TripTravelStyle.RELAXED, "[]",
                TripStatus.ONGOING, true, true, BigDecimal.ZERO, List.of(day1, day2)
        );

        ActivitySuggestion pending = buildSuggestion(1L, tripId, memberId, "Đi xe đạp quanh hồ Tuyền Lâm",
                "Thuê xe đạp đôi 2 tiếng", null, SuggestionStatus.PENDING, null);
        ActivitySuggestion accepted = buildSuggestion(2L, tripId, memberId, "Chèo thuyền sông Nho Quế",
                "Đi thuyền sáng sớm", "seed-place-ma-pi-leng", SuggestionStatus.ACCEPTED, 15L);

        User owner = buildUser(ownerId, "Trần Quốc Bình", "binh.tran@gmail.com");
        User member = buildUser(memberId, "Hoàng Thị Giang", "giang.hoang@gmail.com");

        when(tripPermissionService.isOwner(tripId, ownerId)).thenReturn(true);
        when(tripPermissionService.activeMemberCount(tripId)).thenReturn(3L);
        when(itineraryService.view(tripId, ownerId)).thenReturn(itinerary);
        when(suggestionRepository.findByTripIdOrderByCreatedAtDescIdDesc(tripId)).thenReturn(List.of(pending, accepted));
        when(userRepository.findAllById(anyCollection())).thenReturn(List.of(owner, member));

        SuggestionPageViewDto page = suggestionService.getSuggestionsPage(tripId, ownerId);

        assertEquals("Đà Lạt mộng mơ", page.getTripTitle());
        assertTrue(page.isOwner());
        assertEquals(2L, page.getTotalCount());
        assertEquals(1L, page.getPendingCount());
        assertEquals(1L, page.getAcceptedCount());
        assertEquals(0L, page.getRejectedCount());
        assertEquals(2, page.getDays().size());
        assertEquals("Ngày 2 (02/12)", page.getSuggestions().get(1).acceptedDayLabel());
    }

    @Test
    @DisplayName("DR-30/GBR-07: Non-member or LEFT member is denied access to suggestions page")
    void shouldRejectViewSuggestionsWhenUserIsNotActiveMember() {
        doThrow(new AccessDeniedException("Not an active member"))
                .when(tripPermissionService).requireMember(2L, 99L);

        assertThrows(AccessDeniedException.class, () -> suggestionService.getSuggestionsPage(2L, 99L));
        verifyNoInteractions(suggestionRepository);
    }

    @Test
    @DisplayName("UC070/DR-30: Active member creates a new PENDING suggestion with trimmed fields")
    void shouldCreatePendingSuggestionForActiveMemberAndTrimInputs() {
        Long tripId = 2L;
        Long memberId = 7L;
        when(itineraryService.view(tripId, memberId)).thenReturn(sampleItinerary(tripId, TripStatus.UPCOMING));
        when(suggestionRepository.save(any(ActivitySuggestion.class))).thenAnswer(inv -> {
            ActivitySuggestion s = inv.getArgument(0);
            s.setId(42L);
            return s;
        });

        CreateSuggestionForm form = new CreateSuggestionForm();
        form.setActivityName("  Săn mây Đồi Đa Phú  ");
        form.setDescription("  Xuất phát lúc 5h sáng  ");
        form.setPlaceId("   ");

        Long createdId = suggestionService.createSuggestion(tripId, memberId, form);

        assertEquals(42L, createdId);
        ArgumentCaptor<ActivitySuggestion> captor = ArgumentCaptor.forClass(ActivitySuggestion.class);
        verify(suggestionRepository).save(captor.capture());
        ActivitySuggestion saved = captor.getValue();
        assertEquals(tripId, saved.getTripId());
        assertEquals(memberId, saved.getSuggestedBy());
        assertEquals("Săn mây Đồi Đa Phú", saved.getActivityName());
        assertEquals("Xuất phát lúc 5h sáng", saved.getDescription());
        assertNull(saved.getPlaceId());
        assertEquals(SuggestionStatus.PENDING, saved.getStatus());
    }

    @Test
    @DisplayName("UC070: Reject suggestion creation when activity name is blank or exceeds 200 characters")
    void shouldRejectCreateSuggestionWhenActivityNameIsBlankOrTooLong() {
        Long tripId = 2L;
        Long memberId = 7L;
        when(itineraryService.view(tripId, memberId)).thenReturn(sampleItinerary(tripId, TripStatus.UPCOMING));

        CreateSuggestionForm blankForm = new CreateSuggestionForm();
        blankForm.setActivityName("   ");
        assertThrows(BusinessException.class, () -> suggestionService.createSuggestion(tripId, memberId, blankForm));

        CreateSuggestionForm overlongForm = new CreateSuggestionForm();
        overlongForm.setActivityName("A".repeat(201));
        assertThrows(BusinessException.class, () -> suggestionService.createSuggestion(tripId, memberId, overlongForm));

        verify(suggestionRepository, never()).save(any());
    }

    @Test
    @DisplayName("DR-24: Reject creating suggestion when trip is COMPLETED")
    void shouldRejectCreateSuggestionWhenTripIsCompleted() {
        Long tripId = 1L;
        Long memberId = 2L;
        when(itineraryService.view(tripId, memberId)).thenReturn(sampleItinerary(tripId, TripStatus.COMPLETED));

        CreateSuggestionForm form = new CreateSuggestionForm();
        form.setActivityName("Cà phê phố cổ");

        assertThrows(BusinessException.class, () -> suggestionService.createSuggestion(tripId, memberId, form));
        verify(suggestionRepository, never()).save(any());
    }

    @Test
    @DisplayName("UC112/DR-31/GBR-02: Trip Owner approves PENDING suggestion, adds Activity to itinerary, and notifies suggester")
    void shouldApprovePendingSuggestionAsOwnerAndAddActivityToItinerary() {
        Long tripId = 2L;
        Long ownerId = 3L;
        Long memberId = 7L;
        Long suggestionId = 10L;
        Long dayId = 6L;

        ActivitySuggestion pending = buildSuggestion(
                suggestionId, tripId, memberId,
                "Đi xe đạp quanh hồ Tuyền Lâm", "Thuê xe đạp đôi, khoảng 2 tiếng",
                "place-tuyen-lam", SuggestionStatus.PENDING, null
        );

        when(itineraryService.view(tripId, ownerId)).thenReturn(sampleItinerary(tripId, TripStatus.ONGOING));
        when(suggestionRepository.findByIdAndTripId(suggestionId, tripId)).thenReturn(Optional.of(pending));
        when(itineraryService.addActivity(eq(tripId), eq(dayId), eq(ownerId), any(ActivityForm.class))).thenReturn(99L);

        ApproveSuggestionForm form = new ApproveSuggestionForm();
        form.setDayId(dayId);
        form.setStartTime(LocalTime.of(9, 0));
        form.setEndTime(LocalTime.of(11, 0));
        form.setEstimatedCost(BigDecimal.valueOf(120000));

        Long createdActivityId = suggestionService.approveSuggestion(tripId, suggestionId, ownerId, form);

        assertEquals(99L, createdActivityId);
        assertEquals(SuggestionStatus.ACCEPTED, pending.getStatus());
        assertEquals(99L, pending.getAcceptedActivityId());
        assertNotNull(pending.getRespondedAt());

        ArgumentCaptor<ActivityForm> formCaptor = ArgumentCaptor.forClass(ActivityForm.class);
        verify(itineraryService).addActivity(eq(tripId), eq(dayId), eq(ownerId), formCaptor.capture());
        assertEquals("Đi xe đạp quanh hồ Tuyền Lâm", formCaptor.getValue().getPlaceName());
        assertEquals("place-tuyen-lam", formCaptor.getValue().getPlaceId());
        assertEquals("Thuê xe đạp đôi, khoảng 2 tiếng", formCaptor.getValue().getDetails());
        assertEquals(BigDecimal.valueOf(120000), formCaptor.getValue().getEstimatedCost());

        verify(suggestionRepository).save(pending);
        verify(notificationService).notify(
                eq(memberId),
                eq(NotificationType.SYSTEM),
                anyString(),
                contains("Đi xe đạp quanh hồ Tuyền Lâm"),
                eq("/trips/2/group/suggestions")
        );
    }

    @Test
    @DisplayName("UC112: Defaults to Day 1 when Trip Owner approves suggestion without specifying dayId")
    void shouldDefaultToFirstItineraryDayWhenOwnerApprovesWithoutSelectingDay() {
        Long tripId = 2L;
        Long ownerId = 3L;
        Long suggestionId = 10L;

        ActivitySuggestion pending = buildSuggestion(
                suggestionId, tripId, ownerId,
                "Ăn lẩu gà lá é", null, null, SuggestionStatus.PENDING, null
        );

        when(itineraryService.view(tripId, ownerId)).thenReturn(sampleItinerary(tripId, TripStatus.UPCOMING));
        when(suggestionRepository.findByIdAndTripId(suggestionId, tripId)).thenReturn(Optional.of(pending));
        when(itineraryService.addActivity(eq(tripId), eq(5L), eq(ownerId), any(ActivityForm.class))).thenReturn(105L);

        Long activityId = suggestionService.approveSuggestion(tripId, suggestionId, ownerId, new ApproveSuggestionForm());

        assertEquals(105L, activityId);
        assertEquals(SuggestionStatus.ACCEPTED, pending.getStatus());
        // Owner approved their own suggestion -> no self-notification
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("GBR-02/DR-31: Regular member cannot approve suggestion (AccessDeniedException)")
    void shouldRejectApproveSuggestionWhenCallerIsNotTripOwner() {
        doThrow(new AccessDeniedException("Only owner"))
                .when(tripPermissionService).requireOwner(2L, 7L);

        assertThrows(AccessDeniedException.class,
                () -> suggestionService.approveSuggestion(2L, 10L, 7L, new ApproveSuggestionForm()));
        verifyNoInteractions(itineraryService);
    }

    @Test
    @DisplayName("DR-31: Cannot approve or reject a suggestion that has already been decided")
    void shouldRejectDecisionWhenSuggestionAlreadyDecided() {
        Long tripId = 2L;
        Long ownerId = 3L;
        ActivitySuggestion alreadyAccepted = buildSuggestion(
                10L, tripId, 7L, "Chèo thuyền", null, null, SuggestionStatus.ACCEPTED, 15L
        );

        when(itineraryService.view(tripId, ownerId)).thenReturn(sampleItinerary(tripId, TripStatus.UPCOMING));
        when(suggestionRepository.findByIdAndTripId(10L, tripId)).thenReturn(Optional.of(alreadyAccepted));

        assertThrows(BusinessException.class,
                () -> suggestionService.approveSuggestion(tripId, 10L, ownerId, new ApproveSuggestionForm()));
        assertThrows(BusinessException.class,
                () -> suggestionService.rejectSuggestion(tripId, 10L, ownerId));

        verify(itineraryService, never()).addActivity(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("UC113/DR-31: Trip Owner rejects PENDING suggestion, records respondedAt, and notifies suggester")
    void shouldRejectPendingSuggestionAsOwnerAndNotifySuggester() {
        Long tripId = 2L;
        Long ownerId = 3L;
        Long memberId = 7L;
        Long suggestionId = 11L;

        ActivitySuggestion pending = buildSuggestion(
                suggestionId, tripId, memberId,
                "Dạo chợ đêm Đà Lạt khuya", "23h đêm", null, SuggestionStatus.PENDING, null
        );

        when(itineraryService.view(tripId, ownerId)).thenReturn(sampleItinerary(tripId, TripStatus.ONGOING));
        when(suggestionRepository.findByIdAndTripId(suggestionId, tripId)).thenReturn(Optional.of(pending));

        suggestionService.rejectSuggestion(tripId, suggestionId, ownerId);

        assertEquals(SuggestionStatus.REJECTED, pending.getStatus());
        assertNull(pending.getAcceptedActivityId());
        assertNotNull(pending.getRespondedAt());
        verify(suggestionRepository).save(pending);
        verify(notificationService).notify(
                eq(memberId),
                eq(NotificationType.SYSTEM),
                anyString(),
                contains("Dạo chợ đêm Đà Lạt khuya"),
                eq("/trips/2/group/suggestions")
        );
    }

    @Test
    @DisplayName("UC113/GBR-02: Non-owner cannot reject suggestion and missing suggestion throws NotFoundException")
    void shouldEnforceOwnerAndExistenceOnRejectSuggestion() {
        doThrow(new AccessDeniedException("Only owner"))
                .when(tripPermissionService).requireOwner(2L, 7L);
        assertThrows(AccessDeniedException.class, () -> suggestionService.rejectSuggestion(2L, 11L, 7L));

        doNothing().when(tripPermissionService).requireOwner(2L, 3L);
        when(itineraryService.view(2L, 3L)).thenReturn(sampleItinerary(2L, TripStatus.UPCOMING));
        when(suggestionRepository.findByIdAndTripId(999L, 2L)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> suggestionService.rejectSuggestion(2L, 999L, 3L));
    }

    private static ItineraryView sampleItinerary(Long tripId, TripStatus status) {
        ItineraryView.Day d1 = new ItineraryView.Day(5L, 1, LocalDate.of(2026, 12, 1), null, BigDecimal.ZERO, List.of());
        ItineraryView.Day d2 = new ItineraryView.Day(6L, 2, LocalDate.of(2026, 12, 2), null, BigDecimal.ZERO, List.of());
        return new ItineraryView(
                tripId, "Đà Lạt mộng mơ", "Mô tả", "Đà Lạt",
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2),
                BigDecimal.valueOf(2000000), 4, TripTravelStyle.BALANCED, "[]",
                status, false, true, BigDecimal.ZERO, List.of(d1, d2)
        );
    }

    private static ActivitySuggestion buildSuggestion(Long id, Long tripId, Long suggestedBy, String name,
                                                      String desc, String placeId, SuggestionStatus status,
                                                      Long acceptedActivityId) {
        ActivitySuggestion s = new ActivitySuggestion();
        s.setId(id);
        s.setTripId(tripId);
        s.setSuggestedBy(suggestedBy);
        s.setActivityName(name);
        s.setDescription(desc);
        s.setPlaceId(placeId);
        s.setStatus(status);
        s.setAcceptedActivityId(acceptedActivityId);
        s.setCreatedAt(LocalDateTime.of(2026, 11, 4, 9, 30));
        return s;
    }

    private static User buildUser(Long id, String fullName, String email) {
        User u = new User();
        u.setId(id);
        u.setFullName(fullName);
        u.setEmail(email);
        u.setUsername("user" + id);
        return u;
    }
}

