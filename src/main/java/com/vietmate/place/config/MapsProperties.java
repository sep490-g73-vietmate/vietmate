package com.vietmate.place.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Google Maps Platform settings (API-02 – API-05). The key comes from GOOGLE_MAPS_API_KEY in .env.
 *
 * @param apiKey         server key restricted to Places API (New) and Routes API
 * @param timeoutSeconds read timeout of one Maps call
 */
@ConfigurationProperties("vietmate.maps")
public record MapsProperties(String apiKey, Integer timeoutSeconds) {

    public MapsProperties {
        if (apiKey != null) {
            apiKey = apiKey.trim();
        }
        if (timeoutSeconds == null || timeoutSeconds <= 0) {
            timeoutSeconds = 10;
        }
    }

    public boolean configured() {
        return apiKey != null && !apiKey.isBlank();
    }
}
