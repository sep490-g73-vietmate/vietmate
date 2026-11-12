package com.vietmate.place.controller;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** DEF-17: tiles come through the server, the key never reaches the page. */
class MapTileControllerTest {

    private static final String KEY = "0123456789abcdef0123456789abcdef";

    @Test
    void aTileIsFetchedWithTheServerKeyAndCached() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://maps.geoapify.com/v1/tile/osm-bright/12/3245/1890.png?apiKey=" + KEY))
                .andRespond(withSuccess(new byte[]{1, 2, 3}, MediaType.IMAGE_PNG));

        ResponseEntity<byte[]> r = new MapTileController(builder.build(), KEY).tile(12, 3245, 1890);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).containsExactly(1, 2, 3);
        assertThat(r.getHeaders().getCacheControl()).contains("max-age");
        server.verify();
    }

    @Test
    void tilesOutsideTheWorldOrWithoutAKeyAreNotFetched() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();   // no request expected
        MapTileController withKey = new MapTileController(builder.build(), KEY);

        assertThat(withKey.tile(20, 0, 0).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(withKey.tile(2, 4, 0).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(withKey.tile(2, 0, -1).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(new MapTileController(builder.build(), "").tile(1, 0, 0).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(new MapTileController(builder.build(), "AIzaSyGoogleKeyGoogleKey123").tile(1, 0, 0).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        server.verify();
    }

    @Test
    void aGeoapifyErrorBecomesBadGatewaySoTheMapFallsBackToOpenStreetMap() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://maps.geoapify.com/v1/tile/osm-bright/1/0/0.png?apiKey=" + KEY)).andRespond(withServerError());

        assertThat(new MapTileController(builder.build(), KEY).tile(1, 0, 0).getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
    }
}
