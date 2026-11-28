package com.vietmate.place.client;

import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.dto.RouteMatrixElement;
import com.vietmate.place.dto.TravelMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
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
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MapsClientsTest {

        private final MapsProperties props = new MapsProperties("key-1", 10);

        @Test
        @DisplayName("Places: reads location, status and opening hours (day 0 = Sunday)")
        void placesSearch() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                server.expect(once(), requestTo(startsWith(PlacesClient.SEARCH_URL)))
                                .andExpect(method(HttpMethod.GET))
                                .andRespond(withSuccess(
                                                """
                                                                {"results":[{"place_id":"abc","name":"Hồ Xuân Hương","formatted":"Đà Lạt",
                                                                 "lat":11.94,"lon":108.44,"businessStatus":"OPERATIONAL",
                                                                 "periods":[
                                                                   {"open":{"day":0,"hour":7,"minute":0},"close":{"day":0,"hour":17,"minute":30}},
                                                                   {"open":{"day":6,"hour":20,"minute":0},"close":{"day":0,"hour":2,"minute":0}}]}]}""",
                                                MediaType.APPLICATION_JSON));

                Optional<PlaceInfo> found = new PlacesClient(builder.build(), props).searchPlace("Hồ Xuân Hương",
                                "Đà Lạt");

                assertThat(found).isPresent();
                PlaceInfo p = found.get();
                assertThat(p.location()).isEqualTo(new LatLng(11.94, 108.44));
                assertThat(p.closed()).isFalse();
                assertThat(p.isOpen(DayOfWeek.SUNDAY, LocalTime.of(8, 0), LocalTime.of(17, 0))).isTrue();
                assertThat(p.isOpen(DayOfWeek.SUNDAY, LocalTime.of(17, 0), LocalTime.of(18, 0))).isFalse();
                assertThat(p.isOpen(DayOfWeek.SATURDAY, LocalTime.of(21, 0), LocalTime.of(23, 0))).isTrue(); // night
                                                                                                             // period
                assertThat(p.isOpen(DayOfWeek.SUNDAY, LocalTime.of(0, 30), LocalTime.of(1, 30))).isTrue(); // after
                                                                                                           // midnight
                assertThat(p.isOpen(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0))).isFalse();
                server.verify();
        }

        @Test
        @DisplayName("Places: no result gives empty, missing key fails")
        void placesEmptyAndNoKey() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                server.expect(once(), requestTo(startsWith(PlacesClient.SEARCH_URL)))
                                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
                RestClient client = builder.build();

                assertThat(new PlacesClient(client, props).searchPlace("abc", "")).isEmpty();
                assertThatThrownBy(() -> new PlacesClient(client, new MapsProperties("", null)).searchPlace("a", "b"))
                                .isInstanceOf(MapsApiException.class);
        }

        @Test
        @DisplayName("Routes: duration 1234 seconds is rounded up to 21 minutes")
        void routes() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                server.expect(once(), requestTo(startsWith(RoutesClient.ROUTES_URL)))
                                .andExpect(method(HttpMethod.GET))
                                .andRespond(withSuccess(
                                                "{\"features\":[{\"properties\":{\"distance\":8500,\"time\":1234.0}}]}",
                                                MediaType.APPLICATION_JSON));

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
                server.expect(once(), requestTo(startsWith(RoutesClient.MATRIX_URL)))
                                .andExpect(method(HttpMethod.POST))
                                .andExpect(jsonPath("$.mode").value("drive"))
                                .andRespond(withSuccess("""
                                                {"sources_to_targets":[
                                                  [
                                                    {"distance":0,"time":0,"source_index":0,"target_index":0},
                                                    {"distance":3420,"time":612,"source_index":0,"target_index":1}
                                                  ],
                                                  [
                                                    {"distance":3500,"time":630,"source_index":1,"target_index":0},
                                                    {"distance":0,"time":0,"source_index":1,"target_index":1}
                                                  ]
                                                ]}""", MediaType.APPLICATION_JSON));

                List<LatLng> points = List.of(new LatLng(11.9416, 108.4383), new LatLng(11.9465, 108.4419));
                List<RouteMatrixElement> matrix = new RouteDetailsClient(builder.build(), props)
                                .computeRouteMatrix(points, TravelMode.DRIVE);

                assertThat(matrix).hasSize(4);
                RouteMatrixElement leg01 = matrix.stream()
                                .filter(e -> e.originIndex() == 0 && e.destinationIndex() == 1)
                                .findFirst().orElseThrow();
                assertThat(leg01.distanceMeters()).isEqualTo(3420);
                assertThat(leg01.durationSeconds()).isEqualTo(612);
                assertThat(leg01.distanceKm()).isEqualTo(3.4);
                assertThat(leg01.durationMinutes()).isEqualTo(10);
                server.verify();
        }

        @Test
        @DisplayName("Places & RouteDetails: rejects coarse city centroid for specific POI and calibrates realistic Vietnam duration")
        void rejectsCoarseCityCentroidAndCalibratesVietnamRouteDuration() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                server.expect(once(), requestTo(startsWith(PlacesClient.SEARCH_URL)))
                                .andRespond(withSuccess(
                                                """
                                                {"results":[{"place_id":"city-1","result_type":"city","name":"Hà Giang","formatted":"Hà Giang, Việt Nam",
                                                 "lat":22.8233,"lon":104.9839,"businessStatus":"OPERATIONAL"}]}""",
                                                MediaType.APPLICATION_JSON));

                Optional<PlaceInfo> coarse = new PlacesClient(builder.build(), props)
                                .searchPlace("Quán thắng cố Đồng Văn", "Hà Giang");
                assertThat(coarse).isPresent();
                assertThat(coarse.get().location()).isNull(); // Prevents collapsing unfound POIs onto city centroid
                server.verify();

                // Realistic calibration: 8.5 km OSRM raw 10 min is buffered to realistic Vietnam road time (> 10 min)
                int calibrated = RouteDetailsClient.calibrateVietnamDurationMinutes(8500, 10, TravelMode.DRIVE);
                assertThat(calibrated).isGreaterThanOrEqualTo(15);
        }

        @Test
        @DisplayName("Reverse geocode: picks genuinely closest nearby POI (Huong Tra Hotel ~5m) over farther building (Golf 3 ~65m)")
        void reverseGeocodePicksClosestPoi() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                server.expect(once(), requestTo(startsWith(PlacesClient.PLACES_URL)))
                                .andExpect(method(HttpMethod.GET))
                                .andRespond(withSuccess("""
                                                {"features":[
                                                  {"properties":{"place_id":"golf3","name":"Golf 3","formatted":"Golf 3, 4 Lê Thị Hồng Gấm, Đà Lạt","lat":11.94120,"lon":108.43520}},
                                                  {"properties":{"place_id":"huongtra","name":"Huong Tra Hotel","formatted":"Lê Thị Hồng Gấm, Đà Lạt","lat":11.94124,"lon":108.43582}}
                                                ]}""", MediaType.APPLICATION_JSON));
                server.expect(once(), requestTo(startsWith(PlacesClient.REVERSE_URL)))
                                .andExpect(method(HttpMethod.GET))
                                .andRespond(withSuccess("{\"results\":[]}", MediaType.APPLICATION_JSON));

                Optional<PlaceInfo> found = new PlacesClient(builder.build(), props)
                                .reverseGeocode(11.94125, 108.43585);

                assertThat(found).isPresent();
                assertThat(found.get().name()).isEqualTo("Huong Tra Hotel");
                server.verify();
        }
}
