package com.vietmate.itinerary.entity;

import java.util.Arrays;

/** The two files a transport can have: a photo of the vehicle and the booking receipt (UC038, DR-50). */
public enum TransportFileKind {
    VEHICLE_PHOTO("vehicle-photo"),
    RECEIPT("receipt");

    private final String slug;

    TransportFileKind(String slug) {
        this.slug = slug;
    }

    /** Name used in URLs, e.g. /transport/files/vehicle-photo. */
    public String slug() {
        return slug;
    }

    public static TransportFileKind fromSlug(String slug) {
        return Arrays.stream(values()).filter(k -> k.slug.equals(slug)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown transport file: " + slug));
    }
}
