package com.vietmate.itinerary.service;

import com.vietmate.itinerary.dto.NearbyPlace;
import com.vietmate.itinerary.dto.SlotAnchor;

import java.util.List;

/**
 * Finds 3 – 5 real restaurants (MEAL) or hotels (STAY) around the anchor of a meal / overnight card (UC044,
 * supervisor's comment 26/11). Implemented by the AI / place module (Weekly W12-6.6, task A9 of Tùng); the
 * itinerary pages hide the button while no implementation is present.
 */
public interface NearbySlotFinder {

    /** Sorted by distance; empty when nothing suitable is found. Never contains administrative areas. */
    List<NearbyPlace> find(SlotAnchor anchor, int limit);
}
