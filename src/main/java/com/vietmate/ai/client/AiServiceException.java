package com.vietmate.ai.client;

/**
 * Thrown when the AI model or service (API-01) fails after retries or exceeds the 60-second timeout.
 */
public class AiServiceException extends RuntimeException {

    public AiServiceException(String message) {
        super(message);
    }

    public AiServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}

