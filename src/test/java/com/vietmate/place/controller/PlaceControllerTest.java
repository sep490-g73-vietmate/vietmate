package com.vietmate.place.controller;

import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceDetail;
import com.vietmate.place.dto.PlaceSummary;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.dto.TripRouteView;
import com.vietmate.place.entity.Place;
import com.vietmate.place.entity.PlaceSource;
import com.vietmate.place.repository.PlaceRepository;
import com.vietmate.place.service.PlaceService;
import com.vietmate.place.service.TripRouteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlaceControllerTest {

    @Mock PlaceService placeService;
    @Mock ItineraryService itineraryService;
    @Mock CurrentUserService currentUserService;
    @Mock PlaceRepository placeRepository;
    @Mock TripRouteService tripRouteService;

    private PlaceController placeController;
    private TripRouteController tripRouteController;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        placeController = new PlaceController(placeService, itineraryService, currentUserService, placeRepository, "browser-key-1");
        tripRouteController = new TripRouteController(tripRouteService, currentUserService, "browser-key-1");
        auth = new UsernamePasswordAuthenticationToken("an@vietmate.vn", "pw");
    }

    @Test
    @DisplayName("UC031: search populates results and selected trip/day context")
    void searchPopulatesResults() {
        when(placeService.available()).thenReturn(true);
        PlaceSummary summary = new PlaceSummary("ChIJ1234567890", "Hồ Xuân Hương", "Đà Lạt",
                new LatLng(11.9416, 108.4383), 4.7, 500, "Điểm tham quan", true, "OPERATIONAL");
        when(placeService.search(any())).thenReturn(List.of(summary));

        Model model = new ConcurrentModel();
        String view = placeController.search("Hồ Xuân Hương", null, null, null, null, null, 10L, 100L, null, model);

        assertThat(view).isEqualTo("place/search");
        assertThat(model.getAttribute("results")).isEqualTo(List.of(summary));
        assertThat(model.getAttribute("selectedTripId")).isEqualTo(10L);
        assertThat(model.getAttribute("selectedDayId")).isEqualTo(100L);
    }

    @Test
    @DisplayName("UC031: details loads PlaceDetail into model")
    void detailsPopulatesPlace() {
        PlaceDetail detail = new PlaceDetail("ChIJ1234567890", "Hồ Xuân Hương", "Đà Lạt",
                new LatLng(11.9416, 108.4383), 4.7, 500, "Điểm tham quan", true, "OPERATIONAL",
                "0263 123 456", "https://dalat.vn", "https://maps.google.com", "PRICE_LEVEL_FREE", "Hồ trung tâm", List.of());
        when(placeService.details("ChIJ1234567890")).thenReturn(Optional.of(detail));

        Model model = new ConcurrentModel();
        String view = placeController.details("ChIJ1234567890", 10L, 100L, null, model);

        assertThat(view).isEqualTo("place/detail");
        assertThat(model.getAttribute("place")).isEqualTo(detail);
    }

    @Test
    @DisplayName("UC031 & UC032: addToItinerary caches Place in repository and adds Activity with coordinates")
    void addToItineraryCachesPlaceAndAddsActivity() {
        when(currentUserService.requireUserId("an@vietmate.vn")).thenReturn(1L);
        when(placeRepository.findByGooglePlaceId("ChIJ1234567890")).thenReturn(Optional.empty());

        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        String redirect = placeController.addToItinerary(
                10L,
                100L,
                "ChIJ1234567890",
                "Hồ Xuân Hương",
                "Đà Lạt, Lâm Đồng",
                new BigDecimal("11.9416000"),
                new BigDecimal("108.4383000"),
                LocalTime.of(8, 0),
                LocalTime.of(9, 30),
                new BigDecimal("50000"),
                "Đi dạo buổi sáng",
                auth,
                flash
        );

        assertThat(redirect).isEqualTo("redirect:/itineraries/10");
        assertThat(flash.getFlashAttributes().get("successMessage").toString()).contains("Hồ Xuân Hương");

        ArgumentCaptor<Place> savedPlace = ArgumentCaptor.forClass(Place.class);
        verify(placeRepository).save(savedPlace.capture());
        assertThat(savedPlace.getValue().getSource()).isEqualTo(PlaceSource.GOOGLE);
        assertThat(savedPlace.getValue().getGooglePlaceId()).isEqualTo("ChIJ1234567890");
        assertThat(savedPlace.getValue().getLatitude()).isEqualByComparingTo("11.9416000");

        ArgumentCaptor<ActivityForm> formCaptor = ArgumentCaptor.forClass(ActivityForm.class);
        verify(itineraryService).addActivity(eq(10L), eq(100L), eq(1L), formCaptor.capture());
        ActivityForm form = formCaptor.getValue();
        assertThat(form.getPlaceId()).isEqualTo("ChIJ1234567890");
        assertThat(form.getPlaceName()).isEqualTo("Hồ Xuân Hương");
        assertThat(form.getLatitude()).isEqualByComparingTo("11.9416000");
        assertThat(form.getLongitude()).isEqualByComparingTo("108.4383000");
    }

    @Test
    @DisplayName("UC058: viewRoute renders place/trip-route with TripRouteView")
    void viewRouteRendersTripRoute() {
        when(currentUserService.requireUserId("an@vietmate.vn")).thenReturn(1L);
        TripRouteView routeView = new TripRouteView(10L, "Đà Lạt", "Đà Lạt", 1, LocalDate.of(2026, 11, 1),
                TravelMode.DRIVE, List.of(), List.of(), 0, List.of(), 3400, 10, List.of(), null);
        when(tripRouteService.dayRoute(10L, 1L, 1, TravelMode.DRIVE)).thenReturn(routeView);

        Model model = new ConcurrentModel();
        String view = tripRouteController.viewRoute(10L, 1, TravelMode.DRIVE, auth, model);

        assertThat(view).isEqualTo("place/trip-route");
        assertThat(model.getAttribute("routeView")).isSameAs(routeView);
        assertThat(model.getAttribute("browserKey")).isEqualTo("browser-key-1");
    }

    @Test
    @DisplayName("UC031 & UC058: viewRoute with inline search query populates searchResults and addToItinerary redirects back to route")
    void viewRouteInlineSearchAndAddRedirectsBackToRoute() {
        TripRouteController routeCtrlWithSearch = new TripRouteController(
                tripRouteService, currentUserService, placeService, "browser-key-1");
        when(currentUserService.requireUserId("an@vietmate.vn")).thenReturn(1L);
        TripRouteView routeView = new TripRouteView(8L, "Khám phá Đà Nẵng", "Đà Nẵng", 2, LocalDate.of(2026, 11, 9),
                TravelMode.DRIVE, List.of(new TripRouteView.DayTab(202L, 2, LocalDate.of(2026, 11, 9), 3, 3)),
                List.of(), 0, List.of(), 3400, 10, List.of(), null);
        when(tripRouteService.dayRoute(8L, 1L, 2, TravelMode.DRIVE)).thenReturn(routeView);
        PlaceSummary found = new PlaceSummary("p-dn-1", "Cầu Rồng", "Đà Nẵng",
                new LatLng(16.0611, 108.2275), 4.8, 1200, "Điểm tham quan", true, "OPERATIONAL");
        when(placeService.search(any())).thenReturn(List.of(found));

        Model model = new ConcurrentModel();
        String view = routeCtrlWithSearch.viewRoute(8L, 2, TravelMode.DRIVE, "Cầu Rồng", null, null, null, auth, model);

        assertThat(view).isEqualTo("place/trip-route");
        assertThat(model.getAttribute("selectedDayId")).isEqualTo(202L);
        assertThat(model.getAttribute("searchResults")).isEqualTo(List.of(found));

        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        String redirect = placeController.addToItinerary(
                8L, 202L, "p-dn-1", "Cầu Rồng", "Đà Nẵng",
                new BigDecimal("16.0611000"), new BigDecimal("108.2275000"),
                LocalTime.of(19, 0), LocalTime.of(20, 30), BigDecimal.ZERO, "Xem phun lửa",
                2, "DRIVE", auth, flash);

        assertThat(redirect).isEqualTo("redirect:/itineraries/8/route?day=2&mode=DRIVE");
    }

    @Test
    @DisplayName("Manual map picker checks whether picked place is a restaurant (MEAL) or lodging (LODGING)")
    void nearestPlaceChecksMealAndLodgingCategory() {
        assertThat(PlaceController.matchesExpectedCategory("MEAL", "RESTAURANT", List.of(), "Phở Thìn")).isTrue();
        assertThat(PlaceController.matchesExpectedCategory("MEAL", "", List.of("catering", "catering.restaurant"), "Quán Ngon")).isTrue();
        assertThat(PlaceController.matchesExpectedCategory("MEAL", "HOTEL", List.of(), "Khách sạn Mường Thanh")).isFalse();
        assertThat(PlaceController.matchesExpectedCategory("MEAL", "", List.of("tourism.sights"), "Văn Miếu")).isFalse();
        assertThat(PlaceController.matchesExpectedCategory("MEAL", "", List.of(), "Điểm trên Đường Láng")).isFalse();

        assertThat(PlaceController.matchesExpectedCategory("LODGING", "HOTEL", List.of(), "Khách sạn Hà Nội")).isTrue();
        assertThat(PlaceController.matchesExpectedCategory("LODGING", "", List.of("accommodation.guest_house"), "Homestay Phố Núi")).isTrue();
        assertThat(PlaceController.matchesExpectedCategory("LODGING", "RESTAURANT", List.of(), "Bún chả Hương Liên")).isFalse();
        assertThat(PlaceController.matchesExpectedCategory("LODGING", "", List.of("catering.cafe"), "Highlands Coffee")).isFalse();
        assertThat(PlaceController.matchesExpectedCategory("LODGING", "", List.of(), "Điểm đã chấm trên bản đồ")).isFalse();

        // Without expected category (route map page), any place is accepted
        assertThat(PlaceController.matchesExpectedCategory(null, "ATTRACTION", List.of("tourism.sights"), "Hồ Gươm")).isTrue();

        var mismatch = PlaceController.buildNearestResponse(
                "Văn Miếu - Quốc Tử Giám", "58 Quốc Tử Giám", "VNT-DEST-1",
                21.0281, 105.8355, 12, "HISTORIC_SITE", List.of(), "MEAL");
        assertThat(mismatch.get("categoryMatched")).isEqualTo(false);
        assertThat((String) mismatch.get("categoryMessage")).contains("không phải quán ăn / nhà hàng");
        assertThat(mismatch.get("categoryBlocked")).isEqualTo(true);
    }

    @Test
    @DisplayName("A small restaurant that is not on the map yet can still be pinned")
    void aPointTheMapDoesNotKnowIsOnlyAWarning() {
        var street = PlaceController.buildNearestResponse("Điểm trên Đường Láng", "Đường Láng", "",
                21.01, 105.80, 0, "", List.of(), "MEAL");
        assertThat(street.get("categoryMatched")).isEqualTo(false);
        assertThat(street.get("categoryBlocked")).isEqualTo(false);
        assertThat((String) street.get("categoryMessage")).contains("vẫn lưu được");

        var house = PlaceController.buildNearestResponse("Nhà số 5", "", "x", 21.01, 105.80, 3, "building.residential",
                List.of("building.residential"), "MEAL");
        assertThat(house.get("categoryBlocked")).isEqualTo(false);

        // 50 m from a museum: the pin is next to it, not on it
        var neighbour = PlaceController.buildNearestResponse("Bảo tàng A", "", "x", 21.01, 105.80, 50, "MUSEUM",
                List.of(), "MEAL");
        assertThat(neighbour.get("categoryBlocked")).isEqualTo(false);

        var hotel = PlaceController.buildNearestResponse("Khách sạn B", "", "x", 21.01, 105.80, 5, "accommodation.hotel",
                List.of("accommodation.hotel"), "MEAL");
        assertThat(hotel.get("categoryBlocked")).isEqualTo(true);
    }
}
