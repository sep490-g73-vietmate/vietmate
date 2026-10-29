package com.vietmate.common.storage;

/**
 * A file saved by {@link FileStorageService}.
 *
 * @param path         path relative to the storage root, to keep in the database (e.g. private/id-cards/3f2a….jpg)
 * @param originalName file name chosen by the user, only for display
 * @param contentType  checked content type
 * @param size         bytes
 */
public record StoredFile(String path, String originalName, String contentType, long size) {
}
