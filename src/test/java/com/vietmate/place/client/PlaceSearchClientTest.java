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
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** API-02, API-03, API-04 with mocked Google responses (no network, no quota). */
class PlaceSearchClientTest {

    private final MapsProperties props = new MapsProperties("key-1", 10);

    @Test
    @DisplayName("Search: sends the filters and maps rating, type and openNow")
    void search() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(PlaceSearchClient.SEARCH_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Goog-Api-Key", "key-1"))
                .andExpect(header("X-Goog-FieldMask", PlaceSearchClient.SEARCH_FIELDS))
                .andExpect(jsonPath("$.textQuery").value("cà phê Đà Lạt"))
                .andExpect(jsonPath("$.includedType").value("cafe"))
                .andExpect(jsonPath("$.minRating").value(4.0))
                .andExpect(jsonPath("$.openNow").value(true))
                .andExpect(jsonPath("$.locationBias.circle.center.latitude").value(11.94))
                .andRespond(withSuccess("""
                        {"places":[
                          {"id":"p1","displayName":{"text":"Cà phê Tùng"},"formattedAddress":"6 Khu Hòa Bình, Đà Lạt",
                           "location":{"latitude":11.9431,"longitude":108.4372},"rating":4.5,"userRatingCount":812,
                           "primaryTypeDisplayName":{"text":"Quán cà phê"},"businessStatus":"OPERATIONAL",
                           "currentOpeningHours":{"openNow":true}},
                          {"id":"p2","displayName":{"text":"Không giờ mở cửa"}}]}""", MediaType.APPLICATION_JSON));

        List<PlaceSummary> result = new PlaceSearchClient(builder.build(), props)
                .search(new PlaceSearchForm("cà phê Đà Lạt", "cafe", 4.0, true, 11.94, 108.44));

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
        server.expect(once(), requestTo(PlaceSearchClient.SEARCH_URL)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(PlaceSearchClient.SEARCH_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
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
        server.expect(once(), requestTo("https://places.googleapis.com/v1/places/ChIJ-good-id?languageCode=vi&regionCode=VN"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Goog-FieldMask", PlaceSearchClient.DETAIL_FIELDS))
                .andRespond(withSuccess("""
                        {"id":"ChIJ-good-id","displayName":{"text":"Chợ Bến Thành"},"formattedAddress":"Quận 1, TP.HCM",
                         "location":{"latitude":10.772,"longitude":106.698},"nationalPhoneNumber":"028 3829 9274",
                         "websiteUri":"https://ben-thanh.vn","googleMapsUri":"https://maps.google.com/?cid=1",
                         "priceLevel":"PRICE_LEVEL_MODERATE","editorialSummary":{"text":"Chợ lâu đời"},
                         "regularOpeningHours":{"weekdayDescriptions":["Thứ Hai: 06:00–18:00"]}}""", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo("https://places.googleapis.com/v1/places/ChIJ-missing?languageCode=vi&regionCode=VN"))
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
    @DisplayName("Route: distance, rounded-up minutes and the polyline")
    void route() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(RoutesClient.ROUTES_URL))
                .andExpect(header("X-Goog-FieldMask", RouteDetailsClient.FIELD_MASK))
                .andExpect(jsonPath("$.travelMode").value("TWO_WHEELER"))
                .andRespond(withSuccess("""
                        {"routes":[{"distanceMeters":12400,"duration":"1501s","polyline":{"encodedPolyline":"abc~"}}]}""",
                        MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(RoutesClient.ROUTES_URL)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        RouteDetailsClient client = new RouteDetailsClient(builder.build(), props);
        LatLng a = new LatLng(11.94, 108.44);
        LatLng b = new LatLng(11.90, 108.40);

        RouteInfo r = client.route(a, b, TravelMode.TWO_WHEELER).orElseThrow();
        assertThat(r.distanceMeters()).isEqualTo(12400);
        assertThat(r.durationMinutes()).isEqualTo(26);
        assertThat(r.encodedPolyline()).isEqualTo("abc~");
        assertThat(r.distanceText()).isEqualTo("12,4 km");
        assertThat(r.durationText()).isEqualTo("26 phút");
        assertThat(client.route(a, b, TravelMode.WALK)).isEmpty();
        server.verify();
    }
}
