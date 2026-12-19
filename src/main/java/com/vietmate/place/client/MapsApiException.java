package com.vietmate.place.client;

/** Google Maps Platform could not be called (missing key, network error, quota, invalid request). */
public class MapsApiException extends RuntimeException {

    public MapsApiException(String message) {
        super(message);
    }

    public MapsApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
