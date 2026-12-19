package com.vietmate.itinerary.service;

import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.dto.PublishForm;

/** UC046 publish, UC047 unpublish, UC049 view-only link, UC050 copy. */
public interface TripPublishService {

    /** Current criteria of the trip, or the defaults for a first publish; Trip Owner only. */
    PublishForm form(Long tripId, Long userId);

    /** Only a verified account (GBR-17) publishes, before the trip starts and with places open (DR-12). */
    void publish(Long tripId, Long userId, PublishForm form);

    void unpublish(Long tripId, Long userId);

    /** Creates a new view-only link and returns its token; the older link stops working and only the hash is stored. */
    String createShareLink(Long tripId, Long userId);

    /** The itinerary behind a view-only link, without any editing rights. */
    ItineraryView viewShared(String token);

    /** Copies a public itinerary, or one the user is a member of, into a new DRAFT of the user and returns its id. */
    Long copy(Long tripId, Long userId);

    /** UC117 recommended trip: read-only itinerary of a trip that the caller checked is a visible recommended trip. */
    ItineraryView viewRecommended(Long tripId);

    /** UC050 from a recommended trip: copies it without the member / public check (the caller checked it is recommended). */
    Long copyRecommended(Long tripId, Long userId);
}
