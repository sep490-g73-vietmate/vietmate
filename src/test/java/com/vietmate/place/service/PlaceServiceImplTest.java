package com.vietmate.place.service;

import com.vietmate.place.client.MapsApiException;
import com.vietmate.place.client.PlaceSearchClient;
import com.vietmate.place.client.RouteDetailsClient;
import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.RouteMatrixElement;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.service.impl.PlaceServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlaceServiceImplTest {

    @Mock PlaceSearchClient searchClient;
    @Mock RouteDetailsClient routeClient;

    private PlaceServiceImpl service(String key) {
        return new PlaceServiceImpl(searchClient, routeClient, new MapsProperties(key, 10));
    }

    private static PlaceSearchForm query(String q) {
        return new PlaceSearchForm(q, null, null, null, null, null);
    }

    @Test
    void searchReturnsResults() {
        PlaceSummary p = new PlaceSummary("p1", "Hồ Gươm", "Hà Nội", new LatLng(21.03, 105.85), 4.7, 100, "Hồ", true, "OPERATIONAL");
        when(searchClient.search(any())).thenReturn(List.of(p));

        assertThat(service("k").search(query("  Hồ Gươm "))).containsExactly(p);
    }

    @Test
    void searchValidatesInputBeforeCallingGoogle() {
        PlaceServiceImpl service = service("k");
        assertThatThrownBy(() -> service.search(query(" "))).isInstanceOf(PlaceRuleException.class);
        assertThatThrownBy(() -> service.search(query("a"))).isInstanceOf(PlaceRuleException.class);
        assertThatThrownBy(() -> service.search(query("x".repeat(101)))).isInstanceOf(PlaceRuleException.class);
        assertThatThrownBy(() -> service.search(new PlaceSearchForm("Huế", "casino", null, null, null, null)))
                .isInstanceOf(PlaceRuleException.class);
        assertThatThrownBy(() -> service.search(new PlaceSearchForm("Huế", null, 6.0, null, null, null)))
                .isInstanceOf(PlaceRuleException.class);
        assertThatThrownBy(() -> service.search(new PlaceSearchForm("Huế", null, null, null, 95.0, 10.0)))
                .isInstanceOf(PlaceRuleException.class);
        verifyNoInteractions(searchClient);
    }

    @Test
    void googleFailureBecomesAMessageForTheUser() {
        when(searchClient.search(any())).thenThrow(new MapsApiException("quota"));

        assertThatThrownBy(() -> service("k").search(query("Huế")))
                .isInstanceOf(PlaceRuleException.class)
                .hasMessageContaining("Google Maps");
    }

    @Test
    void missingKeyIsReportedWithoutCallingGoogle() {
        assertThatThrownBy(() -> service("").search(query("Huế")))
                .isInstanceOf(PlaceRuleException.class)
                .hasMessageContaining("chưa được cấu hình");
        verifyNoInteractions(searchClient);
    }

    @Test
    void detailsRejectsMalformedIds() {
        assertThatThrownBy(() -> service("k").details("../../etc")).isInstanceOf(PlaceRuleException.class);
        verifyNoInteractions(searchClient);
    }

    @Test
    void routeChecksPointsAndDefaultsToDriving() {
        PlaceServiceImpl service = service("k");
        LatLng a = new LatLng(10.77, 106.70);
        LatLng b = new LatLng(10.80, 106.66);
        RouteInfo info = new RouteInfo(5000, 15, "xyz", TravelMode.DRIVE);
        when(routeClient.route(a, b, TravelMode.DRIVE)).thenReturn(Optional.of(info));

        assertThat(service.route(a, b, null)).contains(info);
        assertThatThrownBy(() -> service.route(a, a, TravelMode.WALK)).isInstanceOf(PlaceRuleException.class);
        assertThatThrownBy(() -> service.route(a, new LatLng(0, 200), TravelMode.WALK)).isInstanceOf(PlaceRuleException.class);
        assertThatThrownBy(() -> service.route(null, b, TravelMode.WALK)).isInstanceOf(PlaceRuleException.class);
    }

    @Test
    void routeFailureIsNotReplacedByAGuess() {
        LatLng a = new LatLng(10.77, 106.70);
        LatLng b = new LatLng(10.80, 106.66);
        when(routeClient.route(any(), any(), any())).thenThrow(new MapsApiException("timeout"));

        assertThatThrownBy(() -> service("k").route(a, b, TravelMode.DRIVE)).isInstanceOf(PlaceRuleException.class);
    }

    @Test
    void routeMatrixValidatesAndDelegates() {
        PlaceServiceImpl service = service("k");
        LatLng a = new LatLng(10.77, 106.70);
        LatLng b = new LatLng(10.80, 106.66);
        RouteMatrixElement el = RouteMatrixElement.of(0, 1, 3400, 600);
        when(routeClient.computeRouteMatrix(List.of(a, b), TravelMode.DRIVE)).thenReturn(List.of(el));

        assertThat(service.routeMatrix(List.of(a, b), null)).containsExactly(el);
        assertThatThrownBy(() -> service.routeMatrix(List.of(a), TravelMode.DRIVE)).isInstanceOf(PlaceRuleException.class);
    }
}
