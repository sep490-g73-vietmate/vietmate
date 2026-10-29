package com.vietmate.place.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.dto.MemberLocation;
import com.vietmate.place.dto.TripMapView;
import com.vietmate.place.entity.LocationShare;
import com.vietmate.place.repository.LocationShareRepository;
import com.vietmate.place.service.impl.LiveLocationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LiveLocationServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long ME = 1L;
    private static final Long FRIEND = 2L;
    private static final Long LEFT = 3L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 2, 9, 0);

    @Mock LocationShareRepository shareRepository;
    @Mock TripRepository tripRepository;
    @Mock TripPermissionService permissionService;
    @Mock UserRepository userRepository;

    private LiveLocationServiceImpl service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        service = new LiveLocationServiceImpl(shareRepository, tripRepository, permissionService, userRepository, clock);
    }

    private static Trip trip(TripStatus status) {
        Trip t = new Trip();
        t.setId(TRIP);
        t.setTitle("Đà Lạt");
        t.setDestination("Đà Lạt");
        t.setStatus(status);
        ItineraryDay day = new ItineraryDay(1, LocalDate.of(2026, 11, 2));
        Activity withPoint = new Activity();
        withPoint.setSequence((short) 1);
        withPoint.setPlaceName("Hồ Xuân Hương");
        withPoint.setLatitude(new BigDecimal("11.9416"));
        withPoint.setLongitude(new BigDecimal("108.4383"));
        Activity noPoint = new Activity();
        noPoint.setSequence((short) 2);
        noPoint.setPlaceName("Nhà bạn");
        day.addActivity(withPoint);
        day.addActivity(noPoint);
        t.addDay(day);
        return t;
    }

    private static LocationShare share(Long userId, LocalDateTime at) {
        LocationShare s = new LocationShare(TRIP, userId);
        s.moveTo(new BigDecimal("11.9400000"), new BigDecimal("108.4400000"));
        s.setUpdatedAt(at);
        return s;
    }

    private static User user(Long id, String name) {
        User u = new User("u" + id + "@vm.vn", "u" + id, name, "x");
        u.setId(id);
        return u;
    }

    @Test
    void mapShowsOnlyStopsWithCoordinates() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip(TripStatus.ONGOING)));
        when(shareRepository.findByTripIdAndUserId(TRIP, ME)).thenReturn(Optional.empty());

        TripMapView view = service.map(TRIP, ME);

        assertThat(view.stops()).extracting(TripMapView.Stop::name).containsExactly("Hồ Xuân Hương");
        assertThat(view.missingPoints()).isEqualTo(1);
        assertThat(view.liveAllowed()).isTrue();
        assertThat(view.sharing()).isFalse();
    }

    @Test
    void nonMembersSeeNothing() {
        doThrow(new AccessDeniedException("no")).when(permissionService).requireMember(TRIP, 99L);

        assertThatThrownBy(() -> service.map(TRIP, 99L)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.locations(TRIP, 99L)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.share(TRIP, 99L, 11.9, 108.4)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(shareRepository);
    }

    @Test
    void sharingNeedsAnOngoingTrip() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip(TripStatus.UPCOMING)));

        assertThatThrownBy(() -> service.share(TRIP, ME, 11.9, 108.4))
                .isInstanceOf(PlaceRuleException.class)
                .hasMessageContaining("đang diễn ra");
        verify(shareRepository, never()).save(any());
    }

    @Test
    void sharingRejectsInvalidPoints() {
        assertThatThrownBy(() -> service.share(TRIP, ME, 91, 108.4)).isInstanceOf(PlaceRuleException.class);
        assertThatThrownBy(() -> service.share(TRIP, ME, Double.NaN, 108.4)).isInstanceOf(PlaceRuleException.class);
    }

    @Test
    void sharingKeepsOnlyTheLatestPosition() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip(TripStatus.ONGOING)));
        LocationShare existing = share(ME, NOW.minusHours(1));
        existing.setActive(false);
        when(shareRepository.findByTripIdAndUserId(TRIP, ME)).thenReturn(Optional.of(existing));

        service.share(TRIP, ME, 11.95, 108.45);

        ArgumentCaptor<LocationShare> saved = ArgumentCaptor.forClass(LocationShare.class);
        verify(shareRepository).save(saved.capture());
        assertThat(saved.getValue()).isSameAs(existing);
        assertThat(existing.isActive()).isTrue();
        assertThat(existing.getLatitude()).isEqualByComparingTo("11.95");
        assertThat(existing.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void stopTurnsSharingOff() {
        LocationShare existing = share(ME, NOW);
        when(shareRepository.findByTripIdAndUserId(TRIP, ME)).thenReturn(Optional.of(existing));

        service.stop(TRIP, ME);

        assertThat(existing.isActive()).isFalse();
        verify(shareRepository).save(existing);
    }

    @Test
    void locationsMarkOldPositionsAndHideMembersWhoLeft() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip(TripStatus.ONGOING)));
        when(shareRepository.findByTripIdAndActiveTrue(TRIP)).thenReturn(List.of(
                share(ME, NOW.minusMinutes(1)), share(FRIEND, NOW.minusMinutes(20)), share(LEFT, NOW)));
        when(permissionService.isActiveMember(TRIP, FRIEND)).thenReturn(true);
        when(permissionService.isActiveMember(TRIP, LEFT)).thenReturn(false);
        when(userRepository.findAllById(List.of(ME, FRIEND))).thenReturn(List.of(user(ME, "An"), user(FRIEND, "Bình")));

        List<MemberLocation> list = service.locations(TRIP, ME);

        assertThat(list).extracting(MemberLocation::name).containsExactly("An", "Bình");
        assertThat(list.get(0).me()).isTrue();
        assertThat(list.get(0).stale()).isFalse();
        assertThat(list.get(1).stale()).isTrue();
    }

    @Test
    void noPositionsOnceTheTripIsOver() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip(TripStatus.COMPLETED)));

        assertThat(service.locations(TRIP, ME)).isEmpty();
        verify(shareRepository, never()).findByTripIdAndActiveTrue(any());
    }
}
