package com.vietmate.common.storage;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

/**
 * Saves uploads under one storage root (property vietmate.storage.root).
 * Folders starting with {@code private/} are never served as static files: a controller must check
 * the permission and stream the file with {@link #load(String)}.
 */
public interface FileStorageService {

    /** Folder of the ID card and portrait photos sent for account verification (GBR-17). */
    String ID_CARD_FOLDER = "private/id-cards";

    /**
     * Checks the file against the rules and saves it under a new random name.
     *
     * @param folder relative folder, e.g. "private/id-cards" or "trips/12/receipts"
     * @throws FileStorageException when the file is empty, too large, of a type that is not allowed,
     *                              or its content does not match its type
     */
    StoredFile store(MultipartFile file, String folder, FileRules rules);

    /** @throws FileStorageException when the path is outside the storage root or the file is missing */
    Resource load(String path);

    /** Deletes the file; a missing file is ignored. Returns true when a file was deleted. */
    boolean delete(String path);
}
