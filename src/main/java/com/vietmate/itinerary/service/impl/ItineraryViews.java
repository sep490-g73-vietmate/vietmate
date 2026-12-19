package com.vietmate.itinerary.service.impl;

import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ActivityType;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Transport;
import com.vietmate.itinerary.entity.Trip;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Builds the page data of an itinerary; call inside a transaction (open-in-view is off). */
final class ItineraryViews {

    private ItineraryViews() {
    }

    static ItineraryView of(Trip t, boolean canEdit) {
        BigDecimal total = BigDecimal.ZERO;
        List<ItineraryView.Day> days = new ArrayList<>();
        for (ItineraryDay d : t.getDays()) {
            BigDecimal dayTotal = BigDecimal.ZERO;
            List<ItineraryView.Item> items = new ArrayList<>();
            for (Activity a : d.getActivities()) {
                dayTotal = dayTotal.add(a.getEstimatedCost());
                Transport tr = a.getTransport();
                ItineraryView.TransportInfo info = tr == null ? null : new ItineraryView.TransportInfo(tr.getVehicleType(),
                        tr.getDepartureTime(), tr.getArrivalTime(), tr.getNote(),
                        tr.getVehiclePhotoPath() != null, tr.getReceiptPath() != null);
                items.add(new ItineraryView.Item(a.getId(), a.getSequence(), a.getPlaceId(), a.getPlaceName(), a.getAddress(),
                        a.getLatitude(), a.getLongitude(), a.getStartTime(), a.getEndTime(), a.getEstimatedCost(),
                        a.getDetails(), a.getReason(), a.isLocked(), a.getActivityType() == ActivityType.CUSTOM, info,
                        a.getActivityType()));
            }
            total = total.add(dayTotal);
            days.add(new ItineraryView.Day(d.getId(), d.getDayNumber(), d.getDate(), dayNote(d), dayTotal, items));
        }
        return new ItineraryView(t.getId(), t.getTitle(), t.getDescription(), t.getDestination(), t.getStartDate(), t.getEndDate(),
                t.getBudget(), t.getPartySize(), t.getTravelStyle(), t.getInterests(), t.getStatus(), t.isPublished(),
                canEdit, total, days,
                t.getDayCount() == null ? Math.max(1, days.size()) : t.getDayCount(),
                t.getNightCount() == null ? Math.max(0, days.size() - 1) : t.getNightCount(),
                t.getBudgetMin(), t.getBudgetMax());
    }

    /** On a two-destination trip (UC041) the day note starts with the area of the day. */
    static String dayNote(ItineraryDay d) {
        String dest = d.getDestination();
        if (dest == null || dest.isBlank()) {
            return d.getNote();
        }
        String note = d.getNote();
        return note == null || note.isBlank() ? "📍 " + dest.trim() : "📍 " + dest.trim() + " · " + note;
    }
}
