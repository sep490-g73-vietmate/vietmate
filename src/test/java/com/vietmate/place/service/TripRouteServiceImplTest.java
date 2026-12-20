package com.vietmate.place.service;

import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceSummary;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.dto.TripRouteView;
import com.vietmate.place.service.impl.TripRouteServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TripRouteServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long USER = 1L;

    @Mock TripRepository tripRepository;
    @Mock TripPermissionService permissionService;
    @Mock PlaceService placeService;

    private TripRouteServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new TripRouteServiceImpl(tripRepository, permissionService, placeService);
    }

    private static Trip sampleTrip() {
        Trip t = new Trip();
        t.setId(TRIP);
        t.setTitle("Đà Lạt 2N1Đ");
        t.setDestination("Đà Lạt");
        t.setStatus(TripStatus.UPCOMING);
        t.setStartDate(LocalDate.of(2026, 11, 1));
        t.setEndDate(LocalDate.of(2026, 11, 2));

        ItineraryDay day1 = new ItineraryDay(1, LocalDate.of(2026, 11, 1));
        day1.setId(100L);
        day1.addActivity(stop(1, "Hồ Xuân Hương", "11.9416", "108.4383", LocalTime.of(8, 0), LocalTime.of(9, 30)));
        day1.addActivity(stop(2, "Quảng trường Lâm Viên", "11.9404", "108.4428", LocalTime.of(9, 45), LocalTime.of(10, 30)));
        day1.addActivity(stop(3, "Ga Đà Lạt", "11.9419", "108.4583", LocalTime.of(10, 45), LocalTime.of(12, 0)));
        Activity unpinned = new Activity();
        unpinned.setSequence((short) 4);
        unpinned.setPlaceName("Quán ăn tự chọn");
        day1.addActivity(unpinned);

        ItineraryDay day2 = new ItineraryDay(2, LocalDate.of(2026, 11, 2));
        day2.setId(101L);
        day2.addActivity(stop(1, "Đồi chè Cầu Đất", "11.8321", "108.5673", LocalTime.of(7, 0), LocalTime.of(9, 0)));

        t.addDay(day1);
        t.addDay(day2);
        return t;
    }

    private static Activity stop(int seq, String name, String lat, String lng, LocalTime start, LocalTime end) {
        Activity a = new Activity();
        a.setSequence((short) seq);
        a.setPlaceName(name);
        a.setLatitude(new BigDecimal(lat));
        a.setLongitude(new BigDecimal(lng));
        a.setStartTime(start);
        a.setEndTime(end);
        return a;
    }

    @Test
    @DisplayName("DEF-28: a stop with an address in another province keeps its own coordinates")
    void stopOutsideTheDestinationIsNotMovedOntoIt() {
        Trip t = sampleTrip();
        Activity station = stop(1, "Bến xe Mỹ Đình", "21.0284", "105.7782", LocalTime.of(20, 0), LocalTime.of(21, 0));
        station.setAddress("Bến xe Mỹ Đình, Hà Nội");
        ItineraryDay day3 = new ItineraryDay(3, LocalDate.of(2026, 11, 3));
        day3.setId(102L);
        day3.addActivity(station);
        t.addDay(day3);
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(t));

        TripRouteView view = service.dayRoute(TRIP, USER, 3, TravelMode.DRIVE);

        assertThat(view.stops()).hasSize(1);
        assertThat(view.stops().get(0).latitude()).isEqualTo(21.0284);
        assertThat(station.getLatitude()).isEqualByComparingTo("21.0284");
        verify(placeService, never()).search(any());
        assertThat(TripRouteServiceImpl.addressOutside("Hồ Xuân Hương, Đà Lạt", "đà lạt")).isFalse();
        assertThat(TripRouteServiceImpl.addressOutside(null, "Đà Lạt")).isFalse();
    }

    @Test
    @DisplayName("DEF-112: a stop in another province is not matched with a place of a third province")
    void stopOutsideTheDestinationIsOnlyMatchedInItsOwnCity() {
        Trip t = sampleTrip();
        Activity station = stop(1, "Bến xe Mỹ Đình", "0", "0", LocalTime.of(20, 0), LocalTime.of(21, 0));
        station.setLatitude(null);
        station.setLongitude(null);
        station.setAddress("Bến xe Mỹ Đình, Hà Nội");
        ItineraryDay day3 = new ItineraryDay(3, LocalDate.of(2026, 11, 3));
        day3.setId(102L);
        day3.addActivity(station);
        t.addDay(day3);
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(t));
        when(placeService.available()).thenReturn(true);
        when(placeService.search(any())).thenReturn(List.of(
                new PlaceSummary("a", "Bến xe khách Nam Định", "Điện Biên, Nam Định", new LatLng(20.4359, 106.15), null, null, null, null, null),
                new PlaceSummary("b", "Bến xe Mỹ Đình", "20 Phạm Hùng, Hà Nội", new LatLng(21.0284, 105.7782), null, null, null, null, null)));

        service.dayRoute(TRIP, USER, 3, TravelMode.DRIVE);

        assertThat(station.getLatitude()).isEqualByComparingTo("21.0284");
    }

    @Test
    @DisplayName("UC058 Main Flow: computes route legs, distances, travel times, and polylines for selected day")
    void computesLegsAndTotalsForDay() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(sampleTrip()));
        when(placeService.available()).thenReturn(true);
        when(placeService.route(new LatLng(11.9416, 108.4383), new LatLng(11.9404, 108.4428), TravelMode.TWO_WHEELER))
                .thenReturn(Optional.of(new RouteInfo(1200, 4, "poly-1", TravelMode.TWO_WHEELER)));
        when(placeService.route(new LatLng(11.9404, 108.4428), new LatLng(11.9419, 108.4583), TravelMode.TWO_WHEELER))
                .thenReturn(Optional.of(new RouteInfo(2300, 7, "poly-2", TravelMode.TWO_WHEELER)));

        TripRouteView view = service.dayRoute(TRIP, USER, 1, TravelMode.TWO_WHEELER);

        verify(permissionService).requireMember(TRIP, USER);
        assertThat(view.selectedDay()).isEqualTo(1);
        assertThat(view.mode()).isEqualTo(TravelMode.TWO_WHEELER);
        assertThat(view.days()).hasSize(2);
        assertThat(view.stops()).extracting(TripRouteView.Stop::name)
                .containsExactly("Hồ Xuân Hương", "Quảng trường Lâm Viên", "Ga Đà Lạt");
        assertThat(view.missingPoints()).isEqualTo(1);
        assertThat(view.legs()).hasSize(2);
        assertThat(view.legs().get(0).encodedPolyline()).isEqualTo("poly-1");
        assertThat(view.legs().get(0).straightLine()).isFalse();
        assertThat(view.totalDistanceMeters()).isEqualTo(3500);
        assertThat(view.totalDurationMinutes()).isEqualTo(11);
        assertThat(view.totalDistanceText()).isEqualTo("3,5 km");
        assertThat(view.totalDurationText()).isEqualTo("11 phút");
        assertThat(view.warnings()).isEmpty();
        assertThat(view.mapsError()).isNull();
    }

    @Test
    @DisplayName("UC058 Alternate Flow 3a (MSG79): when no road route exists between two stops, falls back to straight line with MSG79")
    void straightLineFallbackWhenNoRoadRoute() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(sampleTrip()));
        when(placeService.available()).thenReturn(true);
        when(placeService.route(new LatLng(11.9416, 108.4383), new LatLng(11.9404, 108.4428), TravelMode.DRIVE))
                .thenReturn(Optional.empty());
        when(placeService.route(new LatLng(11.9404, 108.4428), new LatLng(11.9419, 108.4583), TravelMode.DRIVE))
                .thenReturn(Optional.of(new RouteInfo(2300, 7, "poly-2", TravelMode.DRIVE)));

        TripRouteView view = service.dayRoute(TRIP, USER, null, null);

        assertThat(view.legs()).hasSize(2);
        assertThat(view.legs().get(0).straightLine()).isTrue();
        assertThat(view.legs().get(0).warning())
                .isEqualTo("Không tìm thấy đường bộ giữa Hồ Xuân Hương và Quảng trường Lâm Viên.");
        assertThat(view.warnings())
                .containsExactly("Không tìm thấy đường bộ giữa Hồ Xuân Hương và Quảng trường Lâm Viên.");
        assertThat(view.legs().get(1).straightLine()).isFalse();
        assertThat(view.totalDistanceMeters()).isEqualTo(2300);
    }

    @Test
    @DisplayName("UC058 Alternate Flow 3b (MSG08): when Google Maps fails, sets mapsError and still returns stops")
    void googleMapsFailureStillShowsStops() {
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(sampleTrip()));
        when(placeService.available()).thenReturn(true);
        when(placeService.route(any(), any(), eq(TravelMode.DRIVE)))
                .thenThrow(new PlaceRuleException("Không lấy được dữ liệu từ Google Maps lúc này. Vui lòng thử lại sau."));

        TripRouteView view = service.dayRoute(TRIP, USER, 1, TravelMode.DRIVE);

        assertThat(view.stops()).hasSize(3);
        assertThat(view.legs()).isEmpty();
        assertThat(view.mapsError()).contains("Google Maps");
    }

    @Test
    @DisplayName("Non-members cannot view the trip route")
    void nonMemberRejected() {
        doThrow(new AccessDeniedException("no")).when(permissionService).requireMember(TRIP, 99L);

        assertThatThrownBy(() -> service.dayRoute(TRIP, 99L, 1, TravelMode.DRIVE))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(tripRepository);
    }
}

