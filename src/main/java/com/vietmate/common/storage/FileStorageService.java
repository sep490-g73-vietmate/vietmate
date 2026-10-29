package com.vietmate.common.storage;

import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;

public interface FileStorageService {
    String ID_CARD_FOLDER = "uploads/private/id-cards";

    String storePrivateIdFile(MultipartFile file) throws IOException;

    void deletePrivateFile(String relativePath);
}

