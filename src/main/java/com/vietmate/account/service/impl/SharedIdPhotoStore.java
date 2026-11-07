package com.vietmate.account.service.impl;

import com.vietmate.account.service.IdPhotoStore;
import com.vietmate.account.service.VerificationRuleException;
import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.util.NoSuchElementException;

/** Keeps ID photos in the private folder of the shared file upload service; only the Admin can open them (GBR-17). */
@Component
public class SharedIdPhotoStore implements IdPhotoStore {

    private final FileStorageService storage;

    public SharedIdPhotoStore(FileStorageService storage) {
        this.storage = storage;
    }

    @Override
    public String save(MultipartFile file) {
        try {
            return storage.store(file, FileStorageService.ID_CARD_FOLDER, FileRules.IMAGE_5MB).path();
        } catch (FileStorageException e) {
            throw new VerificationRuleException(e.getMessage());
        }
    }

    @Override
    public Resource load(String path) {
        try {
            return storage.load(path);
        } catch (FileStorageException e) {
            throw new NoSuchElementException("ID photo " + path + " not found");
        }
    }

    @Override
    public void delete(String path) {
        if (path != null) {
            storage.delete(path);
        }
    }
}
