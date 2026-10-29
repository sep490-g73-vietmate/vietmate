package com.vietmate.common.storage;

import java.util.Set;

/**
 * What an upload may contain.
 *
 * @param allowedTypes content types that are accepted, e.g. image/jpeg
 * @param maxBytes     largest accepted size
 */
public record FileRules(Set<String> allowedTypes, long maxBytes) {

    public static final long FIVE_MB = 5L * 1024 * 1024;

    /** JPEG, PNG or WebP photo of at most 5 MB (avatars, ID cards, album photos). */
    public static final FileRules IMAGE_5MB = new FileRules(Set.of("image/jpeg", "image/png", "image/webp"), FIVE_MB);

    /** Photo or PDF of at most 5 MB (booking receipts, tickets). */
    public static final FileRules IMAGE_OR_PDF_5MB =
            new FileRules(Set.of("image/jpeg", "image/png", "image/webp", "application/pdf"), FIVE_MB);

    public FileRules {
        allowedTypes = Set.copyOf(allowedTypes);
    }
}
