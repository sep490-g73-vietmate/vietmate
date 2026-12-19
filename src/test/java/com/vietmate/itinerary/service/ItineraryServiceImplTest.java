package com.vietmate.itinerary.service;

import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.dto.TransportFile;
import com.vietmate.itinerary.dto.TransportForm;
import com.vietmate.itinerary.entity.*;
import com.vietmate.itinerary.repository.ActivityRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.itinerary.service.impl.ItineraryServiceImpl;
import com.vietmate.member.service.TripPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ItineraryServiceImplTest {

    private static final Long OWNER = 1L;
    private static final Long MEMBER = 2L;
    private static final Long TRIP = 10L;

    @Mock TripRepository tripRepository;
    @Mock ActivityRepository activityRepository;
    @Mock TripPermissionService permissionService;
    @Mock
    com.vietmate.member.service.TripCriteriaService criteriaService;
    @Mock TransportFileStore fileStore;

    private ItineraryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ItineraryServiceImpl(tripRepository, activityRepository, permissionService, fileStore, criteriaService);
    }

    private static ItineraryForm form(LocalDate start, LocalDate end) {
        ItineraryForm f = new ItineraryForm();
        f.setTitle(" Đà Lạt cuối tuần ");
        f.setDestination("Đà Lạt");
        f.setStartDate(start);
        f.setEndDate(end);
        f.setPartySize(4);
        f.setBudget(new BigDecimal("6000000"));
        return f;
    }

    /** A DRAFT trip with the given number of days, owned by OWNER. */
    private static Trip trip(int days) {
        Trip t = new Trip();
        t.setId(TRIP);
        t.setOwnerId(OWNER);
        t.setTitle("Đà Lạt");
        t.setDestination("Đà Lạt");
        LocalDate start = LocalDate.of(2026, 11, 1);
        t.setStartDate(start);
        t.setEndDate(start.plusDays(days - 1));
        for (int i = 0; i < days; i++) {
            ItineraryDay d = new ItineraryDay(i + 1, start.plusDays(i));
            d.setId(100L + i);
            t.addDay(d);
        }
        return t;
    }

    private static Activity activity(ItineraryDay day, long id, int seq, String start, String end) {
        Activity a = new Activity();
        a.setId(id);
        a.setSequence((short) seq);
        a.setPlaceName("Stop " + id);
        a.setStartTime(start == null ? null : LocalTime.parse(start));
        a.setEndTime(end == null ? null : LocalTime.parse(end));
        day.addActivity(a);
        return a;
    }

    private void ownerOf(Trip t) {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(t));
    }

    @Test
    void createMakesOneDayPerDateAndRegistersTheOwner() {
        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(TRIP);
            return t;
        });

        Long id = service.create(OWNER, form(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3)));

        ArgumentCaptor<Trip> saved = ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(saved.capture());
        Trip t = saved.getValue();
        assertThat(id).isEqualTo(TRIP);
        assertThat(t.getStatus()).isEqualTo(TripStatus.DRAFT);
        assertThat(t.getTitle()).isEqualTo("Đà Lạt cuối tuần");
        assertThat(t.getDays()).extracting(ItineraryDay::getDate)
                .containsExactly(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 3));
        assertThat(t.getPartySize()).isEqualTo((byte) 4);
        verify(permissionService).addOwner(TRIP, OWNER);
    }

    @Test
    void createRejectsEndBeforeStart() {
        assertThatThrownBy(() -> service.create(OWNER, form(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 1))))
                .isInstanceOf(ItineraryRuleException.class);
        verifyNoInteractions(tripRepository);
    }

    @Test
    void createRejectsTooManyDays() {
        LocalDate start = LocalDate.of(2026, 11, 1);
        assertThatThrownBy(() -> service.create(OWNER, form(start, start.plusDays(ItineraryServiceImplTest.maxDays()))))
                .isInstanceOf(ItineraryRuleException.class);
    }

    @Test
    void createAcceptsExactly30Days() {
        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(TRIP);
            return t;
        });
        LocalDate start = LocalDate.of(2026, 11, 1);

        service.create(OWNER, form(start, start.plusDays(maxDays() - 1)));

        ArgumentCaptor<Trip> saved = ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(saved.capture());
        assertThat(saved.getValue().getDays()).hasSize(30);
    }

    private static int maxDays() {
        return 30;
    }

    // ------------------------------------------------------------------ W11-3.1, 3.2: days / nights and budget range (UC027, UC029)

    private static ItineraryForm undated(int days, int nights) {
        ItineraryForm f = new ItineraryForm();
        f.setTitle("Hà Giang");
        f.setDestination("Hà Giang");
        f.setDayCount(days);
        f.setNightCount(nights);
        f.setPartySize(4);
        f.setBudgetMinPerPerson(new BigDecimal("1500000"));
        f.setBudgetPerPerson(new BigDecimal("2000000"));
        return f;
    }

    @Test
    void createWithoutDatesMakesNumberedDaysAndStoresTheBudgetRange() {
        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));

        service.create(OWNER, undated(3, 2));

        ArgumentCaptor<Trip> saved = ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(saved.capture());
        Trip t = saved.getValue();
        assertThat(t.getStartDate()).isNull();
        assertThat(t.getEndDate()).isNull();
        assertThat(t.getDays()).hasSize(3).allMatch(d -> d.getDate() == null);
        assertThat(t.getDays()).extracting(d -> (int) d.getDayNumber()).containsExactly(1, 2, 3);
        assertThat(t.getDayCount()).isEqualTo((byte) 3);
        assertThat(t.getNightCount()).isEqualTo((byte) 2);
        assertThat(t.getBudgetMin()).isEqualByComparingTo("1500000");
        assertThat(t.getBudgetMax()).isEqualByComparingTo("2000000");
        assertThat(t.getBudget()).isEqualByComparingTo("8000000");   // upper value x party size
    }

    @Test
    void aStartDateGivesTheEndDateFromTheNumberOfDays() {
        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));
        ItineraryForm f = undated(4, 3);
        f.setStartDate(LocalDate.of(2026, 12, 20));

        service.create(OWNER, f);

        ArgumentCaptor<Trip> saved = ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(saved.capture());
        assertThat(saved.getValue().getEndDate()).isEqualTo(LocalDate.of(2026, 12, 23));
        assertThat(saved.getValue().getDays().get(3).getDate()).isEqualTo(LocalDate.of(2026, 12, 23));
    }

    @Test
    void nightsMustEqualTheDaysOrOneLessAndTheRangeMustNotBeReversed() {
        assertThatThrownBy(() -> service.create(OWNER, undated(3, 1))).isInstanceOf(ItineraryRuleException.class).hasMessageContaining("Số đêm");
        assertThatThrownBy(() -> service.create(OWNER, undated(31, 30))).isInstanceOf(ItineraryRuleException.class).hasMessageContaining("Số ngày");
        ItineraryForm reversed = undated(2, 1);
        reversed.setBudgetMinPerPerson(new BigDecimal("3000000"));
        assertThatThrownBy(() -> service.create(OWNER, reversed)).isInstanceOf(ItineraryRuleException.class).hasMessageContaining("Ngân sách");
        verify(tripRepository, never()).save(any());
    }

    @Test
    void updateCanRemoveTheDatesOfAnUnpublishedItineraryButNotOfAPublishedTrip() {
        Trip t = trip(3);
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(t));
        service.update(TRIP, OWNER, undated(3, 2));
        assertThat(t.getStartDate()).isNull();
        assertThat(t.getDays()).allMatch(d -> d.getDate() == null);

        t.setPublished(true);
        assertThatThrownBy(() -> service.update(TRIP, OWNER, undated(3, 2))).isInstanceOf(ItineraryRuleException.class);
    }

    @Test
    void memberCanViewButNotEdit() {
        Trip t = trip(2);
        activity(t.getDays().get(0), 1, 1, "08:00", "09:00").setEstimatedCost(new BigDecimal("50000"));
        ownerOf(t);
        when(permissionService.isOwner(TRIP, MEMBER)).thenReturn(false);

        ItineraryView v = service.view(TRIP, MEMBER);

        verify(permissionService).requireMember(TRIP, MEMBER);
        assertThat(v.canEdit()).isFalse();
        assertThat(v.days()).hasSize(2);
        assertThat(v.totalCost()).isEqualByComparingTo("50000");
    }

    @Test
    void unknownItineraryIsNotFoundAndNotForbidden() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.view(TRIP, MEMBER)).isInstanceOf(java.util.NoSuchElementException.class);
        verify(permissionService, never()).requireMember(any(), any());
    }

    @Test
    void smallerPartySizeLimitsTheOpenPlacesAndHidesAFullTrip() {
        Trip t = trip(2);
        t.setPartySize((byte) 5);
        t.setPublished(true);
        ownerOf(t);
        com.vietmate.member.entity.TripCriteria c = new com.vietmate.member.entity.TripCriteria(TRIP);
        c.setOpenSlots((byte) 2);
        when(criteriaService.find(TRIP)).thenReturn(Optional.of(c));
        when(permissionService.activeMemberCount(TRIP)).thenReturn(4L);

        service.update(TRIP, OWNER, form(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2)));   // party size 4

        assertThat(c.getOpenSlots()).isEqualTo((byte) 0);
        assertThat(t.isPublished()).isFalse();
        verify(criteriaService).save(c);
    }

    @Test
    void unchangedPartySizeKeepsTheOpenPlaces() {
        Trip t = trip(2);
        t.setPartySize((byte) 4);
        ownerOf(t);

        service.update(TRIP, OWNER, form(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2)));

        verifyNoInteractions(criteriaService);
    }

    @Test
    void nonOwnerCannotChangeTheItinerary() {
        doThrow(new AccessDeniedException("no")).when(permissionService).requireOwner(TRIP, MEMBER);

        assertThatThrownBy(() -> service.update(TRIP, MEMBER, form(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2))))
                .isInstanceOf(AccessDeniedException.class);
        verify(tripRepository, never()).findById(any());
    }

    @Test
    void completedTripCannotBeChanged() {
        Trip t = trip(1);
        t.setStatus(TripStatus.COMPLETED);
        ownerOf(t);

        assertThatThrownBy(() -> service.addActivity(TRIP, 100L, OWNER, new ActivityForm()))
                .isInstanceOf(ItineraryRuleException.class);
    }

    @Test
    void updateAddsDaysWhenTheTripGetsLonger() {
        Trip t = trip(2);
        ownerOf(t);

        service.update(TRIP, OWNER, form(LocalDate.of(2026, 11, 5), LocalDate.of(2026, 11, 8)));

        assertThat(t.getDays()).hasSize(4);
        assertThat(t.getDays().get(0).getDate()).isEqualTo(LocalDate.of(2026, 11, 5));
        assertThat(t.getDays().get(3).getDayNumber()).isEqualTo((short) 4);
        assertThat(t.getEndDate()).isEqualTo(LocalDate.of(2026, 11, 8));
    }

    @Test
    void updateRefusesToDropADayThatHasActivities() {
        Trip t = trip(3);
        activity(t.getDays().get(2), 1, 1, "08:00", "09:00");
        ownerOf(t);

        assertThatThrownBy(() -> service.update(TRIP, OWNER, form(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 2))))
                .isInstanceOf(ItineraryRuleException.class);
        assertThat(t.getDays()).hasSize(3);
    }

    @Test
    void deleteIsRefusedWhileOtherMembersRemain() {
        ownerOf(trip(1));
        when(permissionService.activeMemberCount(TRIP)).thenReturn(3L);

        assertThatThrownBy(() -> service.delete(TRIP, OWNER)).isInstanceOf(ItineraryRuleException.class);
        verify(tripRepository, never()).delete(any());
    }

    @Test
    void deleteRemovesAnItineraryWithOnlyItsOwner() {
        Trip t = trip(1);
        ownerOf(t);
        when(permissionService.activeMemberCount(TRIP)).thenReturn(1L);

        service.delete(TRIP, OWNER);

        verify(tripRepository).delete(t);
    }

    @Test
    void deleteIsRefusedWhileTheTripIsPublished() {
        Trip t = trip(1);
        t.setPublished(true);
        ownerOf(t);

        assertThatThrownBy(() -> service.delete(TRIP, OWNER)).isInstanceOf(ItineraryRuleException.class);
        verify(tripRepository, never()).delete(any());
    }

    @Test
    void deleteAlsoDeletesTheTransportFiles() {
        Trip t = trip(1);
        Activity a = activity(t.getDays().get(0), 1, 1, null, null);
        Transport tr = new Transport();
        tr.setActivity(a);
        tr.setVehiclePhotoPath("bus.jpg");
        tr.setReceiptPath("ticket.pdf");
        a.setTransport(tr);
        ownerOf(t);
        when(permissionService.activeMemberCount(TRIP)).thenReturn(1L);

        service.delete(TRIP, OWNER);

        verify(fileStore).delete("bus.jpg");
        verify(fileStore).delete("ticket.pdf");
        verify(tripRepository).delete(t);
    }

    @Test
    void addActivityAppendsACustomPlaceAtTheEndOfTheDay() {
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        activity(day, 1, 1, "08:00", "09:00");
        ownerOf(t);
        when(activityRepository.save(any(Activity.class))).thenAnswer(inv -> inv.getArgument(0));
        ActivityForm f = new ActivityForm();
        f.setPlaceName("Chợ Đà Lạt");
        f.setStartTime(LocalTime.of(19, 0));
        f.setEndTime(LocalTime.of(21, 0));

        service.addActivity(TRIP, day.getId(), OWNER, f);

        Activity added = day.getActivities().get(1);
        assertThat(added.getSequence()).isEqualTo((short) 2);
        assertThat(added.getActivityType()).isEqualTo(ActivityType.CUSTOM);
        assertThat(added.getEstimatedCost()).isEqualByComparingTo("0");
    }

    @Test
    void addActivityTakesItsPlaceByStartTimeBeforeTheHotelCard() {
        // DEF-94: it used to go after the hotel card, which gave a false time overlap
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        Activity morning = activity(day, 1, 1, "08:00", "09:00");
        Activity hotel = activity(day, 2, 2, "21:00", "22:00");
        ownerOf(t);
        when(activityRepository.save(any(Activity.class))).thenAnswer(inv -> inv.getArgument(0));
        ActivityForm f = new ActivityForm();
        f.setPlaceName("Quán nhà bạn");
        f.setStartTime(LocalTime.of(17, 50));
        f.setEndTime(LocalTime.of(18, 20));

        service.addActivity(TRIP, day.getId(), OWNER, f);

        Activity added = day.getActivities().stream().filter(a -> "Quán nhà bạn".equals(a.getPlaceName())).findFirst().orElseThrow();
        assertThat(morning.getSequence()).isEqualTo((short) 1);
        assertThat(added.getSequence()).isEqualTo((short) 2);
        assertThat(hotel.getSequence()).isEqualTo((short) 3);
    }

    @Test
    void addActivityRejectsEndBeforeStart() {
        ownerOf(trip(1));
        ActivityForm f = new ActivityForm();
        f.setPlaceName("X");
        f.setStartTime(LocalTime.of(10, 0));
        f.setEndTime(LocalTime.of(9, 0));

        assertThatThrownBy(() -> service.addActivity(TRIP, 100L, OWNER, f)).isInstanceOf(ItineraryRuleException.class);
    }

    @Test
    void addActivityRejectsEndEqualToStart() {
        ownerOf(trip(1));
        ActivityForm f = new ActivityForm();
        f.setPlaceName("X");
        f.setStartTime(LocalTime.of(9, 0));
        f.setEndTime(LocalTime.of(9, 0));

        assertThatThrownBy(() -> service.addActivity(TRIP, 100L, OWNER, f)).isInstanceOf(ItineraryRuleException.class);
    }

    @Test
    void reorderFollowsTheDraggedOrderAndReflowsTheTimes() {
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        Activity a = activity(day, 1, 1, "08:00", "09:00");
        Activity b = activity(day, 2, 2, "09:00", "11:00");
        Activity c = activity(day, 3, 3, "11:00", "11:30");
        ownerOf(t);

        service.reorderActivities(TRIP, 100L, OWNER, List.of(3L, 1L, 2L));

        assertThat(c.getSequence()).isEqualTo((short) 1);
        assertThat(a.getSequence()).isEqualTo((short) 2);
        assertThat(b.getSequence()).isEqualTo((short) 3);
        assertThat(c.getStartTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(c.getEndTime()).isEqualTo(LocalTime.of(8, 30));
        assertThat(a.getStartTime()).isEqualTo(LocalTime.of(8, 45));   // + 15 min travel (BR-20)
        assertThat(b.getEndTime()).isEqualTo(LocalTime.of(12, 0));
    }

    @Test
    void reorderOfADayWithOneActivityKeepsItsPlaceAndTimes() {
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        Activity a = activity(day, 1, 1, "08:00", "09:30");
        ownerOf(t);

        service.reorderActivities(TRIP, 100L, OWNER, List.of(1L));

        assertThat(a.getSequence()).isEqualTo((short) 1);
        assertThat(a.getStartTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(a.getEndTime()).isEqualTo(LocalTime.of(9, 30));
    }

    @Test
    void reorderRefusesToMoveALockedActivity() {
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        Activity a = activity(day, 1, 1, "08:00", "09:00");
        a.setLocked(true);
        activity(day, 2, 2, "09:00", "10:00");
        ownerOf(t);

        assertThatThrownBy(() -> service.reorderActivities(TRIP, 100L, OWNER, List.of(2L, 1L)))
                .isInstanceOf(ItineraryRuleException.class);
        assertThat(a.getSequence()).isEqualTo((short) 1);
    }

    @Test
    void reorderRefusesAListThatDoesNotMatchTheDay() {
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        activity(day, 1, 1, "08:00", "09:00");
        activity(day, 2, 2, "09:00", "10:00");
        ownerOf(t);

        assertThatThrownBy(() -> service.reorderActivities(TRIP, 100L, OWNER, List.of(1L, 3L)))
                .isInstanceOf(ItineraryRuleException.class);
    }

    @Test
    void promoteToTripNeverGoesBackToDraft() {
        Trip t = trip(1);
        ownerOf(t);
        service.promoteToTrip(TRIP);
        assertThat(t.getStatus()).isEqualTo(TripStatus.UPCOMING);

        t.setStatus(TripStatus.ONGOING);
        service.promoteToTrip(TRIP);
        assertThat(t.getStatus()).isEqualTo(TripStatus.ONGOING);
    }

    @Test
    void moveUpSwapsTheOrderAndReflowsTheTimes() {
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        Activity a = activity(day, 1, 1, "08:00", "09:00");
        Activity b = activity(day, 2, 2, "09:30", "11:30");
        ownerOf(t);
        when(activityRepository.findById(2L)).thenReturn(Optional.of(b));

        service.moveActivity(TRIP, 2L, OWNER, ItineraryService.Direction.UP);

        assertThat(b.getSequence()).isEqualTo((short) 1);
        assertThat(a.getSequence()).isEqualTo((short) 2);
        assertThat(b.getStartTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(b.getEndTime()).isEqualTo(LocalTime.of(10, 0));
        assertThat(a.getStartTime()).isEqualTo(LocalTime.of(10, 15));   // + 15 min travel (BR-20)
        assertThat(a.getEndTime()).isEqualTo(LocalTime.of(11, 15));
    }

    @Test
    void lockedActivityCannotBeMoved() {
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        activity(day, 1, 1, "08:00", "09:00").setLocked(true);
        Activity b = activity(day, 2, 2, "09:30", "11:30");
        ownerOf(t);
        when(activityRepository.findById(2L)).thenReturn(Optional.of(b));

        assertThatThrownBy(() -> service.moveActivity(TRIP, 2L, OWNER, ItineraryService.Direction.UP))
                .isInstanceOf(ItineraryRuleException.class);
        assertThat(b.getSequence()).isEqualTo((short) 2);
    }

    @Test
    void deleteActivityRenumbersTheRest() {
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        Activity a = activity(day, 1, 1, null, null);
        activity(day, 2, 2, null, null);
        Activity c = activity(day, 3, 3, null, null);
        ownerOf(t);
        when(activityRepository.findById(2L)).thenReturn(Optional.of(day.getActivities().get(1)));

        service.deleteActivity(TRIP, 2L, OWNER);

        assertThat(day.getActivities()).containsExactly(a, c);
        assertThat(c.getSequence()).isEqualTo((short) 2);
    }

    @Test
    void activityOfAnotherTripIsRejected() {
        ownerOf(trip(1));
        Trip other = trip(1);
        other.setId(99L);
        Activity foreign = activity(other.getDays().get(0), 7, 1, null, null);
        when(activityRepository.findById(7L)).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> service.toggleLock(TRIP, 7L, OWNER)).isInstanceOf(AccessDeniedException.class);
        assertThat(foreign.isLocked()).isFalse();
    }

    @Test
    void toggleLockFlipsTheFlag() {
        Trip t = trip(1);
        Activity a = activity(t.getDays().get(0), 1, 1, null, null);
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));

        service.toggleLock(TRIP, 1L, OWNER);
        assertThat(a.isLocked()).isTrue();
        service.toggleLock(TRIP, 1L, OWNER);
        assertThat(a.isLocked()).isFalse();
    }

    @Test
    void saveTransportCreatesThenUpdatesTheSameRecord() {
        Trip t = trip(1);
        Activity a = activity(t.getDays().get(0), 1, 1, null, null);
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));
        TransportForm f = new TransportForm();
        f.setVehicleType(VehicleType.COACH);
        f.setNote(" Phương Trang, ghế 12 ");

        service.saveTransport(TRIP, 1L, OWNER, f);
        Transport first = a.getTransport();
        f.setVehicleType(VehicleType.CAR);
        service.saveTransport(TRIP, 1L, OWNER, f);

        assertThat(a.getTransport()).isSameAs(first);
        assertThat(first.getVehicleType()).isEqualTo(VehicleType.CAR);
        assertThat(first.getNote()).isEqualTo("Phương Trang, ghế 12");
        assertThat(first.getCreatedBy()).isEqualTo(OWNER);
    }

    @Test
    void saveTransportRejectsArrivalBeforeDeparture() {
        Trip t = trip(1);
        Activity a = activity(t.getDays().get(0), 1, 1, null, null);
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));
        TransportForm f = new TransportForm();
        f.setVehicleType(VehicleType.PLANE);
        f.setDepartureTime(LocalDate.of(2026, 11, 1).atTime(10, 0));
        f.setArrivalTime(LocalDate.of(2026, 11, 1).atTime(8, 0));

        assertThatThrownBy(() -> service.saveTransport(TRIP, 1L, OWNER, f)).isInstanceOf(ItineraryRuleException.class);
        assertThat(a.getTransport()).isNull();
    }

    @Test
    void saveTransportRejectsArrivalEqualToDeparture() {
        Trip t = trip(1);
        Activity a = activity(t.getDays().get(0), 1, 1, null, null);
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));
        TransportForm f = new TransportForm();
        f.setVehicleType(VehicleType.CAR);
        f.setDepartureTime(LocalDate.of(2026, 11, 1).atTime(9, 0));
        f.setArrivalTime(LocalDate.of(2026, 11, 1).atTime(9, 0));

        assertThatThrownBy(() -> service.saveTransport(TRIP, 1L, OWNER, f)).isInstanceOf(ItineraryRuleException.class);
        assertThat(a.getTransport()).isNull();
    }

    @Test
    void saveTransportRejectsOverlapWithALockedActivity() {
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        Activity a = activity(day, 1, 1, "12:00", "13:00");
        Activity locked = activity(day, 2, 2, "14:00", "16:00");
        locked.setLocked(true);
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));
        TransportForm f = new TransportForm();
        f.setVehicleType(VehicleType.CAR);
        f.setDepartureTime(LocalDate.of(2026, 11, 1).atTime(14, 30));
        f.setArrivalTime(LocalDate.of(2026, 11, 1).atTime(15, 30));

        assertThatThrownBy(() -> service.saveTransport(TRIP, 1L, OWNER, f))
                .isInstanceOf(ItineraryRuleException.class).hasMessageContaining("Stop 2");
        assertThat(a.getTransport()).isNull();
    }

    @Test
    void saveTransportAllowsTimesNextToALockedActivity() {
        Trip t = trip(1);
        ItineraryDay day = t.getDays().get(0);
        Activity a = activity(day, 1, 1, "12:00", "13:00");
        Activity locked = activity(day, 2, 2, "14:00", "16:00");
        locked.setLocked(true);
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));
        TransportForm f = new TransportForm();
        f.setVehicleType(VehicleType.CAR);
        f.setDepartureTime(LocalDate.of(2026, 11, 1).atTime(13, 0));
        f.setArrivalTime(LocalDate.of(2026, 11, 1).atTime(14, 0));

        service.saveTransport(TRIP, 1L, OWNER, f);
        assertThat(a.getTransport()).isNotNull();
    }

    @Test
    void deleteTransportClearsIt() {
        Trip t = trip(1);
        Activity a = activity(t.getDays().get(0), 1, 1, null, null);
        Transport tr = new Transport();
        tr.setActivity(a);
        a.setTransport(tr);
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));

        service.deleteTransport(TRIP, 1L, OWNER);

        assertThat(a.getTransport()).isNull();
    }

    /** An activity with transport details, loaded as the owner would load it. */
    private Transport transportOfOwnedActivity() {
        Trip t = trip(1);
        Activity a = activity(t.getDays().get(0), 1, 1, null, null);
        Transport tr = new Transport();
        tr.setActivity(a);
        tr.setVehicleType(VehicleType.COACH);
        a.setTransport(tr);
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));
        return tr;
    }

    @Test
    void deleteTransportAlsoDeletesItsFiles() {
        Transport tr = transportOfOwnedActivity();
        tr.setVehiclePhotoPath("bus.jpg");
        tr.setReceiptPath("ticket.pdf");

        service.deleteTransport(TRIP, 1L, OWNER);

        verify(fileStore).delete("bus.jpg");
        verify(fileStore).delete("ticket.pdf");
    }

    @Test
    void attachTransportFileStoresThePhotoAndReplacesTheOldOne() {
        Transport tr = transportOfOwnedActivity();
        tr.setVehiclePhotoPath("old.jpg");
        MockMultipartFile photo = new MockMultipartFile("vehiclePhoto", "xe.JPG", "image/jpeg", new byte[]{1, 2, 3});
        when(fileStore.save(photo)).thenReturn("new.jpg");

        service.attachTransportFile(TRIP, 1L, OWNER, TransportFileKind.VEHICLE_PHOTO, photo);

        assertThat(tr.getVehiclePhotoPath()).isEqualTo("new.jpg");
        verify(fileStore).delete("old.jpg");
    }

    @Test
    void attachTransportFileAcceptsAPdfReceipt() {
        Transport tr = transportOfOwnedActivity();
        MockMultipartFile pdf = new MockMultipartFile("receipt", "ve-tau.pdf", "application/pdf", new byte[]{1});
        when(fileStore.save(pdf)).thenReturn("r.pdf");

        service.attachTransportFile(TRIP, 1L, OWNER, TransportFileKind.RECEIPT, pdf);

        assertThat(tr.getReceiptPath()).isEqualTo("r.pdf");
        assertThat(tr.getVehiclePhotoPath()).isNull();
    }

    @Test
    void attachTransportFileRejectsOtherTypesAndLargeFiles() {
        transportOfOwnedActivity();
        MockMultipartFile exe = new MockMultipartFile("receipt", "virus.exe", "application/octet-stream", new byte[]{1});
        MockMultipartFile fakeJpg = new MockMultipartFile("receipt", "anh.jpg", "text/html", new byte[]{1});
        MockMultipartFile big = new MockMultipartFile("receipt", "big.png", "image/png",
                new byte[(int) ItineraryServiceImpl.MAX_TRANSPORT_FILE_BYTES + 1]);

        for (MockMultipartFile f : List.of(exe, fakeJpg, big)) {
            assertThatThrownBy(() -> service.attachTransportFile(TRIP, 1L, OWNER, TransportFileKind.RECEIPT, f))
                    .isInstanceOf(ItineraryRuleException.class);
        }
        verify(fileStore, never()).save(any());
    }

    @Test
    void attachTransportFileNeedsTransportDetailsFirst() {
        Trip t = trip(1);
        Activity a = activity(t.getDays().get(0), 1, 1, null, null);
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));
        MockMultipartFile photo = new MockMultipartFile("vehiclePhoto", "xe.png", "image/png", new byte[]{1});

        assertThatThrownBy(() -> service.attachTransportFile(TRIP, 1L, OWNER, TransportFileKind.VEHICLE_PHOTO, photo))
                .isInstanceOf(ItineraryRuleException.class);
        verify(fileStore, never()).save(any());
    }

    @Test
    void memberCannotAttachFiles() {
        doThrow(new AccessDeniedException("not owner")).when(permissionService).requireOwner(TRIP, MEMBER);
        MockMultipartFile photo = new MockMultipartFile("vehiclePhoto", "xe.png", "image/png", new byte[]{1});

        assertThatThrownBy(() -> service.attachTransportFile(TRIP, 1L, MEMBER, TransportFileKind.VEHICLE_PHOTO, photo))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(fileStore);
    }

    @Test
    void removeTransportFileDeletesOnlyThatFile() {
        Transport tr = transportOfOwnedActivity();
        tr.setVehiclePhotoPath("bus.jpg");
        tr.setReceiptPath("ticket.pdf");

        service.removeTransportFile(TRIP, 1L, OWNER, TransportFileKind.RECEIPT);

        assertThat(tr.getReceiptPath()).isNull();
        assertThat(tr.getVehiclePhotoPath()).isEqualTo("bus.jpg");
        verify(fileStore).delete("ticket.pdf");
        verify(fileStore, never()).delete("bus.jpg");
    }

    @Test
    void memberCanOpenTheReceipt() {
        Trip t = trip(1);
        Activity a = activity(t.getDays().get(0), 1, 1, null, null);
        Transport tr = new Transport();
        tr.setReceiptPath("ticket.pdf");
        a.setTransport(tr);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));
        Resource body = new ByteArrayResource(new byte[]{1});
        when(fileStore.load("ticket.pdf")).thenReturn(body);

        TransportFile f = service.transportFile(TRIP, 1L, MEMBER, TransportFileKind.RECEIPT);

        verify(permissionService).requireMember(TRIP, MEMBER);
        assertThat(f.resource()).isSameAs(body);
        assertThat(f.contentType()).isEqualTo("application/pdf");
        assertThat(f.fileName()).isEqualTo("receipt.pdf");
    }

    @Test
    void strangerCannotOpenTransportFiles() {
        doThrow(new AccessDeniedException("not a member")).when(permissionService).requireMember(TRIP, 99L);

        assertThatThrownBy(() -> service.transportFile(TRIP, 1L, 99L, TransportFileKind.VEHICLE_PHOTO))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(fileStore);
    }

    @Test
    void missingTransportFileIsNotFound() {
        Trip t = trip(1);
        Activity a = activity(t.getDays().get(0), 1, 1, null, null);
        a.setTransport(new Transport());
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.transportFile(TRIP, 1L, MEMBER, TransportFileKind.VEHICLE_PHOTO))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void listMineIsEmptyWithoutTrips() {
        when(permissionService.activeTripIds(OWNER)).thenReturn(List.of());

        assertThat(service.listMine(OWNER)).isEmpty();
        verifyNoInteractions(tripRepository);
    }

    @Test
    void updateActivityTimeWithCascadeShiftsUnlockedSubsequentStopsAndPreservesLockedStops() {
        Trip t = trip(1);
        ItineraryDay d = t.getDays().get(0);
        Activity a1 = activity(d, 1L, 1, "08:00", "09:30");
        Activity a2 = activity(d, 2L, 2, "10:00", "11:30");
        Activity a3Locked = activity(d, 3L, 3, "15:00", "16:30");
        a3Locked.setLocked(true);
        Activity a4 = activity(d, 4L, 4, "17:00", "18:30");

        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a1));

        // Push Stop 1 later by +90 minutes (08:00-09:30 -> 09:30-11:00) with cascadeBelow=true
        int updated = service.updateActivityTime(TRIP, 1L, OWNER, LocalTime.of(9, 30), LocalTime.of(11, 0), true);

        assertThat(updated).isEqualTo(2); // a2 and a4 shifted; a3Locked untouched
        assertThat(a1.getStartTime()).isEqualTo(LocalTime.of(9, 30));
        assertThat(a1.getEndTime()).isEqualTo(LocalTime.of(11, 0));
        // a2 keeps its 90-min duration and shifts forward by 90 minutes (10:00 -> 11:30 .. 13:00)
        assertThat(a2.getStartTime()).isEqualTo(LocalTime.of(11, 30));
        assertThat(a2.getEndTime()).isEqualTo(LocalTime.of(13, 0));
        // a3Locked stays strictly fixed at 15:00-16:30
        assertThat(a3Locked.getStartTime()).isEqualTo(LocalTime.of(15, 0));
        assertThat(a3Locked.getEndTime()).isEqualTo(LocalTime.of(16, 30));
        // a4 shifts by +90m to 18:30-20:00 while preserving its 90-min duration
        assertThat(a4.getStartTime()).isEqualTo(LocalTime.of(18, 30));
        assertThat(a4.getEndTime()).isEqualTo(LocalTime.of(20, 0));
    }

    @Test
    void cascadePastEndOfDayNeverClampsTo2355AndSupportsShortenMoveNextDayAndDropChoices() {
        Trip t = trip(2);
        ItineraryDay d1 = t.getDays().get(0);
        ItineraryDay d2 = t.getDays().get(1);
        Activity a1 = activity(d1, 1L, 1, "18:00", "20:00");
        Activity a2 = activity(d1, 2L, 2, "20:30", "22:00");
        Activity a3 = activity(d1, 3L, 3, "22:15", "23:15");
        activity(d2, 4L, 1, "09:00", "10:30");

        ownerOf(t);
        when(activityRepository.findById(2L)).thenReturn(Optional.of(a2));

        // 1. Default REJECT policy throws DAY_OVERFLOW instead of clamping a3 to 23:30-23:55 on top of a2 (23:45)!
        assertThatThrownBy(() -> service.updateActivityTime(
                TRIP, 2L, OWNER, LocalTime.of(20, 30), LocalTime.of(23, 45), true,
                ItineraryService.OverflowPolicy.REJECT))
                .isInstanceOf(ItineraryRuleException.class)
                .hasMessageStartingWith("DAY_OVERFLOW:");

        // 2. Single-stop save (cascadeBelow=false) ALSO rejects overlapping Stop 3 (22:15-23:15)
        assertThatThrownBy(() -> service.updateActivityTime(
                TRIP, 2L, OWNER, LocalTime.of(20, 30), LocalTime.of(23, 0), false))
                .isInstanceOf(ItineraryRuleException.class)
                .hasMessageContaining("chồng giờ");

        // 3. SHORTEN_DURATION fits Stop 3 after 22:50..23:55 cleanly with zero overlap
        service.updateActivityTime(
                TRIP, 2L, OWNER, LocalTime.of(20, 30), LocalTime.of(22, 45), true,
                ItineraryService.OverflowPolicy.SHORTEN_DURATION);
        assertThat(a2.getEndTime()).isEqualTo(LocalTime.of(22, 45));
        assertThat(a3.getStartTime()).isAfterOrEqualTo(LocalTime.of(22, 45));
        assertThat(a3.getEndTime()).isBeforeOrEqualTo(LocalTime.of(23, 55));
        assertThat(a3.getEndTime()).isAfter(a3.getStartTime());

        // 4. MOVE_NEXT_DAY moves overflowed Stop 3 to Day 2 cleanly when Stop 2 ends at 23:45
        service.updateActivityTime(
                TRIP, 2L, OWNER, LocalTime.of(20, 30), LocalTime.of(23, 45), true,
                ItineraryService.OverflowPolicy.MOVE_NEXT_DAY);
        assertThat(d1.getActivities()).containsExactly(a1, a2);
        assertThat(d2.getActivities()).contains(a3);
        assertThat(a3.getEndTime()).isAfter(a3.getStartTime());
    }

    // ---- UC044: real places for the meal / overnight cards ----

    private static Activity slot(ItineraryDay day, long id, int seq, ActivityType type, String name) {
        Activity a = activity(day, id, seq, null, null);
        a.setActivityType(type);
        a.setPlaceName(name);
        a.setEstimatedCost(new BigDecimal("560000"));
        return a;
    }

    @Test
    void editingAMealCardKeepsItAMealCard() {
        Trip t = trip(1);
        Activity lunch = slot(t.getDays().get(0), 2L, 1, ActivityType.MEAL, "Ăn trưa");
        ownerOf(t);
        when(activityRepository.findById(2L)).thenReturn(Optional.of(lunch));
        ActivityForm f = new ActivityForm();
        f.setPlaceName("Ăn trưa");
        f.setStartTime(LocalTime.of(11, 30));
        f.setEndTime(LocalTime.of(12, 30));
        f.setEstimatedCost(new BigDecimal("600000"));

        service.updateActivity(TRIP, 2L, OWNER, f);

        assertThat(lunch.getActivityType()).isEqualTo(ActivityType.MEAL);
        assertThat(lunch.getEstimatedCost()).isEqualByComparingTo("600000");
    }

    // ---- W13-2.3: preview, highlight and undo of a time change ----

    @Test
    void previewListsTheStopsThatWouldMoveAndTheLockedOnesThatKeepTheirTime() {
        Trip t = trip(1);
        ItineraryDay d = t.getDays().get(0);
        activity(d, 1L, 1, "08:00", "09:30");
        activity(d, 2L, 2, "10:00", "11:30");
        activity(d, 3L, 3, "15:00", "16:30").setLocked(true);
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(d.getActivities().get(0)));

        com.vietmate.itinerary.dto.TimeChange.Preview p =
                service.previewActivityTime(TRIP, 1L, OWNER, LocalTime.of(9, 0), LocalTime.of(10, 30), true);

        assertThat(p.ok()).isTrue();
        assertThat(p.shifts()).extracting(com.vietmate.itinerary.dto.TimeChange.Shift::activityId).containsExactly(1L, 2L);
        com.vietmate.itinerary.dto.TimeChange.Shift moved = p.shifts().get(1);
        assertThat(moved.oldStart()).isEqualTo(LocalTime.of(10, 0));
        assertThat(moved.newStart()).isEqualTo(LocalTime.of(11, 0));
        assertThat(moved.label()).isEqualTo("+1 giờ");
        assertThat(p.kept()).containsExactly("Stop 3");
    }

    @Test
    void previewReturnsTheRuleErrorInsteadOfThrowing() {
        Trip t = trip(1);
        ItineraryDay d = t.getDays().get(0);
        activity(d, 1L, 1, "08:00", "09:30");
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(d.getActivities().get(0)));

        com.vietmate.itinerary.dto.TimeChange.Preview p =
                service.previewActivityTime(TRIP, 1L, OWNER, LocalTime.of(10, 0), LocalTime.of(9, 0), true);

        assertThat(p.ok()).isFalse();
        assertThat(p.error()).isNotBlank();
        assertThat(p.shifts()).isEmpty();
    }

    @Test
    void restoreTimesPutsBackTheTimesAndOrderOfTheSnapshot() {
        Trip t = trip(1);
        ItineraryDay d = t.getDays().get(0);
        Activity a1 = activity(d, 1L, 1, "08:00", "09:30");
        Activity a2 = activity(d, 2L, 2, "10:00", "11:30");
        ownerOf(t);
        when(activityRepository.findById(1L)).thenReturn(Optional.of(a1));
        List<com.vietmate.itinerary.dto.TimeChange.Snapshot> before = service.timeSnapshot(TRIP, OWNER);

        service.updateActivityTime(TRIP, 1L, OWNER, LocalTime.of(9, 0), LocalTime.of(10, 30), true);
        assertThat(a2.getStartTime()).isEqualTo(LocalTime.of(11, 0));

        service.restoreTimes(TRIP, OWNER, before);

        assertThat(a1.getStartTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(a1.getEndTime()).isEqualTo(LocalTime.of(9, 30));
        assertThat(a2.getStartTime()).isEqualTo(LocalTime.of(10, 0));
        assertThat(a2.getSequence()).isEqualTo((short) 2);
    }

    @Test
    void restoreTimesIsRefusedWhenAnActivityOfTheSnapshotWasDeleted() {
        Trip t = trip(1);
        ItineraryDay d = t.getDays().get(0);
        activity(d, 1L, 1, "08:00", "09:30");
        ownerOf(t);
        List<com.vietmate.itinerary.dto.TimeChange.Snapshot> before = List.of(
                new com.vietmate.itinerary.dto.TimeChange.Snapshot(99L, d.getId(), (short) 1,
                        LocalTime.of(8, 0), LocalTime.of(9, 0), "Gone", false));

        assertThatThrownBy(() -> service.restoreTimes(TRIP, OWNER, before))
                .isInstanceOf(ItineraryRuleException.class);
    }

    @Test
    void restoreTimesIsOnlyForTheTripOwner() {
        doThrow(new AccessDeniedException("owner only")).when(permissionService).requireOwner(TRIP, MEMBER);

        assertThatThrownBy(() -> service.restoreTimes(TRIP, MEMBER, List.of()))
                .isInstanceOf(AccessDeniedException.class);
    }
}
