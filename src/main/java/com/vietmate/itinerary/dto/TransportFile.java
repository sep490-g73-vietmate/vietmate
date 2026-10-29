package com.vietmate.itinerary.dto;

import org.springframework.core.io.Resource;

/** A stored vehicle photo or booking receipt, ready to be sent to a member of the trip (DR-50). */
public record TransportFile(Resource resource, String contentType, String fileName) {
}
