package com.vietmate.place.client;

import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceDetail;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.TravelMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** API-02, API-03, API-04 with mocked Geoapify responses (no network, no quota). */
class PlaceSearchClientTest {

    private final MapsProperties props = new MapsProperties("key-1", 10);

    @Test
    @DisplayName("Search: sends the filters and maps rating, type and openNow")
    void search() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(startsWith(PlaceSearchClient.SEARCH_URL)))
                .andExpect(method(HttpMethod.GET))
                .andExpect(requestTo(containsString("bias=proximity:108.44,11.94")))
                .andRespond(withSuccess("""
                        {"results":[
                          {"place_id":"p1","name":"Cà phê Tùng","formatted":"6 Khu Hòa Bình, Đà Lạt",
                           "lat":11.9431,"lon":108.4372,"rating":4.5,"ratingCount":812,
                           "category":"catering.cafe","businessStatus":"OPERATIONAL","openNow":true},
                          {"place_id":"p2","name":"Không giờ mở cửa"}]}""", MediaType.APPLICATION_JSON));

        List<PlaceSummary> result = new PlaceSearchClient(builder.build(), props)
                .search(new PlaceSearchForm("Hồ Xuân Hương", null, 4.0, true, 11.94, 108.44));

        assertThat(result).hasSize(2);
        PlaceSummary first = result.get(0);
        assertThat(first.name()).isEqualTo("Cà phê Tùng");
        assertThat(first.location()).isEqualTo(new LatLng(11.9431, 108.4372));
        assertThat(first.rating()).isEqualTo(4.5);
        assertThat(first.ratingCount()).isEqualTo(812);
        assertThat(first.type()).isEqualTo("Quán cà phê");
        assertThat(first.openNow()).isTrue();
        assertThat(result.get(1).location()).isNull();
        assertThat(result.get(1).openNow()).isNull();
        server.verify();
    }

    @Test
    @DisplayName("Search: no places gives an empty list; an HTTP error becomes MapsApiException")
    void searchEmptyAndError() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(startsWith(PlaceSearchClient.SEARCH_URL)))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(startsWith(PlaceSearchClient.SEARCH_URL)))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        PlaceSearchClient client = new PlaceSearchClient(builder.build(), props);
        PlaceSearchForm form = new PlaceSearchForm("Hồ Gươm", null, null, null, null, null);

        assertThat(client.search(form)).isEmpty();
        assertThatThrownBy(() -> client.search(form)).isInstanceOf(MapsApiException.class);
        server.verify();
    }

    @Test
    @DisplayName("Missing key fails before any HTTP call")
    void missingKey() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer.bindTo(builder).build();
        PlaceSearchClient client = new PlaceSearchClient(builder.build(), new MapsProperties("", 10));
        assertThatThrownBy(() -> client.search(new PlaceSearchForm("Huế", null, null, null, null, null)))
                .isInstanceOf(MapsApiException.class);
        assertThatThrownBy(() -> client.details("ChIJabcdefghij")).isInstanceOf(MapsApiException.class);
    }

    @Test
    @DisplayName("Details: reads contact data and opening hours; 404 gives empty")
    void details() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(startsWith(PlaceSearchClient.DETAILS_URL)))
                .andExpect(method(HttpMethod.GET))
                .andExpect(requestTo(containsString("id=ChIJ-good-id")))
                .andRespond(withSuccess("""
                        {"features":[{"properties":{
                          "place_id":"ChIJ-good-id","name":"Chợ Bến Thành","formatted":"Quận 1, TP.HCM",
                          "lat":10.772,"lon":106.698,"contact":{"phone":"028 3829 9274","website":"https://ben-thanh.vn"},
                          "wiki_and_media":{"description":"Chợ lâu đời"},
                          "opening_hours":"Thứ Hai: 06:00–18:00"
                        }}]}""", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(startsWith(PlaceSearchClient.DETAILS_URL)))
                .andExpect(requestTo(containsString("id=ChIJ-missing")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        PlaceSearchClient client = new PlaceSearchClient(builder.build(), props);

        Optional<PlaceDetail> found = client.details("ChIJ-good-id");
        assertThat(found).isPresent();
        assertThat(found.get().phone()).isEqualTo("028 3829 9274");
        assertThat(found.get().summary()).isEqualTo("Chợ lâu đời");
        assertThat(found.get().weekdayHours()).containsExactly("Thứ Hai: 06:00–18:00");
        assertThat(client.details("ChIJ-missing")).isEmpty();
        server.verify();
    }

    @Test
    @DisplayName("Route: distance, rounded-up minutes and the encoded polyline from GeoJSON geometry")
    void route() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(startsWith(RoutesClient.ROUTES_URL)))
                .andExpect(method(HttpMethod.GET))
                .andExpect(requestTo(containsString("mode=motorcycle")))
                .andRespond(withSuccess("""
                        {"features":[{"properties":{"distance":12400,"time":1501.0},
                         "geometry":{"type":"MultiLineString","coordinates":[[[108.44,11.94],[108.40,11.90]]]}}]}""",
                        MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(startsWith(RoutesClient.ROUTES_URL)))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        RouteDetailsClient client = new RouteDetailsClient(builder.build(), props);
        LatLng a = new LatLng(11.94, 108.44);
        LatLng b = new LatLng(11.90, 108.40);

        RouteInfo r = client.route(a, b, TravelMode.TWO_WHEELER).orElseThrow();
        assertThat(r.distanceMeters()).isEqualTo(12400);
        assertThat(r.durationMinutes()).isEqualTo(35);
        assertThat(r.encodedPolyline()).isNotBlank();
        assertThat(r.distanceText()).isEqualTo("12,4 km");
        assertThat(r.durationText()).isEqualTo("35 phút");
        assertThat(client.route(a, b, TravelMode.WALK)).isEmpty();
        server.verify();
    }

    @Test
    @DisplayName("Route request has no lang parameter (Geoapify routing answers 400 to it)")
    void routeRequestHasNoLanguage() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(not(containsString("lang="))))
                .andRespond(withSuccess("{\"features\":[{\"properties\":{\"distance\":2000,\"time\":180}}]}",
                        MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(not(containsString("lang="))))
                .andRespond(withSuccess("{\"features\":[{\"properties\":{\"distance\":2000,\"time\":180}}]}",
                        MediaType.APPLICATION_JSON));
        LatLng a = new LatLng(11.94, 108.44);
        LatLng b = new LatLng(11.90, 108.40);

        assertThat(new RouteDetailsClient(builder.build(), props).route(a, b, TravelMode.DRIVE)).isPresent();
        assertThat(new RoutesClient(builder.build(), props).travelMinutes(a, b, TravelMode.DRIVE)).hasValue(3);
        server.verify();
    }

    @Test
    @DisplayName("Details: a place drawn as a Polygon (building, park) still gets its location")
    void detailsOfAPolygonPlace() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(startsWith(PlaceSearchClient.DETAILS_URL)))
                .andRespond(withSuccess("""
                        {"features":[{"properties":{"place_id":"poly-1","name":"Chợ Đà Lạt","formatted":"Đà Lạt"},
                         "geometry":{"type":"Polygon","coordinates":[[[108.437,11.943],[108.438,11.944],[108.437,11.943]]]}}]}""",
                        MediaType.APPLICATION_JSON));

        PlaceDetail d = new PlaceSearchClient(builder.build(), props).details("poly-1").orElseThrow();

        assertThat(d.location().latitude()).isEqualTo(11.943);
        assertThat(d.location().longitude()).isEqualTo(108.437);
        assertThat(PlaceSearchClient.firstPoint(List.of(108.5, 11.9))).isEqualTo(new LatLng(11.9, 108.5));
        assertThat(PlaceSearchClient.firstPoint(null)).isNull();
        server.verify();
    }

    @Test
    @DisplayName("Route: falls back to drive or estimated route when Geoapify returns 400 on transit or off-road mountain point")
    void routeFallsBackOn400BadRequest() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        // Case 1: TRANSIT returns 400 -> fallback to DRIVE succeeds and adjusts duration for TRANSIT
        server.expect(once(), requestTo(containsString("mode=transit")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));
        server.expect(once(), requestTo(containsString("mode=drive")))
                .andRespond(withSuccess("""
                        {"features":[{"properties":{"distance":5000,"time":480.0},
                         "geometry":{"type":"LineString","coordinates":[[108.20,16.05],[108.22,16.07]]}}]}""",
                        MediaType.APPLICATION_JSON));
        // Case 2: Both DRIVE and WALK return 400 (e.g. Bà Nà mountain peak) -> returns geometric road estimate
        server.expect(once(), requestTo(containsString("mode=drive")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));
        server.expect(once(), requestTo(containsString("mode=walk")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));

        RouteDetailsClient client = new RouteDetailsClient(builder.build(), props);
        LatLng baNa = new LatLng(15.9977, 107.9881);
        LatLng tienSon = new LatLng(16.0365, 108.2236);

        RouteInfo transitRoute = client.route(baNa, tienSon, TravelMode.TRANSIT).orElseThrow();
        assertThat(transitRoute.distanceMeters()).isEqualTo(5000);
        assertThat(transitRoute.mode()).isEqualTo(TravelMode.TRANSIT);
        assertThat(transitRoute.durationMinutes()).isGreaterThan(0);

        RouteInfo offRoadRoute = client.route(baNa, tienSon, TravelMode.DRIVE).orElseThrow();
        assertThat(offRoadRoute.distanceMeters()).isGreaterThan(20000);
        assertThat(offRoadRoute.durationMinutes()).isGreaterThan(30);
        assertThat(offRoadRoute.encodedPolyline()).isNotBlank();
        server.verify();
    }

    @Test
    @DisplayName("DEF-16: category + area -> geocode the area, then /v2/places of the category, then the text search")
    void categorySearchInsideTheNamedArea() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(startsWith(PlaceSearchClient.SEARCH_URL)))
                .andExpect(requestTo(containsString("limit=1")))
                .andRespond(withSuccess("""
                        {"results":[{"name":"Đà Lạt","lat":11.94,"lon":108.44,"result_type":"city",
                          "bbox":{"lon1":108.3,"lat1":11.8,"lon2":108.6,"lat2":12.1}}]}""", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(startsWith(PlaceSearchClient.PLACES_URL)))
                .andExpect(requestTo(containsString("categories=catering.cafe")))
                .andExpect(requestTo(containsString("filter=rect:108.3,11.8,108.6,12.1")))
                .andRespond(withSuccess("""
                        {"features":[
                          {"properties":{"place_id":"c1","name":"Cà phê Túi Mơ To","formatted":"Đà Lạt","lat":11.95,"lon":108.43,
                                         "categories":["catering","catering.cafe"]}},
                          {"properties":{"place_id":"c2","categories":["catering.cafe"]}}]}""", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(startsWith(PlaceSearchClient.SEARCH_URL)))
                .andRespond(withSuccess("""
                        {"results":[{"place_id":"city","name":"Đà Lạt","lat":11.94,"lon":108.44,"result_type":"city"},
                                    {"place_id":"c1","name":"Cà phê Túi Mơ To"}]}""", MediaType.APPLICATION_JSON));

        List<PlaceSummary> result = new PlaceSearchClient(builder.build(), props)
                .search(new PlaceSearchForm("quán cà phê đẹp Đà Lạt", null, null, null, null, null));

        assertThat(result).extracting(PlaceSummary::placeId).containsExactly("c1", "city");   // unnamed c2 dropped, c1 not twice
        assertThat(result.get(0).type()).isEqualTo("Quán cà phê");
        assertThat(result.get(0).location()).isEqualTo(new LatLng(11.95, 108.43));
        server.verify();
    }

    @Test
    @DisplayName("DEF-16: category words and the area left over are read from the query")
    void readsCategoryAndArea() {
        assertThat(PlaceSearchClient.categoryQuery("quán cà phê đẹp Đà Lạt", null))
                .isEqualTo(new PlaceSearchClient.CategoryQuery("catering.cafe", "đà lạt"));
        assertThat(PlaceSearchClient.categoryQuery("nhà hàng đặc sản Hà Giang", "restaurant").categories())
                .isEqualTo("catering.restaurant,catering.fast_food");
        assertThat(PlaceSearchClient.categoryQuery("Khách sạn ở Thành phố Hồ Chí Minh", null).area()).isEqualTo("hồ chí minh");
        assertThat(PlaceSearchClient.categoryQuery("Hồ Gươm", null)).isNull();
    }

    @Test
    @DisplayName("DEF-16: when the area is not an area, only the text search answers")
    void unknownAreaFallsBackToTheTextSearch() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(containsString("limit=1")))
                .andRespond(withSuccess("""
                        {"results":[{"name":"Cà phê Tùng","lat":11.94,"lon":108.44,"result_type":"amenity"}]}""", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(startsWith(PlaceSearchClient.SEARCH_URL)))
                .andRespond(withSuccess("""
                        {"results":[{"place_id":"p1","name":"Cà phê Tùng","lat":11.94,"lon":108.44,"category":"catering.cafe"}]}""",
                        MediaType.APPLICATION_JSON));

        List<PlaceSummary> result = new PlaceSearchClient(builder.build(), props)
                .search(new PlaceSearchForm("Cà phê Tùng", null, null, null, null, null));

        assertThat(result).extracting(PlaceSummary::name).containsExactly("Cà phê Tùng");
        server.verify();
    }

    @Test
    @DisplayName("DEF-27: a place without a Geoapify rating has no rating (not invented from importance)")
    void noInventedRating() {
        PlaceSearchClient.GeocodeItem item = new PlaceSearchClient.GeocodeItem("p", "Chợ Đà Lạt", null, null, 11.9, 108.4,
                "commercial.marketplace", null, null, null, null, new PlaceSearchClient.Rank(0.9, 0.5), "amenity", null);
        assertThat(PlaceSearchClient.toSummary(item, null).rating()).isNull();
    }
}
