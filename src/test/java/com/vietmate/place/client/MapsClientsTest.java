package com.vietmate.place.client;

import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.dto.RouteMatrixElement;
import com.vietmate.place.dto.TravelMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MapsClientsTest {

    private final MapsProperties props = new MapsProperties("key-1", 10);

    @Test
    @DisplayName("Places: reads location, status and opening hours (day 0 = Sunday)")
    void placesSearch() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(PlacesClient.SEARCH_URL))
                .andExpect(header("X-Goog-Api-Key", "key-1"))
                .andExpect(header("X-Goog-FieldMask", PlacesClient.FIELD_MASK))
                .andRespond(withSuccess("""
                        {"places":[{"id":"abc","displayName":{"text":"Hồ Xuân Hương"},"formattedAddress":"Đà Lạt",
                         "location":{"latitude":11.94,"longitude":108.44},"businessStatus":"OPERATIONAL",
                         "regularOpeningHours":{"periods":[
                           {"open":{"day":0,"hour":7,"minute":0},"close":{"day":0,"hour":17,"minute":30}},
                           {"open":{"day":6,"hour":20,"minute":0},"close":{"day":0,"hour":2,"minute":0}}]}}]}""",
                        MediaType.APPLICATION_JSON));

        Optional<PlaceInfo> found = new PlacesClient(builder.build(), props).searchPlace("Hồ Xuân Hương", "Đà Lạt");

        assertThat(found).isPresent();
        PlaceInfo p = found.get();
        assertThat(p.location()).isEqualTo(new LatLng(11.94, 108.44));
        assertThat(p.closed()).isFalse();
        assertThat(p.isOpen(DayOfWeek.SUNDAY, LocalTime.of(8, 0), LocalTime.of(17, 0))).isTrue();
        assertThat(p.isOpen(DayOfWeek.SUNDAY, LocalTime.of(17, 0), LocalTime.of(18, 0))).isFalse();
        assertThat(p.isOpen(DayOfWeek.SATURDAY, LocalTime.of(21, 0), LocalTime.of(23, 0))).isTrue();  // night period
        assertThat(p.isOpen(DayOfWeek.SUNDAY, LocalTime.of(0, 30), LocalTime.of(1, 30))).isTrue();     // after midnight
        assertThat(p.isOpen(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0))).isFalse();
        server.verify();
    }

    @Test
    @DisplayName("Places: no result gives empty, missing key fails")
    void placesEmptyAndNoKey() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(PlacesClient.SEARCH_URL)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        RestClient client = builder.build();

        assertThat(new PlacesClient(client, props).searchPlace("abc", "")).isEmpty();
        assertThatThrownBy(() -> new PlacesClient(client, new MapsProperties("", null)).searchPlace("a", "b"))
                .isInstanceOf(MapsApiException.class);
    }

    @Test
    @DisplayName("Routes: duration \"1234s\" is rounded up to 21 minutes")
    void routes() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(RoutesClient.ROUTES_URL))
                .andExpect(header("X-Goog-FieldMask", "routes.duration"))
                .andRespond(withSuccess("{\"routes\":[{\"duration\":\"1234s\"}]}", MediaType.APPLICATION_JSON));

        OptionalInt minutes = new RoutesClient(builder.build(), props)
                .travelMinutes(new LatLng(1, 1), new LatLng(2, 2), TravelMode.DRIVE);

        assertThat(minutes).hasValue(21);
        assertThat(RoutesClient.parseMinutes("60s")).isEqualTo(1);
        assertThat(TravelMode.fromAiMode("motorbike")).isEqualTo(TravelMode.TWO_WHEELER);
        assertThat(TravelMode.fromAiMode("TAXI")).isEqualTo(TravelMode.DRIVE);
        server.verify();
    }

    @Test
    @DisplayName("Route Matrix (API-04): computes distance and travel time matrix across waypoints")
    void routeMatrix() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(RoutesClient.MATRIX_URL))
                .andExpect(header("X-Goog-Api-Key", "key-1"))
                .andExpect(header("X-Goog-FieldMask", RoutesClient.MATRIX_FIELD_MASK))
                .andExpect(jsonPath("$.travelMode").value("DRIVE"))
                .andRespond(withSuccess("""
                        [
                          {"originIndex":0,"destinationIndex":1,"distanceMeters":3420,"duration":"612s","status":{}},
                          {"originIndex":1,"destinationIndex":0,"distanceMeters":3500,"duration":"630s","status":{}}
                        ]""", MediaType.APPLICATION_JSON));

        List<LatLng> points = List.of(new LatLng(11.9416, 108.4383), new LatLng(11.9465, 108.4419));
        List<RouteMatrixElement> matrix = new RouteDetailsClient(builder.build(), props)
                .computeRouteMatrix(points, TravelMode.DRIVE);

        assertThat(matrix).hasSize(2);
        assertThat(matrix.get(0).originIndex()).isZero();
        assertThat(matrix.get(0).destinationIndex()).isEqualTo(1);
        assertThat(matrix.get(0).distanceMeters()).isEqualTo(3420);
        assertThat(matrix.get(0).durationSeconds()).isEqualTo(612);
        assertThat(matrix.get(0).distanceKm()).isEqualTo(3.4);
        assertThat(matrix.get(0).durationMinutes()).isEqualTo(10);
        server.verify();
    }
}
