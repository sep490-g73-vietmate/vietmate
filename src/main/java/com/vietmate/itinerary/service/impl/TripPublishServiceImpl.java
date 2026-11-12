package com.vietmate.itinerary.service.impl;

import com.vietmate.common.util.TokenUtil;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.dto.PublishForm;
import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.itinerary.service.TripPublishService;
import com.vietmate.member.entity.TripCriteria;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.TripCriteriaService;
import com.vietmate.member.service.TripPermissionService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.NoSuchElementException;
import java.util.Set;

@Service
public class TripPublishServiceImpl implements TripPublishService {

    private static final Set<String> GENDERS = Set.of("ANY", "MALE", "FEMALE");

    private final TripRepository tripRepository;
    private final TripPermissionService permissionService;
    private final TripCriteriaService criteriaService;
    private final CurrentUserService currentUserService;

    public TripPublishServiceImpl(TripRepository tripRepository, TripPermissionService permissionService,
                                  TripCriteriaService criteriaService, CurrentUserService currentUserService) {
        this.tripRepository = tripRepository;
        this.permissionService = permissionService;
        this.criteriaService = criteriaService;
        this.currentUserService = currentUserService;
    }

    @Override
    @Transactional(readOnly = true)
    public PublishForm form(Long tripId, Long userId) {
        permissionService.requireOwner(tripId, userId);
        Trip trip = load(tripId);
        PublishForm f = new PublishForm();
        TripCriteria c = criteriaService.find(tripId).orElse(null);
        if (c == null) {
            f.setTravelStyle(trip.getTravelStyle());
            f.setInterests(InterestText.plain(trip.getInterests()));
            int free = (trip.getPartySize() == null ? 1 : trip.getPartySize()) - (int) permissionService.activeMemberCount(tripId);
            f.setOpenSlots(Math.max(1, free));
            return f;
        }
        f.setOpenSlots(c.getOpenSlots().intValue());
        f.setMinAge(c.getMinAge() == null ? null : c.getMinAge().intValue());
        f.setMaxAge(c.getMaxAge() == null ? null : c.getMaxAge().intValue());
        f.setGender(c.getGender());
        f.setMinBudget(c.getMinBudget());
        f.setMaxBudget(c.getMaxBudget());
        f.setInterests(InterestText.plain(c.getInterests()));
        f.setTravelStyle(c.getTravelStyle() == null ? null : TripTravelStyle.valueOf(c.getTravelStyle()));
        return f;
    }

    @Override
    @Transactional
    public void publish(Long tripId, Long userId, PublishForm f) {
        permissionService.requireOwner(tripId, userId);
        Trip trip = load(tripId);
        if (!currentUserService.brief(userId).verified()) {
            throw new ItineraryRuleException("Chỉ tài khoản đã xác minh danh tính mới được công khai chuyến đi.");
        }
        if (trip.getStatus() == TripStatus.COMPLETED || !trip.getStartDate().isAfter(LocalDate.now())) {
            throw new ItineraryRuleException("Chỉ công khai được chuyến đi chưa bắt đầu.");
        }
        if (f.getMinAge() != null && f.getMaxAge() != null && f.getMaxAge() < f.getMinAge()) {
            throw new ItineraryRuleException("Tuổi tối đa phải lớn hơn hoặc bằng tuổi tối thiểu.");
        }
        if (f.getMinBudget() != null && f.getMaxBudget() != null && f.getMaxBudget().compareTo(f.getMinBudget()) < 0) {
            throw new ItineraryRuleException("Ngân sách tối đa phải lớn hơn hoặc bằng ngân sách tối thiểu.");
        }
        TripCriteria c = criteriaService.findOrNew(tripId);
        c.setOpenSlots(f.getOpenSlots().byteValue());
        c.setMinAge(f.getMinAge() == null ? null : f.getMinAge().byteValue());
        c.setMaxAge(f.getMaxAge() == null ? null : f.getMaxAge().byteValue());
        c.setGender(f.getGender() != null && GENDERS.contains(f.getGender()) ? f.getGender() : "ANY");
        c.setMinBudget(f.getMinBudget());
        c.setMaxBudget(f.getMaxBudget());
        c.setInterests(f.getInterests() == null || f.getInterests().isBlank() ? null : f.getInterests().trim());
        c.setTravelStyle(f.getTravelStyle() == null ? null : f.getTravelStyle().name());
        criteriaService.save(c);
        if (trip.getStatus() == TripStatus.DRAFT) {
            trip.setStatus(TripStatus.UPCOMING);   // DR-52: published itineraries are trips and never return to DRAFT
        }
        trip.setPublished(true);
        trip.setPublishedAt(LocalDateTime.now());
    }

    @Override
    @Transactional
    public void unpublish(Long tripId, Long userId) {
        permissionService.requireOwner(tripId, userId);
        load(tripId).setPublished(false);
    }

    @Override
    @Transactional
    public String createShareLink(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        String token = TokenUtil.generateRandomToken();
        load(tripId).setShareTokenHash(TokenUtil.sha256Hex(token));
        return token;
    }

    @Override
    @Transactional(readOnly = true)
    public ItineraryView viewShared(String token) {
        Trip trip = tripRepository.findByShareTokenHash(TokenUtil.sha256Hex(token == null ? "" : token.trim()))
                .orElseThrow(() -> new NoSuchElementException("Share link"));
        return ItineraryViews.of(trip, false);
    }

    @Override
    @Transactional
    public Long copy(Long tripId, Long userId) {
        Trip source = load(tripId);
        if (!source.isPublished() && !permissionService.isActiveMember(tripId, userId)) {
            throw new AccessDeniedException("Trip " + tripId + " cannot be copied by user " + userId);
        }
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        LocalDate start = source.getStartDate().isBefore(tomorrow) ? tomorrow : source.getStartDate();
        long shift = start.toEpochDay() - source.getStartDate().toEpochDay();
        Trip copy = new Trip();
        copy.setOwnerId(userId);
        copy.setTitle(limit(source.getTitle() + " (bản sao)", 150));
        copy.setDescription(source.getDescription());
        copy.setDestination(source.getDestination());
        copy.setStartDate(start);
        copy.setEndDate(source.getEndDate().plusDays(shift));
        copy.setBudget(source.getBudget());
        copy.setPartySize(source.getPartySize());
        copy.setInterests(source.getInterests());
        copy.setTravelStyle(source.getTravelStyle());
        copy.setCopiedFromTripId(source.getId());
        for (ItineraryDay d : source.getDays()) {
            ItineraryDay day = new ItineraryDay(d.getDayNumber(), d.getDate().plusDays(shift));
            day.setNote(d.getNote());
            copy.addDay(day);
            for (Activity a : d.getActivities()) {
                day.addActivity(copyOf(a));   // transport bookings and locks belong to the original group
            }
        }
        Trip saved = tripRepository.save(copy);
        permissionService.addOwner(saved.getId(), userId);
        return saved.getId();
    }

    private static Activity copyOf(Activity a) {
        Activity c = new Activity();
        c.setSequence(a.getSequence());
        c.setActivityType(a.getActivityType());
        c.setPlaceId(a.getPlaceId());
        c.setPlaceName(a.getPlaceName());
        c.setAddress(a.getAddress());
        c.setLatitude(a.getLatitude());
        c.setLongitude(a.getLongitude());
        c.setStartTime(a.getStartTime());
        c.setEndTime(a.getEndTime());
        c.setEstimatedCost(a.getEstimatedCost());
        c.setDetails(a.getDetails());
        c.setReason(a.getReason());
        return c;
    }

    private static String limit(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private Trip load(Long tripId) {
        return tripRepository.findById(tripId).orElseThrow(() -> new NoSuchElementException("Trip " + tripId + " not found"));
    }
}
