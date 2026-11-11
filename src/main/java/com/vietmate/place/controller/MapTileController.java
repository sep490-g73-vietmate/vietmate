package com.vietmate.place.controller;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

/**
 * Map tiles (API-05) through the server so the Geoapify key is never written into a page (DEF-17).
 * Only signed-in users reach it (SecurityConfig: any other request needs a session); a guest map falls
 * back to OpenStreetMap tiles in place/fragments/style :: maps-script.
 */
@RestController
public class MapTileController {

    static final String TILE_URL = "https://maps.geoapify.com/v1/tile/osm-bright/{z}/{x}/{y}.png?apiKey={key}";
    static final int MAX_ZOOM = 19;

    private final RestClient restClient;
    private final String key;

    public MapTileController(@Qualifier("mapsRestClient") RestClient restClient,
                             @Value("${vietmate.maps.browser-key:}") String key) {
        this.restClient = restClient;
        this.key = key == null ? "" : key.trim();
    }

    /** True when a Geoapify key is set (a Google key starts with AIza and has no tiles here). */
    public static boolean usable(String key) {
        String k = key == null ? "" : key.trim();
        return k.length() >= 20 && !k.startsWith("AIza");
    }

    @GetMapping("/map-tiles/{z}/{x}/{y}.png")
    public ResponseEntity<byte[]> tile(@PathVariable int z, @PathVariable int x, @PathVariable int y) {
        if (!usable(key) || z < 0 || z > MAX_ZOOM) {
            return ResponseEntity.notFound().build();
        }
        long size = 1L << z;
        if (x < 0 || y < 0 || x >= size || y >= size) {
            return ResponseEntity.notFound().build();
        }
        try {
            byte[] png = restClient.get().uri(TILE_URL, z, x, y, key).retrieve().body(byte[].class);
            if (png == null || png.length == 0) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
            }
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_PNG)
                    .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePrivate())
                    .body(png);
        } catch (RestClientException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
        }
    }
}
