package com.vietmate.itinerary.service;

import com.vietmate.itinerary.dto.PublishForm;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Transport;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.itinerary.service.impl.TripPublishServiceImpl;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.TripCriteria;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.TripCriteriaService;
import com.vietmate.member.service.TripPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDate;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TripPublishServiceImplTest {

    private static final Long OWNER = 1L;
    private static final Long OTHER = 2L;
    private static final Long TRIP = 10L;

    @Mock TripRepository tripRepository;
    @Mock TripPermissionService permissionService;
    @Mock TripCriteriaService criteriaService;
    @Mock CurrentUserService currentUserService;

    private TripPublishServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new TripPublishServiceImpl(tripRepository, permissionService, criteriaService, currentUserService);
    }

    private static Trip trip(LocalDate start) {
        Trip t = new Trip();
        t.setId(TRIP);
        t.setOwnerId(OWNER);
        t.setTitle("Đà Lạt");
        t.setDestination("Đà Lạt");
        t.setPartySize((byte) 5);
        t.setStartDate(start);
        t.setEndDate(start.plusDays(1));
        return t;
    }

    private void verified(boolean verified) {
        when(currentUserService.brief(OWNER)).thenReturn(new UserBrief(OWNER, "an", "An", "an@vietmate.vn", null, verified));
    }

    private static PublishForm form() {
        PublishForm f = new PublishForm();
        f.setOpenSlots(3);
        return f;
    }

    @Test
    void verifiedOwnerPublishesAndTheDraftBecomesATrip() {
        Trip t = trip(LocalDate.now().plusDays(5));
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(t));
        verified(true);
        when(criteriaService.findOrNew(TRIP)).thenReturn(new TripCriteria(TRIP));

        service.publish(TRIP, OWNER, form());

        assertThat(t.isPublished()).isTrue();
        assertThat(t.getPublishedAt()).isNotNull();
        assertThat(t.getStatus()).isEqualTo(TripStatus.UPCOMING);
        ArgumentCaptor<TripCriteria> saved = ArgumentCaptor.forClass(TripCriteria.class);
        verify(criteriaService).save(saved.capture());
        assertThat(saved.getValue().getOpenSlots()).isEqualTo((byte) 3);
        assertThat(saved.getValue().getGender()).isEqualTo("ANY");
    }

    @Test
    void anUndatedItineraryNeedsAStartDateAndGetsItsDatesWhenPublished() {
        Trip t = new Trip();
        t.setId(TRIP);
        t.setOwnerId(OWNER);
        t.setPartySize((byte) 5);
        t.setDayCount((byte) 3);
        t.addDay(new ItineraryDay(1, null));
        t.addDay(new ItineraryDay(2, null));
        t.addDay(new ItineraryDay(3, null));
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(t));
        verified(true);

        assertThatThrownBy(() -> service.publish(TRIP, OWNER, form())).isInstanceOf(ItineraryRuleException.class)
                .hasMessageContaining("ngày đi");

        when(criteriaService.findOrNew(TRIP)).thenReturn(new TripCriteria(TRIP));
        PublishForm f = form();
        LocalDate start = LocalDate.now().plusDays(10);
        f.setStartDate(start);
        service.publish(TRIP, OWNER, f);

        assertThat(t.getStartDate()).isEqualTo(start);
        assertThat(t.getEndDate()).isEqualTo(start.plusDays(2));
        assertThat(t.getDays()).extracting(ItineraryDay::getDate).containsExactly(start, start.plusDays(1), start.plusDays(2));
        assertThat(t.isPublished()).isTrue();
    }

    @Test
    void openSlotsCannotExceedRemainingSeats() {
        Trip t = trip(LocalDate.now().plusDays(5));
        t.setPartySize((byte) 4);
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(t));
        when(permissionService.activeMemberCount(TRIP)).thenReturn(2L);
        verified(true);

        PublishForm f = form();
        f.setOpenSlots(3); // only 4 - 2 = 2 free seats

        assertThatThrownBy(() -> service.publish(TRIP, OWNER, f))
                .isInstanceOf(ItineraryRuleException.class)
                .hasMessageContaining("1 đến 2");
        assertThat(t.isPublished()).isFalse();
        verify(criteriaService, never()).save(any());
    }

    @Test
    void unverifiedAccountCannotPublish() {
        Trip t = trip(LocalDate.now().plusDays(5));
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(t));
        verified(false);

        assertThatThrownBy(() -> service.publish(TRIP, OWNER, form())).isInstanceOf(ItineraryRuleException.class);
        assertThat(t.isPublished()).isFalse();
        verify(criteriaService, never()).save(any());
    }

    @Test
    void aStartedTripCannotBePublished() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip(LocalDate.now())));
        verified(true);

        assertThatThrownBy(() -> service.publish(TRIP, OWNER, form())).isInstanceOf(ItineraryRuleException.class);
    }

    @Test
    void reversedAgeRangeIsRefused() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip(LocalDate.now().plusDays(5))));
        verified(true);
        PublishForm f = form();
        f.setMinAge(40);
        f.setMaxAge(20);

        assertThatThrownBy(() -> service.publish(TRIP, OWNER, f)).isInstanceOf(ItineraryRuleException.class);
    }

    @Test
    void onlyTheOwnerPublishes() {
        doThrow(new AccessDeniedException("no")).when(permissionService).requireOwner(TRIP, OTHER);

        assertThatThrownBy(() -> service.publish(TRIP, OTHER, form())).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void unpublishKeepsTheTripStatus() {
        Trip t = trip(LocalDate.now().plusDays(5));
        t.setPublished(true);
        t.setStatus(TripStatus.UPCOMING);
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(t));

        service.unpublish(TRIP, OWNER);

        assertThat(t.isPublished()).isFalse();
        assertThat(t.getStatus()).isEqualTo(TripStatus.UPCOMING);
    }

    @Test
    void shareLinkStoresOnlyTheHash() {
        Trip t = trip(LocalDate.now().plusDays(5));
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(t));

        String token = service.createShareLink(TRIP, OWNER);

        verify(permissionService).requireMember(TRIP, OWNER);
        assertThat(token).isNotBlank();
        assertThat(t.getShareTokenHash()).isNotEqualTo(token).hasSize(64);
    }

    @Test
    void unknownShareLinkIsNotFound() {
        when(tripRepository.findByShareTokenHash(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.viewShared("nope")).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void copyOfAPublicTripIsADraftOfTheUserWithoutBookings() {
        Trip source = trip(LocalDate.now().minusDays(3));
        source.setPublished(true);
        ItineraryDay day = new ItineraryDay(1, source.getStartDate());
        source.addDay(day);
        Activity a = new Activity();
        a.setSequence((short) 1);
        a.setPlaceName("Hồ Xuân Hương");
        a.setLocked(true);
        a.setTransport(new Transport());
        day.addActivity(a);
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(source));
        when(tripRepository.save(any(Trip.class))).thenAnswer(i -> {
            Trip saved = i.getArgument(0);
            saved.setId(99L);
            return saved;
        });

        Long id = service.copy(TRIP, OTHER);

        assertThat(id).isEqualTo(99L);
        verify(permissionService).addOwner(99L, OTHER);
        ArgumentCaptor<Trip> copy = ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(copy.capture());
        Trip c = copy.getValue();
        assertThat(c.getOwnerId()).isEqualTo(OTHER);
        assertThat(c.getStatus()).isEqualTo(TripStatus.DRAFT);
        assertThat(c.getCopiedFromTripId()).isEqualTo(TRIP);
        // UC050: the copy keeps the number of days but has no travel dates until it is published (UC046)
        assertThat(c.getStartDate()).isNull();
        assertThat(c.getEndDate()).isNull();
        assertThat(c.getDays().get(0).getDate()).isNull();
        assertThat(c.getDayCount()).isEqualTo(source.getDayCount());
        Activity copied = c.getDays().get(0).getActivities().get(0);
        assertThat(copied.getPlaceName()).isEqualTo("Hồ Xuân Hương");
        assertThat(copied.isLocked()).isFalse();
        assertThat(copied.getTransport()).isNull();
    }

    @Test
    void aPrivateTripCannotBeCopiedByAStranger() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip(LocalDate.now().plusDays(5))));
        when(permissionService.isActiveMember(TRIP, OTHER)).thenReturn(false);

        assertThatThrownBy(() -> service.copy(TRIP, OTHER)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aRecommendedTripIsCopiedByAStrangerWithoutTheMemberCheck() {
        // UC050 from a recommended trip (UC117): the history module checked the trip is a visible recommended trip
        Trip source = trip(LocalDate.now().minusDays(10));
        ItineraryDay d1 = new ItineraryDay(1, source.getStartDate());
        Activity sight = new Activity();
        sight.setPlaceName("Chợ Đà Lạt");
        sight.setActivityType(com.vietmate.itinerary.entity.ActivityType.PLACE);
        sight.setDetails("Gặp Lan ở cổng, số 0901234567");
        Activity lunch = new Activity();
        lunch.setPlaceName("Ăn trưa");
        lunch.setActivityType(com.vietmate.itinerary.entity.ActivityType.MEAL);
        lunch.setDetails("120.000 – 180.000 đ / người");
        d1.addActivity(sight);
        d1.addActivity(lunch);
        source.addDay(d1);
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(source));
        when(tripRepository.save(any(Trip.class))).thenAnswer(i -> {
            Trip saved = i.getArgument(0);
            saved.setId(98L);
            return saved;
        });

        Long id = service.copyRecommended(TRIP, OTHER);

        assertThat(id).isEqualTo(98L);
        verify(permissionService).addOwner(98L, OTHER);
        verify(permissionService, never()).isActiveMember(TRIP, OTHER);
        // the private note of the group does not go to another person, the price range of a card does
        org.mockito.ArgumentCaptor<Trip> copy = org.mockito.ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(copy.capture());
        assertThat(copy.getValue().getDays().get(0).getActivities()).extracting(Activity::getDetails)
                .containsExactly(null, "120.000 – 180.000 đ / người");
    }
}
