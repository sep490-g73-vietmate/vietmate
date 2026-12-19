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
        f.setStartDate(trip.getStartDate());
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
        if (trip.getStatus() == TripStatus.COMPLETED || trip.getStatus() == TripStatus.ONGOING) {
            throw new ItineraryRuleException("Chỉ công khai được chuyến đi chưa bắt đầu.");
        }
        // UC046 steps 2, 4, 5: the travel dates are fixed here; a start date is required and must be in the future
        LocalDate start = f.getStartDate() != null ? f.getStartDate() : trip.getStartDate();
        if (start == null) {
            throw new ItineraryRuleException("Vui lòng chọn ngày đi để công khai chuyến đi.");
        }
        if (!start.isAfter(LocalDate.now())) {
            throw new ItineraryRuleException("Ngày đi phải sau hôm nay; chỉ công khai được chuyến đi chưa bắt đầu.");
        }
        if (start.getYear() > 2100) {
            throw new ItineraryRuleException("Năm khởi hành không hợp lệ (tối đa năm 2100).");
        }
        int partySize = trip.getPartySize() == null ? 1 : trip.getPartySize();
        int currentMembers = Math.max(1, (int) permissionService.activeMemberCount(tripId));
        int maxOpenSlots = Math.max(0, partySize - currentMembers);
        if (maxOpenSlots <= 0) {
            throw new ItineraryRuleException("Chuyến đi đã đủ " + partySize + " thành viên, không còn chỗ trống để công khai.");
        }
        if (f.getOpenSlots() == null || f.getOpenSlots() < 1 || f.getOpenSlots() > maxOpenSlots) {
            throw new ItineraryRuleException("Số chỗ tìm thêm chỉ được từ 1 đến " + maxOpenSlots + " (theo số chỗ còn trống của chuyến).");
        }
        java.math.BigDecimal maxAllowedBudget = new java.math.BigDecimal("999999999999");
        if (f.getMinBudget() != null && f.getMinBudget().compareTo(maxAllowedBudget) > 0) {
            throw new ItineraryRuleException("Ngân sách tối thiểu tối đa 12 chữ số.");
        }
        if (f.getMaxBudget() != null && f.getMaxBudget().compareTo(maxAllowedBudget) > 0) {
            throw new ItineraryRuleException("Ngân sách tối đa tối đa 12 chữ số.");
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
        fixDates(trip, start);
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
        return copyOf(source, userId);
    }

    @Override
    @Transactional(readOnly = true)
    public ItineraryView viewRecommended(Long tripId) {
        return ItineraryViews.of(load(tripId), false);
    }

    @Override
    @Transactional
    public Long copyRecommended(Long tripId, Long userId) {
        return copyOf(load(tripId), userId);
    }

    private Long copyOf(Trip source, Long userId) {
        // UC050: the copy is a new itinerary without travel dates (fixed later when it is published, UC046)
        boolean ownTrip = userId != null && userId.equals(source.getOwnerId());
        Trip copy = new Trip();
        copy.setOwnerId(userId);
        copy.setTitle(limit(source.getTitle() + " (bản sao)", 150));
        copy.setDescription(source.getDescription());
        copy.setDestination(source.getDestination());
        copy.setDayCount(source.getDayCount() == null ? (byte) Math.max(1, source.getDays().size()) : source.getDayCount());
        copy.setNightCount(source.getNightCount());
        copy.setBudgetMin(source.getBudgetMin());
        copy.setBudgetMax(source.getBudgetMax());
        copy.setBudget(source.getBudget());
        copy.setPartySize(source.getPartySize());
        copy.setInterests(source.getInterests());
        copy.setTravelStyle(source.getTravelStyle());
        copy.setCopiedFromTripId(source.getId());
        for (ItineraryDay d : source.getDays()) {
            ItineraryDay day = new ItineraryDay(d.getDayNumber(), null);
            day.setNote(d.getNote());
            day.setDestination(d.getDestination());
            copy.addDay(day);
            for (Activity a : d.getActivities()) {
                day.addActivity(copyOf(a, ownTrip));   // transport bookings and locks belong to the original group
            }
        }
        Trip saved = tripRepository.save(copy);
        permissionService.addOwner(saved.getId(), userId);
        return saved.getId();
    }

    private static Activity copyOf(Activity a, boolean ownTrip) {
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
        // The note of an activity is written for the own group ("gặp Lan ở cổng, số …"): it never goes to another
        // person. On a meal / hotel card the field holds the price range, which is part of the plan.
        boolean card = a.getActivityType() == com.vietmate.itinerary.entity.ActivityType.MEAL
                || a.getActivityType() == com.vietmate.itinerary.entity.ActivityType.STAY;
        c.setDetails(ownTrip || card ? a.getDetails() : null);
        c.setReason(a.getReason());
        return c;
    }

    /** The trip gets its travel dates: end = start + days - 1 and day n = start + n - 1 (DR-08). */
    private static void fixDates(Trip trip, LocalDate start) {
        int days = trip.getDayCount() == null ? Math.max(1, trip.getDays().size()) : trip.getDayCount();
        trip.setStartDate(start);
        trip.setEndDate(start.plusDays(days - 1L));
        for (ItineraryDay d : trip.getDays()) {
            d.setDate(start.plusDays(d.getDayNumber() - 1L));
        }
    }

    private static String limit(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private Trip load(Long tripId) {
        return tripRepository.findById(tripId).orElseThrow(() -> new NoSuchElementException("Trip " + tripId + " not found"));
    }
}
