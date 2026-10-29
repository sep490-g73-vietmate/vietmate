package com.vietmate.place.service;

import com.vietmate.common.exception.BusinessException;

/** Invalid search input, a broken live-location rule, or Google Maps being unavailable; the message is shown to the user. */
public class PlaceRuleException extends BusinessException {

    public PlaceRuleException(String message) {
        super(message);
    }
}
