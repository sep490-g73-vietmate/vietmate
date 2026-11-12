package com.vietmate.itinerary.service.impl;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Interests are stored either as a JSON array (seed data, AI) or as text typed by the owner.
 * Edit forms show them as plain text "Leo núi, Chụp ảnh" (the raw JSON was shown before, 12/11/2026).
 */
final class InterestText {

    private InterestText() {
    }

    static String plain(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        String body = raw.trim();
        if (body.startsWith("[") && body.endsWith("]")) {
            body = body.substring(1, body.length() - 1);
        }
        return Arrays.stream(body.split("[,;]"))
                .map(s -> s.replace("\"", "").trim())
                .filter(s -> !s.isEmpty())
                .collect(Collectors.joining(", "));
    }
}
