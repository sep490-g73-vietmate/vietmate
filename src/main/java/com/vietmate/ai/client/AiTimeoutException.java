package com.vietmate.ai.client;

/**
 * Thrown when an AI model or external Python AI service call exceeds the configured read/gateway timeout.
 */
public class AiTimeoutException extends AiServiceException {

    public AiTimeoutException(String message) {
        super(message);
    }

    public AiTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
