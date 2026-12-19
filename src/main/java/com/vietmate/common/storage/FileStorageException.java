package com.vietmate.common.storage;

import com.vietmate.common.exception.BusinessException;

/** The upload was refused (wrong type, too large, empty) or the file could not be read or written. */
public class FileStorageException extends BusinessException {

    public FileStorageException(String message) {
        super(message);
    }

    public FileStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
