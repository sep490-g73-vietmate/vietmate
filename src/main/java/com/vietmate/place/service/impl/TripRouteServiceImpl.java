package com.vietmate.place.service.impl;

import com.vietmate.common.exception.NotFoundException;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.client.MapsApiException;
import com.vietmate.place.dto.LatLng;
import com.vietmate.place.dto.RouteInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.dto.TripRouteView;
import com.vietmate.place.service.PlaceRuleException;
import com.vietmate.place.service.PlaceService;
import com.vietmate.place.service.TripRouteService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    @Transactional(readOnly = true)
    public TripRouteView dayRoute(Long tripId, Long userId, Integer dayNumber, TravelMode mode) {
        permissionService.requireMember(tripId, userId);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new NotFoundException("Trip " + tripId));

        TravelMode selectedMode = mode == null ? TravelMode.DRIVE : mode;
        List<ItineraryDay> orderedDays = new ArrayList<>(trip.getDays());
        orderedDays.sort(Comparator.comparingInt(ItineraryDay::getDayNumber));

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

        ItineraryDay chosenDay = selectDay(orderedDays, dayNumber);
        int selectedDayNum = chosenDay == null ? 1 : chosenDay.getDayNumber();
        LocalDate selectedDate = chosenDay == null ? trip.getStartDate() : chosenDay.getDate();

        List<TripRouteView.Stop> stops = new ArrayList<>();
        int missingPoints = 0;
        if (chosenDay != null) {
            List<Activity> activities = new ArrayList<>(chosenDay.getActivities());
            activities.sort(Comparator.comparingInt(Activity::getSequence));
            int order = 1;
            for (Activity a : activities) {
                if (a.getLatitude() != null && a.getLongitude() != null) {
                    stops.add(new TripRouteView.Stop(
                            order++,
                            a.getSequence(),
                            a.getPlaceName(),
                            a.getAddress(),
                            a.getLatitude().doubleValue(),
                            a.getLongitude().doubleValue(),
                            a.getStartTime(),
                            a.getEndTime()
                    ));
                } else {
                    missingPoints++;
                }
            }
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
                mapsError
        );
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
