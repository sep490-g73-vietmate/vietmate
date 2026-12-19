package com.vietmate.groupplan.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.groupplan.dto.ApproveSuggestionForm;
import com.vietmate.groupplan.dto.CreateSuggestionForm;
import com.vietmate.groupplan.dto.SuggestionDayOptionDto;
import com.vietmate.groupplan.dto.SuggestionItemViewDto;
import com.vietmate.groupplan.dto.SuggestionMemberViewDto;
import com.vietmate.groupplan.dto.SuggestionPageViewDto;
import com.vietmate.groupplan.entity.ActivitySuggestion;
import com.vietmate.groupplan.entity.SuggestionStatus;
import com.vietmate.groupplan.repository.ActivitySuggestionRepository;
import com.vietmate.groupplan.service.ActivitySuggestionService;
import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ActivitySuggestionServiceImpl implements ActivitySuggestionService {

    private static final int MAX_ACTIVITY_NAME_LENGTH = 200;
    private static final int MAX_DESCRIPTION_LENGTH = 500;
    private static final int MAX_PLACE_ID_LENGTH = 255;

    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final ActivitySuggestionRepository suggestionRepository;
    private final TripPermissionService tripPermissionService;
    private final ItineraryService itineraryService;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final EntityManager entityManager;
    private final MessageSource messageSource;

    public ActivitySuggestionServiceImpl(ActivitySuggestionRepository suggestionRepository,
                                         TripPermissionService tripPermissionService,
                                         ItineraryService itineraryService,
                                         UserRepository userRepository,
                                         NotificationService notificationService) {
        this(suggestionRepository, tripPermissionService, itineraryService, userRepository, notificationService, null, null);
    }

    @Autowired
    public ActivitySuggestionServiceImpl(ActivitySuggestionRepository suggestionRepository,
                                         TripPermissionService tripPermissionService,
                                         ItineraryService itineraryService,
                                         UserRepository userRepository,
                                         NotificationService notificationService,
                                         EntityManager entityManager,
                                         MessageSource messageSource) {
        this.suggestionRepository = suggestionRepository;
        this.tripPermissionService = tripPermissionService;
        this.itineraryService = itineraryService;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.entityManager = entityManager;
        this.messageSource = messageSource != null ? messageSource : buildDefaultMessageSource();
    }

    private static MessageSource buildDefaultMessageSource() {
        ResourceBundleMessageSource ms = new ResourceBundleMessageSource();
        ms.setBasename("messages/groupplan");
        ms.setDefaultEncoding(StandardCharsets.UTF_8.name());
        ms.setUseCodeAsDefaultMessage(true);
        return ms;
    }

    private String msg(String key, Object... args) {
        return messageSource.getMessage(key, args, LocaleContextHolder.getLocale());
    }

    @Override
    @Transactional(readOnly = true)
    public SuggestionPageViewDto getSuggestionsPage(Long tripId, Long currentUserId) {
        // Enforce DR-30, GBR-07: Only ACTIVE members can view trip suggestions
        tripPermissionService.requireMember(tripId, currentUserId);
        boolean isOwner = tripPermissionService.isOwner(tripId, currentUserId);

        String ownerRoleLabel = msg("groupplan.suggestions.role.owner");
        String memberRoleLabel = msg("groupplan.suggestions.role.member");

        SuggestionPageViewDto page = new SuggestionPageViewDto();
        page.setTripId(tripId);
        page.setOwner(isOwner);
        page.setCurrentUserRoleLabel(isOwner ? ownerRoleLabel : memberRoleLabel);

        ItineraryView itinerary = itineraryService.view(tripId, currentUserId);
        Map<Long, String> activityDayLabels = new HashMap<>();
        if (itinerary != null) {
            page.setTripTitle(itinerary.title());
            page.setDestination(itinerary.destination());
            page.setPartySize(Math.max(1, itinerary.partySize()));
            TripStatus status = itinerary.status() != null ? itinerary.status() : TripStatus.UPCOMING;
            page.setStatusCode(status.name());
            page.setStatusLabel(formatTripStatus(status));
            page.setCompleted(status == TripStatus.COMPLETED);

            if (itinerary.startDate() != null && itinerary.endDate() != null) {
                long daysCount = Math.max(1, ChronoUnit.DAYS.between(itinerary.startDate(), itinerary.endDate()) + 1);
                long nightsCount = Math.max(0, daysCount - 1);
                String duration = nightsCount > 0
                        ? msg("groupplan.suggestions.trip.duration.days.nights", daysCount, nightsCount)
                        : msg("groupplan.suggestions.trip.duration.days", daysCount);
                page.setDateRangeLabel(itinerary.startDate().format(SHORT_DATE) + " - " + itinerary.endDate().format(FULL_DATE) + duration);
            }

            if (itinerary.days() != null) {
                List<SuggestionDayOptionDto> dayOptions = new ArrayList<>();
                for (ItineraryView.Day d : itinerary.days()) {
                    String dayLabel = d.date() != null
                            ? msg("groupplan.suggestions.day.label", d.dayNumber(), d.date().format(SHORT_DATE))
                            : msg("groupplan.suggestions.day.short", d.dayNumber());
                    dayOptions.add(new SuggestionDayOptionDto(d.id(), d.dayNumber(), d.date(), dayLabel));
                    if (d.activities() != null) {
                        for (ItineraryView.Item item : d.activities()) {
                            if (item.id() != null) {
                                activityDayLabels.put(item.id(), dayLabel);
                            }
                        }
                    }
                }
                page.setDays(dayOptions);
            }
        } else {
            page.setTripTitle(msg("groupplan.suggestions.trip.fallback.title", tripId));
            page.setDestination(msg("groupplan.suggestions.trip.fallback.destination"));
            page.setStatusCode(TripStatus.UPCOMING.name());
            page.setStatusLabel(formatTripStatus(TripStatus.UPCOMING));
            page.setPartySize(1);
        }

        List<ActivitySuggestion> rawSuggestions = suggestionRepository.findByTripIdOrderByCreatedAtDescIdDesc(tripId);
        List<TripMember> activeMembers = loadActiveMembers(tripId);

        Set<Long> userIdsToFetch = new HashSet<>();
        userIdsToFetch.add(currentUserId);
        rawSuggestions.forEach(s -> userIdsToFetch.add(s.getSuggestedBy()));
        activeMembers.forEach(m -> userIdsToFetch.add(m.getUserId()));

        Map<Long, User> userMap = userRepository.findAllById(userIdsToFetch).stream()
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));

        User currentUser = userMap.get(currentUserId);
        String currentName = currentUser != null ? currentUser.getFullName() : msg("groupplan.suggestions.member.fallback", currentUserId);
        page.setCurrentUserName(currentName);
        page.setCurrentUserEmail(currentUser != null ? currentUser.getEmail() : "");
        page.setCurrentUserInitials(computeInitials(currentName));

        Set<Long> ownerUserIds = new HashSet<>();
        if (!activeMembers.isEmpty()) {
            List<SuggestionMemberViewDto> memberDtos = activeMembers.stream()
                    .sorted(Comparator.comparing((TripMember m) -> m.getRole() != TripRole.OWNER))
                    .map(m -> {
                        User u = userMap.get(m.getUserId());
                        String fullName = u != null ? u.getFullName() : msg("groupplan.suggestions.member.fallback", m.getUserId());
                        String username = u != null ? u.getUsername() : "";
                        String avatarUrl = u != null ? u.getAvatarUrl() : null;
                        boolean memberIsOwner = m.getRole() == TripRole.OWNER;
                        if (memberIsOwner) {
                            ownerUserIds.add(m.getUserId());
                            if (!StringUtils.hasText(page.getOwnerName())) {
                                page.setOwnerName(fullName);
                            }
                        }
                        return new SuggestionMemberViewDto(
                                m.getUserId(),
                                fullName,
                                username,
                                avatarUrl,
                                computeInitials(fullName),
                                memberIsOwner,
                                memberIsOwner ? ownerRoleLabel : memberRoleLabel
                        );
                    })
                    .toList();
            page.setMembers(memberDtos);
            page.setActiveMemberCount(memberDtos.size());
        } else {
            int count = (int) Math.max(1L, tripPermissionService.activeMemberCount(tripId));
            page.setActiveMemberCount(count);
            if (isOwner) {
                ownerUserIds.add(currentUserId);
                page.setOwnerName(currentName);
            }
        }
        if (page.getPartySize() < page.getActiveMemberCount()) {
            page.setPartySize(page.getActiveMemberCount());
        }
        if (!StringUtils.hasText(page.getOwnerName())) {
            page.setOwnerName(isOwner ? currentName : ownerRoleLabel);
        }

        long pendingCount = 0;
        long acceptedCount = 0;
        long rejectedCount = 0;
        List<SuggestionItemViewDto> items = new ArrayList<>(rawSuggestions.size());

        for (ActivitySuggestion s : rawSuggestions) {
            SuggestionStatus st = s.getStatus() != null ? s.getStatus() : SuggestionStatus.PENDING;
            switch (st) {
                case PENDING -> pendingCount++;
                case ACCEPTED -> acceptedCount++;
                case REJECTED -> rejectedCount++;
            }

            User suggester = userMap.get(s.getSuggestedBy());
            String suggesterName = suggester != null
                    ? suggester.getFullName()
                    : msg("groupplan.suggestions.member.fallback", s.getSuggestedBy());
            String suggesterAvatar = suggester != null ? suggester.getAvatarUrl() : null;
            boolean suggesterIsOwner = ownerUserIds.contains(s.getSuggestedBy());
            String suggesterRole = suggesterIsOwner ? ownerRoleLabel : memberRoleLabel;

            String createdLabel = s.getCreatedAt() != null ? s.getCreatedAt().format(DATETIME_FMT) : "";
            String respondedLabel = s.getRespondedAt() != null ? s.getRespondedAt().format(DATETIME_FMT) : null;
            String acceptedDayLabel = s.getAcceptedActivityId() != null
                    ? activityDayLabels.get(s.getAcceptedActivityId())
                    : null;

            items.add(new SuggestionItemViewDto(
                    s.getId(),
                    s.getActivityName(),
                    s.getDescription(),
                    s.getPlaceId(),
                    st,
                    st.name().toLowerCase(Locale.ROOT),
                    formatSuggestionStatus(st),
                    s.getSuggestedBy(),
                    suggesterName,
                    suggesterAvatar,
                    computeInitials(suggesterName),
                    suggesterRole,
                    s.getCreatedAt(),
                    createdLabel,
                    s.getRespondedAt(),
                    respondedLabel,
                    s.getAcceptedActivityId(),
                    acceptedDayLabel
            ));
        }

        page.setSuggestions(items);
        page.setTotalCount(items.size());
        page.setPendingCount(pendingCount);
        page.setAcceptedCount(acceptedCount);
        page.setRejectedCount(rejectedCount);
        return page;
    }

    @Override
    @Transactional
    public Long createSuggestion(Long tripId, Long currentUserId, CreateSuggestionForm form) {
        // Enforce DR-30: Only ACTIVE members of the trip can suggest activities
        tripPermissionService.requireMember(tripId, currentUserId);

        ItineraryView itinerary = requireNotCompleted(tripId, currentUserId);

        String activityName = form != null && form.getActivityName() != null ? form.getActivityName().trim() : "";
        if (!StringUtils.hasText(activityName)) {
            throw new BusinessException(msg("groupplan.suggestions.validation.name.required"));
        }
        if (activityName.length() > MAX_ACTIVITY_NAME_LENGTH) {
            throw new BusinessException(msg("groupplan.suggestions.validation.name.max"));
        }

        String description = normalizeOptional(form != null ? form.getDescription() : null);
        if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new BusinessException(msg("groupplan.suggestions.validation.description.max"));
        }

        String placeId = normalizeOptional(form != null ? form.getPlaceId() : null);
        if (placeId != null && placeId.length() > MAX_PLACE_ID_LENGTH) {
            throw new BusinessException(msg("groupplan.suggestions.validation.place_id.max"));
        }

        ActivitySuggestion suggestion = new ActivitySuggestion();
        suggestion.setTripId(tripId);
        suggestion.setSuggestedBy(currentUserId);
        suggestion.setActivityName(activityName);
        suggestion.setDescription(description);
        suggestion.setPlaceId(placeId);
        suggestion.setStatus(SuggestionStatus.PENDING);

        ActivitySuggestion saved = suggestionRepository.save(suggestion);

        notifyOwnerOnNewSuggestion(tripId, currentUserId, activityName, itinerary);
        return saved.getId();
    }

    @Override
    @Transactional
    public Long approveSuggestion(Long tripId, Long suggestionId, Long currentUserId, ApproveSuggestionForm form) {
        // Enforce DR-31, GBR-02: Only the Trip Owner can approve activity suggestions
        tripPermissionService.requireOwner(tripId, currentUserId);

        ItineraryView itinerary = requireNotCompleted(tripId, currentUserId);

        ActivitySuggestion suggestion = suggestionRepository.findByIdAndTripId(suggestionId, tripId)
                .orElseThrow(() -> new NotFoundException(msg("groupplan.suggestions.error.not_found")));

        if (suggestion.getStatus() != SuggestionStatus.PENDING) {
            throw new BusinessException(msg("groupplan.suggestions.error.already_decided"));
        }

        Long targetDayId = resolveTargetDayId(itinerary, form != null ? form.getDayId() : null);

        if (form != null && form.getEstimatedCost() != null && form.getEstimatedCost().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException(msg("groupplan.suggestions.validation.cost.positive"));
        }

        ActivityForm activityForm = new ActivityForm();
        activityForm.setPlaceName(suggestion.getActivityName());
        activityForm.setPlaceId(suggestion.getPlaceId());
        activityForm.setDetails(suggestion.getDescription());
        if (form != null) {
            activityForm.setStartTime(form.getStartTime());
            activityForm.setEndTime(form.getEndTime());
            activityForm.setEstimatedCost(form.getEstimatedCost());
        }

        Long createdActivityId;
        try {
            createdActivityId = itineraryService.addActivity(tripId, targetDayId, currentUserId, activityForm);
        } catch (ItineraryRuleException | NoSuchElementException ex) {
            throw new BusinessException(ex.getMessage());
        }

        suggestion.setStatus(SuggestionStatus.ACCEPTED);
        suggestion.setAcceptedActivityId(createdActivityId);
        suggestion.setRespondedAt(LocalDateTime.now());
        suggestionRepository.save(suggestion);

        notifySuggesterOnDecision(tripId, currentUserId, suggestion, itinerary, true);
        return createdActivityId;
    }

    @Override
    @Transactional
    public void rejectSuggestion(Long tripId, Long suggestionId, Long currentUserId) {
        // Enforce DR-31, GBR-02: Only the Trip Owner can reject activity suggestions
        tripPermissionService.requireOwner(tripId, currentUserId);

        ItineraryView itinerary = requireNotCompleted(tripId, currentUserId);

        ActivitySuggestion suggestion = suggestionRepository.findByIdAndTripId(suggestionId, tripId)
                .orElseThrow(() -> new NotFoundException(msg("groupplan.suggestions.error.not_found")));

        if (suggestion.getStatus() != SuggestionStatus.PENDING) {
            throw new BusinessException(msg("groupplan.suggestions.error.already_decided"));
        }

        suggestion.setStatus(SuggestionStatus.REJECTED);
        suggestion.setAcceptedActivityId(null);
        suggestion.setRespondedAt(LocalDateTime.now());
        suggestionRepository.save(suggestion);

        notifySuggesterOnDecision(tripId, currentUserId, suggestion, itinerary, false);
    }

    private ItineraryView requireNotCompleted(Long tripId, Long currentUserId) {
        ItineraryView view = itineraryService.view(tripId, currentUserId);
        if (view != null && view.status() == TripStatus.COMPLETED) {
            throw new BusinessException(msg("groupplan.suggestions.error.trip_completed"));
        }
        return view;
    }

    private Long resolveTargetDayId(ItineraryView itinerary, Long requestedDayId) {
        List<ItineraryView.Day> days = itinerary != null && itinerary.days() != null
                ? itinerary.days()
                : Collections.emptyList();

        if (requestedDayId != null) {
            if (!days.isEmpty() && days.stream().noneMatch(d -> Objects.equals(d.id(), requestedDayId))) {
                throw new BusinessException(msg("groupplan.suggestions.error.invalid_day"));
            }
            return requestedDayId;
        }

        if (days.isEmpty() || days.get(0).id() == null) {
            throw new BusinessException(msg("groupplan.suggestions.error.no_itinerary_day"));
        }
        return days.get(0).id();
    }

    private List<TripMember> loadActiveMembers(Long tripId) {
        if (entityManager == null) {
            return Collections.emptyList();
        }
        return entityManager.createQuery(
                        "SELECT m FROM TripMember m WHERE m.tripId = :tripId AND m.status = :status ORDER BY m.joinedAt ASC",
                        TripMember.class)
                .setParameter("tripId", tripId)
                .setParameter("status", MemberStatus.ACTIVE)
                .getResultList();
    }

    private void notifyOwnerOnNewSuggestion(Long tripId, Long currentUserId, String activityName, ItineraryView itinerary) {
        if (notificationService == null) {
            return;
        }
        Long ownerId = loadActiveMembers(tripId).stream()
                .filter(m -> m.getRole() == TripRole.OWNER)
                .map(TripMember::getUserId)
                .findFirst()
                .orElse(null);
        if (ownerId == null || Objects.equals(ownerId, currentUserId)) {
            return;
        }
        String suggesterName = userRepository.findById(currentUserId)
                .map(User::getFullName)
                .orElseGet(() -> msg("groupplan.suggestions.member.fallback", currentUserId));
        String tripTitle = itinerary != null && StringUtils.hasText(itinerary.title())
                ? itinerary.title()
                : msg("groupplan.suggestions.trip.fallback.title", tripId);
        notificationService.notify(
                ownerId,
                NotificationType.SYSTEM,
                msg("groupplan.suggestions.notify.new.title"),
                msg("groupplan.suggestions.notify.new.content", suggesterName, activityName, tripTitle),
                "/trips/" + tripId + "/group/suggestions"
        );
    }

    private void notifySuggesterOnDecision(Long tripId, Long currentUserId, ActivitySuggestion suggestion,
                                           ItineraryView itinerary, boolean approved) {
        if (notificationService == null || Objects.equals(suggestion.getSuggestedBy(), currentUserId)) {
            return;
        }
        String tripTitle = itinerary != null && StringUtils.hasText(itinerary.title())
                ? itinerary.title()
                : msg("groupplan.suggestions.trip.fallback.title", tripId);
        String titleKey = approved
                ? "groupplan.suggestions.notify.approved.title"
                : "groupplan.suggestions.notify.rejected.title";
        String contentKey = approved
                ? "groupplan.suggestions.notify.approved.content"
                : "groupplan.suggestions.notify.rejected.content";
        notificationService.notify(
                suggestion.getSuggestedBy(),
                NotificationType.SYSTEM,
                msg(titleKey),
                msg(contentKey, suggestion.getActivityName(), tripTitle),
                "/trips/" + tripId + "/group/suggestions"
        );
    }

    private String formatSuggestionStatus(SuggestionStatus status) {
        return switch (status) {
            case PENDING -> msg("groupplan.suggestions.status.pending");
            case ACCEPTED -> msg("groupplan.suggestions.status.accepted");
            case REJECTED -> msg("groupplan.suggestions.status.rejected");
        };
    }

    private String formatTripStatus(TripStatus status) {
        if (status == null) {
            return msg("groupplan.suggestions.trip.status.upcoming");
        }
        return switch (status) {
            case DRAFT -> msg("groupplan.suggestions.trip.status.draft");
            case UPCOMING -> msg("groupplan.suggestions.trip.status.upcoming");
            case ONGOING -> msg("groupplan.suggestions.trip.status.ongoing");
            case COMPLETED -> msg("groupplan.suggestions.trip.status.completed");
        };
    }

    private static String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String computeInitials(String fullName) {
        if (!StringUtils.hasText(fullName)) {
            return "TV";
        }
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase(Locale.ROOT);
        }
        return ("" + parts[0].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase(Locale.ROOT);
    }
}

