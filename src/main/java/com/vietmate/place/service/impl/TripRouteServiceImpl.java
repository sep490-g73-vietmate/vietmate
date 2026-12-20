package com.vietmate.place.service.impl;

import com.vietmate.common.exception.NotFoundException;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.client.MapsApiException;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.PlaceSearchForm;
import com.vietmate.place.dto.PlaceSummary;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.dto.TripRouteView;
import com.vietmate.place.service.PlaceRuleException;
import com.vietmate.place.service.PlaceService;
import com.vietmate.place.service.TripRouteService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
public class TripRouteServiceImpl implements TripRouteService {

    private final TripRepository tripRepository;
    private final TripPermissionService permissionService;
    private final PlaceService placeService;

    public TripRouteServiceImpl(TripRepository tripRepository,
                                TripPermissionService permissionService,
                                PlaceService placeService) {
        this.tripRepository = tripRepository;
        this.permissionService = permissionService;
        this.placeService = placeService;
    }

    @Override
    @Transactional
    public TripRouteView dayRoute(Long tripId, Long userId, Integer dayNumber, TravelMode mode) {
        permissionService.requireMember(tripId, userId);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new NotFoundException("Trip " + tripId));

        TravelMode selectedMode = mode == null ? TravelMode.DRIVE : mode;
        List<ItineraryDay> orderedDays = new ArrayList<>(trip.getDays());
        orderedDays.sort(Comparator.comparingInt(ItineraryDay::getDayNumber));

        ItineraryDay chosenDay = selectDay(orderedDays, dayNumber);
        int selectedDayNum = chosenDay == null ? 1 : chosenDay.getDayNumber();
        LocalDate selectedDate = chosenDay == null ? trip.getStartDate() : chosenDay.getDate();

        List<TripRouteView.Stop> stops = new ArrayList<>();
        List<Activity> dayActivities = new ArrayList<>();
        int missingPoints = 0;
        if (chosenDay != null) {
            dayActivities.addAll(chosenDay.getActivities());
            dayActivities.sort(Comparator.comparingInt(a -> a.getSequence() == null ? 0 : a.getSequence()));
            int order = 1;
            int fallbackSeq = 1;
            LatLng prevResolved = null;
            for (Activity a : dayActivities) {
                int seq = a.getSequence() != null ? a.getSequence() : fallbackSeq;
                fallbackSeq++;
                LatLng resolved = resolveActivityCoords(a, trip.getDestination(), prevResolved);
                if (resolved != null) {
                    prevResolved = resolved;
                    stops.add(new TripRouteView.Stop(
                            order++,
                            seq,
                            a.getPlaceName(),
                            a.getAddress(),
                            resolved.latitude(),
                            resolved.longitude(),
                            a.getStartTime(),
                            a.getEndTime()
                    ));
                } else {
                    missingPoints++;
                }
            }
        }

        List<TripRouteView.DayTab> dayTabs = new ArrayList<>();
        for (ItineraryDay d : orderedDays) {
            int withCoords = 0;
            for (Activity a : d.getActivities()) {
                if (a.getLatitude() != null && a.getLongitude() != null) {
                    withCoords++;
                }
            }
            dayTabs.add(new TripRouteView.DayTab(
                    d.getId(),
                    d.getDayNumber(),
                    d.getDate(),
                    withCoords,
                    d.getActivities().size()
            ));
        }

        List<TripRouteView.Leg> legs = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        String mapsError = null;
        int totalDistance = 0;
        int totalDuration = 0;

        if (stops.size() >= 2) {
            if (!placeService.available()) {
                mapsError = PlaceServiceImpl.NOT_CONFIGURED;
            } else {
                for (int i = 0; i < stops.size() - 1; i++) {
                    TripRouteView.Stop from = stops.get(i);
                    TripRouteView.Stop to = stops.get(i + 1);
                    LatLng fromPt = new LatLng(from.latitude(), from.longitude());
                    LatLng toPt = new LatLng(to.latitude(), to.longitude());

                    if (fromPt.equals(toPt)) {
                        legs.add(new TripRouteView.Leg(i + 1, from, to, 0, 0, null, false, null));
                        continue;
                    }

                    try {
                        Optional<RouteInfo> routeOpt = placeService.route(fromPt, toPt, selectedMode);
                        if (routeOpt.isPresent()) {
                            RouteInfo r = routeOpt.get();
                            legs.add(new TripRouteView.Leg(
                                    i + 1,
                                    from,
                                    to,
                                    r.distanceMeters(),
                                    r.durationMinutes(),
                                    r.encodedPolyline(),
                                    false,
                                    null
                            ));
                            totalDistance += r.distanceMeters();
                            totalDuration += r.durationMinutes();
                        } else {
                            // Alternate Flow 3a (MSG79): No road route found between two points -> straight line fallback
                            String msg79 = "Không tìm thấy đường bộ giữa " + from.name() + " và " + to.name() + ".";
                            warnings.add(msg79);
                            legs.add(new TripRouteView.Leg(
                                    i + 1,
                                    from,
                                    to,
                                    0,
                                    0,
                                    null,
                                    true,
                                    msg79
                            ));
                        }
                    } catch (PlaceRuleException | MapsApiException e) {
                        // Alternate Flow 3b (MSG08): Google Maps fails -> show MSG08 and still display stops without route lines
                        mapsError = PlaceServiceImpl.UNAVAILABLE;
                        legs.clear();
                        warnings.clear();
                        totalDistance = 0;
                        totalDuration = 0;
                        break;
                    }
                }
            }
        }

        // Build 1-to-1 timelineItems matching the outer itinerary sequence (1..N) without dropping unpinned stops
        List<TripRouteView.TimelineItem> timelineItems = new ArrayList<>(dayActivities.size());
        int stopCursor = 0;
        int fbSeq = 1;
        for (Activity a : dayActivities) {
            int seq = a.getSequence() != null ? a.getSequence() : fbSeq;
            fbSeq++;
            boolean pinned = stopCursor < stops.size() && stops.get(stopCursor).sequence() == seq;
            if (pinned) {
                TripRouteView.Leg outLeg = stopCursor < legs.size() ? legs.get(stopCursor) : null;
                timelineItems.add(new TripRouteView.TimelineItem(
                        seq, stopCursor, a.getPlaceName(), a.getAddress(), true,
                        a.getStartTime(), a.getEndTime(), outLeg));
                stopCursor++;
            } else {
                timelineItems.add(new TripRouteView.TimelineItem(
                        seq, null, a.getPlaceName(), a.getAddress(), false,
                        a.getStartTime(), a.getEndTime(), null));
            }
        }

        return new TripRouteView(
                trip.getId(),
                trip.getTitle(),
                trip.getDestination(),
                selectedDayNum,
                selectedDate,
                selectedMode,
                dayTabs,
                stops,
                missingPoints,
                legs,
                totalDistance,
                totalDuration,
                warnings,
                mapsError,
                timelineItems
        );
    }

    private LatLng resolveActivityCoords(Activity a, String destination, LatLng prevStopLoc) {
        LatLng destCenter = com.vietmate.place.client.PlacesClient.knownDestinationCenter(destination);
        // DEF-28: a stop whose own address is outside the destination (e.g. the departure coach station in
        // Hà Nội of a Hà Giang trip) stays where it is; only stops of the destination are held to 110 km.
        boolean elsewhere = addressOutside(a.getAddress(), destination);
        if (elsewhere) {
            destCenter = null;
        }
        if (a.getLatitude() != null && a.getLongitude() != null) {
            LatLng cur = new LatLng(a.getLatitude().doubleValue(), a.getLongitude().doubleValue());
            if (destCenter == null || cur.haversineKm(destCenter) <= 110.0) {
                return cur;
            }
            // Out-of-province coordinates (e.g. matched Hanoi when destination is Nha Trang)
            a.setLatitude(null);
            a.setLongitude(null);
        }
        // If this is an AI/catalog place (has placeId, reason, or address) that was saved before geocoding, resolve it via PlaceService
        boolean hasPlaceContext = (a.getPlaceId() != null && !a.getPlaceId().isBlank())
                || (a.getReason() != null && !a.getReason().isBlank())
                || (a.getAddress() != null && !a.getAddress().isBlank());
        if (hasPlaceContext && placeService.available()) {
            LatLng bias = (!elsewhere && prevStopLoc != null) ? prevStopLoc : destCenter;
            Double biasLat = bias != null ? bias.latitude() : null;
            Double biasLng = bias != null ? bias.longitude() : null;
            List<String> queries = new ArrayList<>(2);
            if (a.getPlaceName() != null && !a.getPlaceName().isBlank()) {
                queries.add(elsewhere && a.getAddress() != null && !a.getAddress().isBlank()
                        ? a.getPlaceName() + ", " + a.getAddress()
                        : a.getPlaceName() + (destination != null && !destination.isBlank() ? ", " + destination : ""));
            }
            if (a.getAddress() != null && !a.getAddress().isBlank()) {
                String cleanAddr = a.getAddress().replaceAll("^[,\\s]+", "").trim();
                if (!cleanAddr.isEmpty()) {
                    queries.add(cleanAddr);
                }
            }
            for (String query : queries) {
                try {
                    List<PlaceSummary> matches = placeService.search(new PlaceSearchForm(query, null, null, null, biasLat, biasLng));
                    for (PlaceSummary m : matches) {
                        // DEF-112: "Bến xe Mỹ Đình, Hà Nội" must not be matched with a station in Nam Định
                        if (m.location() != null && !(elsewhere && addressOutside(m.address(), cityOf(a.getAddress())))) {
                            boolean withinDest = destCenter == null || m.location().haversineKm(destCenter) <= 110.0;
                            boolean reasonableFromPrev = elsewhere || prevStopLoc == null || prevStopLoc.haversineKm(m.location()) <= 55.0;
                            if (withinDest && reasonableFromPrev) {
                                a.setLatitude(BigDecimal.valueOf(m.location().latitude()).setScale(7, RoundingMode.HALF_UP));
                                a.setLongitude(BigDecimal.valueOf(m.location().longitude()).setScale(7, RoundingMode.HALF_UP));
                                return m.location();
                            }
                        }
                    }
                } catch (Exception ignored) {
                    // Try next fallback query or keep as missing point
                }
            }
        }
        // No real location found: the stop stays without coordinates and is listed as a warning (UC058)
        return null;
    }

    /** True when the stop has an address that does not name the trip destination (accents and case ignored). */
    public static boolean addressOutside(String address, String destination) {
        if (address == null || address.isBlank() || destination == null || destination.isBlank()) {
            return false;
        }
        return !plain(address).contains(plain(destination));
    }

    /** The last part of an address ("Bến xe Mỹ Đình, Hà Nội" → "Hà Nội"); null when the address has one part only. */
    private static String cityOf(String address) {
        int i = address == null ? -1 : address.lastIndexOf(',');
        return i < 0 ? null : address.substring(i + 1).trim().replaceFirst("(?iu)^(tỉnh|thành phố|tp\\.?)\\s+", "");
    }

    private static String plain(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd').replace('Đ', 'D').toLowerCase(java.util.Locale.ROOT).trim();
    }

    private static ItineraryDay selectDay(List<ItineraryDay> days, Integer dayNumber) {
        if (days.isEmpty()) {
            return null;
        }
        if (dayNumber != null) {
            for (ItineraryDay d : days) {
                if (d.getDayNumber() != null && d.getDayNumber().intValue() == dayNumber.intValue()) {
                    return d;
                }
            }
        }
        return days.get(0);
    }
}
