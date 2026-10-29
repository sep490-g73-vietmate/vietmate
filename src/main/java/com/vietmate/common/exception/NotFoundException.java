package com.vietmate.common.exception;

/** The requested record does not exist or the user may not know that it exists (shown as 404). */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
