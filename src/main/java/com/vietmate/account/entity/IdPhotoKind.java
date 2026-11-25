package com.vietmate.account.entity;

import java.util.Arrays;

/** The three photos of an ID verification request (UC017, GBR-17). */
public enum IdPhotoKind {
    ID_CARD("id-card"),
    ID_CARD_BACK("id-card-back"),
    PORTRAIT("portrait");

    private final String slug;

    IdPhotoKind(String slug) {
        this.slug = slug;
    }

    /** Name used in URLs, e.g. /admin/id-verifications/3/photos/id-card. */
    public String slug() {
        return slug;
    }

    public static IdPhotoKind fromSlug(String slug) {
        return Arrays.stream(values()).filter(k -> k.slug.equals(slug)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown ID photo: " + slug));
    }
}
