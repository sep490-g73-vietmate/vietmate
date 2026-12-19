package com.vietmate.ai.service.impl;

import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.place.dto.LatLng;

import java.util.List;

/** Test access to package-private helpers of {@link AiItineraryServiceImpl}. */
public final class AiItineraryServiceImplAccess {

    private AiItineraryServiceImplAccess() {
    }

    public static List<CandidatePlace> withinRadius(List<CandidatePlace> found, LatLng anchor, double radiusKm, double wideKm) {
        return AiItineraryServiceImpl.withinRadius(found, anchor, radiusKm, wideKm);
    }
}
