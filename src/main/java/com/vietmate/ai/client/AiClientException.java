package com.vietmate.ai.client;

/** Gemini could not be called or returned no usable text. */
public class AiClientException extends RuntimeException {

    private final boolean retryable;

    public AiClientException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public AiClientException(String message, Throwable cause, boolean retryable) {
        super(message, cause);
        this.retryable = retryable;
    }

    /** True for timeouts, 429 and 5xx answers, which are worth another attempt. */
    public boolean retryable() {
        return retryable;
    }
}
