package com.vietmate.itinerary.service;

/** A business rule of the itinerary module was broken; the message is shown to the user. */
public class ItineraryRuleException extends RuntimeException {

    public ItineraryRuleException(String message) {
        super(message);
    }
}
