package com.vietmate.account.service;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

/**
 * Keeps the ID card and portrait photos (UC017) in a private folder outside the web root; only the Admin sees them
 * and they are deleted after the decision (GBR-17). The local implementation is temporary: once the shared file
 * upload service of the common module (Week08 task 2.2) is merged, the implementation delegates to it.
 */
public interface IdPhotoStore {

    /** Saves an already validated photo and returns its relative path. */
    String save(MultipartFile file);

    Resource load(String path);

    /** Deletes the photo; a missing file is ignored. */
    void delete(String path);
}
