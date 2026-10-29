package com.vietmate.itinerary.service;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

/**
 * Keeps the vehicle photos and booking receipts of transports (UC038, DR-50) in a folder outside the web root,
 * so they are only served through the itinerary pages after the permission check.
 * The local implementation is temporary: once the shared file upload service of the common module
 * (Week08 task 2.2) is merged, the implementation delegates to it and this interface stays.
 */
public interface TransportFileStore {

    /** Saves an already validated file and returns its relative path for transports.vehicle_photo_path / receipt_path. */
    String save(MultipartFile file);

    Resource load(String path);

    /** Deletes the file; a missing file is ignored. */
    void delete(String path);
}
