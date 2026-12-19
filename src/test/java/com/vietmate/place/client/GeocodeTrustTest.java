package com.vietmate.place.client;

import com.vietmate.place.config.MapsProperties;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceInfo;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** A geocoding answer is used only when Geoapify is confident or the name matches (no street in the centre). */
class GeocodeTrustTest {

    private final MapsProperties props = new MapsProperties("key-1", 10);

    private Optional<PlaceInfo> search(String json, String query) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(startsWith(PlacesClient.SEARCH_URL)))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
        Optional<PlaceInfo> found = new PlacesClient(builder.build(), props).searchPlace(query, "Đà Lạt");
        server.verify();
        return found;
    }

    @Test
    void unrelatedLowConfidenceStreetIsNotUsedAsTheMountain() {
        // real answer of 27/11/2026 for "Núi Lang Bian, Đà Lạt": first a street in the centre, confidence 0
        Optional<PlaceInfo> found = search("""
                {"results":[
                 {"result_type":"street","name":"Chi Lăng","lat":11.9546,"lon":108.4695,"rank":{"confidence":0}},
                 {"result_type":"street","name":"Lang Biang","lat":12.0024,"lon":108.4150,"rank":{"confidence":0.38}}]}""",
                "Núi Lang Bian");
        assertThat(found).isPresent();
        assertThat(found.get().location()).isEqualTo(new LatLng(12.0024, 108.4150));
    }

    @Test
    void nothingTrustworthyGivesNoLocation() {
        Optional<PlaceInfo> found = search("""
                {"results":[
                 {"result_type":"amenity","name":"Nhà thi đấu","lat":11.9564,"lon":108.4477,"rank":{"confidence":0}},
                 {"result_type":"amenity","name":"Trường TH Sơn Hải","lat":11.4177,"lon":109.0093,"rank":{"confidence":0}}]}""",
                "Thác Prenn");
        assertThat(found).isPresent();
        assertThat(found.get().location()).isNull();
    }

    @Test
    void confidentAnswerIsUsedEvenWithAnotherName() {
        Optional<PlaceInfo> found = search("""
                {"results":[{"result_type":"amenity","name":"Prenn Waterfall","lat":11.8765,"lon":108.4701,
                 "rank":{"confidence":0.9}}]}""", "Thác Prenn");
        assertThat(found.get().location()).isEqualTo(new LatLng(11.8765, 108.4701));
    }

    @Test
    void namesMatchOnTheSpecificPartOnly() {
        assertThat(PlacesClient.namesMatch("Lang Biang", "Núi Lang Bian")).isTrue();
        assertThat(PlacesClient.namesMatch("Thác Prenn", "Thác Prenn, Đà Lạt")).isTrue();
        assertThat(PlacesClient.namesMatch("Đồi chè Cầu Đất Farm", "Đồi chè Cầu Đất")).isTrue();
        assertThat(PlacesClient.namesMatch("Chi Lăng", "Núi Lang Bian")).isFalse();
        assertThat(PlacesClient.namesMatch("Thác Datanla", "Thác Prenn")).isFalse();
        assertThat(PlacesClient.namesMatch(null, "Thác Prenn")).isFalse();
    }
}
