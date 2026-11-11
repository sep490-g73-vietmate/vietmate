package com.vietmate.itinerary.service.impl;

import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.itinerary.service.TransportFileStore;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.util.NoSuchElementException;

/** Keeps transport files in a private folder of the shared file upload service, never served as static content (DR-50). */
@Component
public class SharedTransportFileStore implements TransportFileStore {

    static final String FOLDER = "private/transports";

    private final FileStorageService storage;

    public SharedTransportFileStore(FileStorageService storage) {
        this.storage = storage;
    }

    @Override
    public String save(MultipartFile file) {
        try {
            return storage.store(file, FOLDER, FileRules.IMAGE_OR_PDF_5MB).path();
        } catch (FileStorageException e) {
            throw new ItineraryRuleException(e.getMessage());
        }
    }

    @Override
    public Resource load(String path) {
        try {
            return storage.load(path);
        } catch (FileStorageException e) {
            throw new NoSuchElementException("Transport file " + path + " not found");
        }
    }

    @Override
    public void delete(String path) {
        if (path != null) {
            storage.delete(path);
        }
    }
}
