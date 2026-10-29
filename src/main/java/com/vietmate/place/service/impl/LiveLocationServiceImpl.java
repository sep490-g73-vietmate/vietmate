package com.vietmate.place.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.place.dto.MemberLocation;
import com.vietmate.place.dto.TripMapView;
import com.vietmate.place.entity.LocationShare;
import com.vietmate.place.repository.LocationShareRepository;
import com.vietmate.place.service.LiveLocationService;
import com.vietmate.place.service.PlaceRuleException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * TODO(Bắc): trips are read with TripRepository because ItineraryService has no read method for other modules yet.
 * TODO(Long): member names are read with UserRepository until the account module offers a lookup service.
 */
@Service
public class LiveLocationServiceImpl implements LiveLocationService {

    private final LocationShareRepository shareRepository;
    private final TripRepository tripRepository;
    private final TripPermissionService permissionService;
    private final UserRepository userRepository;
    private final Clock clock;

    @Autowired
    public LiveLocationServiceImpl(LocationShareRepository shareRepository, TripRepository tripRepository,
                                   TripPermissionService permissionService, UserRepository userRepository) {
        this(shareRepository, tripRepository, permissionService, userRepository, Clock.systemDefaultZone());
    }

    /** For tests: a fixed clock decides which positions are stale. */
    public LiveLocationServiceImpl(LocationShareRepository shareRepository, TripRepository tripRepository,
                                   TripPermissionService permissionService, UserRepository userRepository, Clock clock) {
        this.shareRepository = shareRepository;
        this.tripRepository = tripRepository;
        this.permissionService = permissionService;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public TripMapView map(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Trip trip = trip(tripId);
        List<TripMapView.Stop> stops = new ArrayList<>();
        int missing = 0;
        for (ItineraryDay day : trip.getDays()) {
            for (Activity a : day.getActivities()) {
                if (a.getLatitude() == null || a.getLongitude() == null) {
                    missing++;
                    continue;
                }
                stops.add(new TripMapView.Stop(day.getDayNumber(), a.getSequence(), a.getPlaceName(), a.getAddress(),
                        a.getLatitude().doubleValue(), a.getLongitude().doubleValue(), a.getStartTime(), a.getEndTime()));
            }
        }
        boolean sharing = shareRepository.findByTripIdAndUserId(tripId, userId).map(LocationShare::isActive).orElse(false);
        boolean live = trip.getStatus() == TripStatus.ONGOING;
        return new TripMapView(trip.getId(), trip.getTitle(), trip.getDestination(), trip.getStatus(),
                stops, missing, live, live && sharing);
    }

    @Override
    @Transactional
    public void share(Long tripId, Long userId, double latitude, double longitude) {
        permissionService.requireMember(tripId, userId);
        if (Double.isNaN(latitude) || Double.isNaN(longitude)
                || latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
            throw new PlaceRuleException("Tọa độ không hợp lệ.");
        }
        if (trip(tripId).getStatus() != TripStatus.ONGOING) {
            throw new PlaceRuleException("Chỉ chia sẻ được vị trí khi chuyến đi đang diễn ra.");
        }
        LocationShare share = shareRepository.findByTripIdAndUserId(tripId, userId)
                .orElseGet(() -> new LocationShare(tripId, userId));
        share.moveTo(scale(latitude), scale(longitude));
        share.setUpdatedAt(LocalDateTime.now(clock));
        shareRepository.save(share);
    }

    @Override
    @Transactional
    public void stop(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        shareRepository.findByTripIdAndUserId(tripId, userId).ifPresent(share -> {
            share.setActive(false);
            shareRepository.save(share);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<MemberLocation> locations(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        if (trip(tripId).getStatus() != TripStatus.ONGOING) {
            return List.of();
        }
        // A member who left keeps a row until JOB-05 runs, but their position is no longer shown.
        List<LocationShare> shares = shareRepository.findByTripIdAndActiveTrue(tripId).stream()
                .filter(s -> s.getUserId().equals(userId) || permissionService.isActiveMember(tripId, s.getUserId()))
                .toList();
        Map<Long, String> names = userRepository.findAllById(shares.stream().map(LocationShare::getUserId).toList())
                .stream().collect(Collectors.toMap(User::getId, User::getFullName, (a, b) -> a));
        LocalDateTime staleBefore = LocalDateTime.now(clock).minus(STALE_AFTER);
        return shares.stream()
                .map(s -> new MemberLocation(s.getUserId(), names.getOrDefault(s.getUserId(), "Thành viên"),
                        s.getLatitude().doubleValue(), s.getLongitude().doubleValue(), s.getUpdatedAt(),
                        s.getUpdatedAt().isBefore(staleBefore), s.getUserId().equals(userId)))
                .sorted(Comparator.comparing(MemberLocation::me).reversed().thenComparing(MemberLocation::name))
                .toList();
    }

    @Override
    @Transactional
    public int purgeNotNeeded() {
        return shareRepository.deleteNotNeeded();
    }

    private Trip trip(Long tripId) {
        return tripRepository.findById(tripId).orElseThrow(() -> new NotFoundException("Trip " + tripId));
    }

    private static BigDecimal scale(double value) {
        return BigDecimal.valueOf(value).setScale(7, RoundingMode.HALF_UP);
    }
}
