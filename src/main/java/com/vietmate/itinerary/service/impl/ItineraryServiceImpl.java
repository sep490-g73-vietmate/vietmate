package com.vietmate.itinerary.service.impl;

import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.ItinerarySummary;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.dto.TimeChange;
import com.vietmate.itinerary.dto.TransportFile;
import com.vietmate.itinerary.dto.TransportForm;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.entity.*;
import com.vietmate.itinerary.repository.ActivityRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.itinerary.service.ActivityTimes;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.itinerary.service.TransportFileStore;
import com.vietmate.member.service.TripCriteriaService;
import com.vietmate.member.service.TripPermissionService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

@Service
public class ItineraryServiceImpl implements ItineraryService {

    /** Guard against mistyped dates; not a business rule. */
    static final int MAX_DAYS = 30;

    /** Vehicle photo and booking receipt limit (DR-50). */
    public static final long MAX_TRANSPORT_FILE_BYTES = 5L * 1024 * 1024;

    private static final Map<String, String> TRANSPORT_FILE_TYPES = Map.of(
            ".jpg", "image/jpeg", ".jpeg", "image/jpeg", ".png", "image/png", ".pdf", "application/pdf");

    private final TripRepository tripRepository;
    private final ActivityRepository activityRepository;
    private final TripPermissionService permissionService;
    private final TransportFileStore fileStore;
    private final TripCriteriaService criteriaService;

    public ItineraryServiceImpl(TripRepository tripRepository, ActivityRepository activityRepository,
                                TripPermissionService permissionService, TransportFileStore fileStore,
                                TripCriteriaService criteriaService) {
        this.tripRepository = tripRepository;
        this.activityRepository = activityRepository;
        this.permissionService = permissionService;
        this.fileStore = fileStore;
        this.criteriaService = criteriaService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ItinerarySummary> listMine(Long userId) {
        List<Long> ids = permissionService.activeTripIds(userId);
        if (ids.isEmpty()) {
            return List.of();
        }
        return tripRepository.findByIdInOrderByStartDateDesc(ids).stream()
                .map(t -> new ItinerarySummary(t.getId(), t.getTitle(), t.getDestination(), t.getStartDate(),
                        t.getEndDate(), t.getBudget(), t.getStatus(), t.isPublished(), userId.equals(t.getOwnerId()),
                        t.getPartySize() == null ? 1 : t.getPartySize().intValue(),
                        t.getDayCount() == null ? 1 : t.getDayCount(), t.getNightCount() == null ? 0 : t.getNightCount(),
                        t.getBudgetMin(), t.getBudgetMax()))
                .toList();
    }

    @Override
    @Transactional
    public Long create(Long userId, ItineraryForm form) {
        checkForm(form);
        Trip trip = new Trip();
        trip.setOwnerId(userId);
        apply(trip, form);
        for (int i = 0; i < form.days(); i++) {
            trip.addDay(new ItineraryDay(i + 1, dateOf(form.getStartDate(), i)));
        }
        Trip saved = tripRepository.save(trip);
        permissionService.addOwner(saved.getId(), userId);
        return saved.getId();
    }

    @Override
    @Transactional(readOnly = true)
    public ItineraryView view(Long tripId, Long userId) {
        Trip t = load(tripId);   // UC028: an unknown itinerary is "not found" (MSG49), not "no permission"
        permissionService.requireMember(tripId, userId);
        boolean canEdit = permissionService.isOwner(tripId, userId) && t.getStatus() != TripStatus.COMPLETED;
        return ItineraryViews.of(t, canEdit);
    }

    @Override
    @Transactional(readOnly = true)
    public TripBrief brief(Long tripId) {
        Trip t = load(tripId);
        return new TripBrief(t.getId(), t.getOwnerId(), t.getTitle(), t.getDestination(), t.getStartDate(), t.getEndDate(),
                t.getStatus(), t.isPublished(), t.getPartySize() == null ? 1 : t.getPartySize(),
                t.getDayCount() == null ? Math.max(1, t.getDays().size()) : t.getDayCount(),
                t.getNightCount() == null ? 0 : t.getNightCount());
    }

    @Override
    @Transactional
    public void promoteToTrip(Long tripId) {
        Trip t = load(tripId);
        if (t.getStatus() == TripStatus.DRAFT) {
            t.setStatus(TripStatus.UPCOMING);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public com.vietmate.itinerary.dto.TripPreview preview(Long tripId) {
        Trip t = load(tripId);
        List<String> lines = new ArrayList<>();
        for (ItineraryDay d : t.getDays()) {
            String places = d.getActivities().stream().map(Activity::getPlaceName).limit(4)
                    .collect(java.util.stream.Collectors.joining(", "));
            if (d.getActivities().size() > 4) {
                places += ", …";
            }
            lines.add("Ngày " + d.getDayNumber() + ": " + (places.isEmpty() ? "chưa có hoạt động" : places));
        }
        BigDecimal max = t.getBudgetMax();
        if (max == null && t.getBudget() != null) {
            max = t.getBudget().divide(BigDecimal.valueOf(Math.max(1, t.getPartySize() == null ? 1 : t.getPartySize())), 0, RoundingMode.HALF_UP);
        }
        return new com.vietmate.itinerary.dto.TripPreview(t.getBudgetMin(), max, lines);
    }

    @Override
    @Transactional
    public void changeOwner(Long tripId, Long newOwnerId) {
        load(tripId).setOwnerId(newOwnerId);
    }

    @Override
    @Transactional
    public void takeOffPublicList(Long tripId) {
        load(tripId).setPublished(false);
    }

    @Override
    @Transactional(readOnly = true)
    public ItineraryForm editForm(Long tripId, Long userId) {
        Trip t = editable(tripId, userId);
        ItineraryForm f = new ItineraryForm();
        f.setTitle(t.getTitle());
        f.setDescription(t.getDescription());
        f.setDestination(t.getDestination());
        f.setStartDate(t.getStartDate());
        f.setEndDate(t.getEndDate());
        f.setDayCount(t.getDayCount() == null ? t.getDays().size() : t.getDayCount().intValue());
        f.setNightCount(t.getNightCount() == null ? f.getDayCount() - 1 : t.getNightCount().intValue());
        f.setPartySize(t.getPartySize() == null ? 1 : t.getPartySize().intValue());
        f.setBudgetRange(t.getBudgetMin(), t.getBudgetMax(), t.getBudget(), f.getPartySize());
        f.setTravelStyle(t.getTravelStyle());
        f.setInterests(InterestText.plain(t.getInterests()));
        return f;
    }

    @Override
    @Transactional
    public void update(Long tripId, Long userId, ItineraryForm form) {
        Trip trip = editable(tripId, userId);
        checkForm(form);
        if (form.getStartDate() == null && trip.isPublished()) {
            throw new ItineraryRuleException("Chuyến đã công khai phải có ngày đi.");
        }
        long currentMembers = permissionService.activeMemberCount(tripId);
        if (form.getPartySize() != null && form.getPartySize() < currentMembers) {
            throw new ItineraryRuleException("Số người không được ít hơn số thành viên hiện tại (" + currentMembers + " người).");
        }
        int newCount = form.days();
        List<ItineraryDay> days = trip.getDays();
        for (int i = days.size() - 1; i >= newCount; i--) {
            if (!days.get(i).getActivities().isEmpty()) {
                throw new ItineraryRuleException("Ngày " + (i + 1) + " còn hoạt động. Hãy xóa hoặc chuyển các hoạt động đó trước khi rút ngắn lịch trình.");
            }
            days.remove(i);
        }
        for (int i = 0; i < newCount; i++) {
            LocalDate date = dateOf(form.getStartDate(), i);
            if (i < days.size()) {
                days.get(i).setDate(date);
            } else {
                trip.addDay(new ItineraryDay(i + 1, date));
            }
        }
        int oldSize = trip.getPartySize() == null ? 1 : trip.getPartySize();
        apply(trip, form);
        if (trip.getPartySize() < oldSize) {
            limitOpenSlots(trip);
        }
    }

    /** A smaller party leaves fewer open places: never more than party size - members (UC020, UC022, DR-15). */
    private void limitOpenSlots(Trip trip) {
        criteriaService.find(trip.getId()).ifPresent(c -> {
            int free = (int) Math.max(0, trip.getPartySize() - permissionService.activeMemberCount(trip.getId()));
            if (c.getOpenSlots() > free) {
                c.setOpenSlots((byte) free);
                criteriaService.save(c);
                if (free == 0) {
                    trip.setPublished(false);   // DR-12
                }
            }
        });
    }

    @Override
    @Transactional
    public void delete(Long tripId, Long userId) {
        Trip trip = editable(tripId, userId);
        if (trip.isPublished()) {
            throw new ItineraryRuleException("Chuyến đi đang công khai. Hãy gỡ công khai trước khi xóa.");
        }
        if (permissionService.activeMemberCount(tripId) > 1) {
            throw new ItineraryRuleException("Chuyến đi còn thành viên khác. Chủ chuyến cần rời chuyến qua bình chọn chủ chuyến mới thay vì xóa.");
        }
        for (ItineraryDay d : trip.getDays()) {
            for (Activity a : d.getActivities()) {
                if (a.getTransport() != null) {
                    fileStore.delete(a.getTransport().getVehiclePhotoPath());
                    fileStore.delete(a.getTransport().getReceiptPath());
                }
            }
        }
        tripRepository.delete(trip);
    }

    @Override
    @Transactional
    public Long addActivity(Long tripId, Long dayId, Long userId, ActivityForm form) {
        Trip trip = editable(tripId, userId);
        ItineraryDay day = trip.getDays().stream().filter(d -> d.getId().equals(dayId)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("Day " + dayId + " is not in trip " + tripId));
        checkTimes(form.getStartTime(), form.getEndTime());
        checkCoordinates(form.getLatitude(), form.getLongitude());
        checkDayNoTimeOverlap(day, null, form.getStartTime(), form.getEndTime());
        Activity a = new Activity();
        copy(form, a);
        // DEF-94: the new activity takes its place by start time (before the hotel card of the evening), so the
        // day reads in order and the feasibility check does not report an overlap that does not exist
        List<Activity> ordered = new ArrayList<>(day.getActivities());
        ordered.sort(Comparator.comparing(x -> x.getSequence() == null ? Short.MAX_VALUE : x.getSequence()));
        ordered.add(insertPosition(ordered, a.getStartTime()), a);
        renumber(ordered);
        day.addActivity(a);
        return activityRepository.save(a).getId();
    }

    /** Index before the first activity that starts later; the end of the day when no time is given. */
    private static int insertPosition(List<Activity> ordered, LocalTime start) {
        if (start != null) {
            for (int i = 0; i < ordered.size(); i++) {
                LocalTime other = ordered.get(i).getStartTime();
                if (other != null && other.isAfter(start)) {
                    return i;
                }
            }
        }
        return ordered.size();
    }

    @Override
    @Transactional(readOnly = true)
    public ActivityForm activityForm(Long tripId, Long activityId, Long userId) {
        Activity a = editableActivity(tripId, activityId, userId);
        ActivityForm f = new ActivityForm();
        f.setPlaceName(a.getPlaceName());
        f.setAddress(a.getAddress());
        f.setLatitude(a.getLatitude());
        f.setLongitude(a.getLongitude());
        f.setStartTime(a.getStartTime());
        f.setEndTime(a.getEndTime());
        f.setEstimatedCost(a.getEstimatedCost());
        f.setDetails(a.getDetails());
        f.setPlaceId(a.getPlaceId());
        return f;
    }

    @Override
    @Transactional
    public void updateActivity(Long tripId, Long activityId, Long userId, ActivityForm form) {
        updateActivity(tripId, activityId, userId, form, false, OverflowPolicy.REJECT);
    }

    @Override
    @Transactional
    public int updateActivity(Long tripId, Long activityId, Long userId, ActivityForm form, boolean cascadeBelow) {
        return updateActivity(tripId, activityId, userId, form, cascadeBelow, OverflowPolicy.REJECT);
    }

    @Override
    @Transactional
    public int updateActivity(Long tripId, Long activityId, Long userId, ActivityForm form,
                              boolean cascadeBelow, OverflowPolicy overflowPolicy) {
        Activity a = editableActivity(tripId, activityId, userId);
        LocalTime oldStart = a.getStartTime();
        LocalTime oldEnd = a.getEndTime();
        checkTimes(form.getStartTime(), form.getEndTime());
        checkCoordinates(form.getLatitude(), form.getLongitude());
        if (!cascadeBelow) {
            checkDayNoTimeOverlap(a.getDay(), a, form.getStartTime(), form.getEndTime());
            copy(form, a);
            return 0;
        }
        checkNonCascadedOverlapBeforeEdited(a.getDay(), a, form.getStartTime(), form.getEndTime());
        int shifted = cascadeSubsequentActivities(
                a.getDay(), a, oldStart, oldEnd, form.getStartTime(), form.getEndTime(),
                overflowPolicy == null ? OverflowPolicy.REJECT : overflowPolicy);
        copy(form, a);
        return shifted;
    }

    @Override
    @Transactional
    public int updateActivityTime(Long tripId, Long activityId, Long userId,
                                  LocalTime startTime, LocalTime endTime, boolean cascadeBelow) {
        return updateActivityTime(tripId, activityId, userId, startTime, endTime, cascadeBelow, OverflowPolicy.REJECT);
    }

    @Override
    @Transactional
    public int updateActivityTime(Long tripId, Long activityId, Long userId,
                                  LocalTime startTime, LocalTime endTime,
                                  boolean cascadeBelow, OverflowPolicy overflowPolicy) {
        Activity a = editableActivity(tripId, activityId, userId);
        LocalTime oldStart = a.getStartTime();
        LocalTime oldEnd = a.getEndTime();
        checkTimes(startTime, endTime);
        if (!cascadeBelow) {
            checkDayNoTimeOverlap(a.getDay(), a, startTime, endTime);
            a.setStartTime(startTime);
            a.setEndTime(endTime);
            return 0;
        }
        checkNonCascadedOverlapBeforeEdited(a.getDay(), a, startTime, endTime);
        int shifted = cascadeSubsequentActivities(
                a.getDay(), a, oldStart, oldEnd, startTime, endTime,
                overflowPolicy == null ? OverflowPolicy.REJECT : overflowPolicy);
        a.setStartTime(startTime);
        a.setEndTime(endTime);
        return shifted;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TimeChange.Snapshot> timeSnapshot(Long tripId, Long userId) {
        return snapshotOf(editable(tripId, userId));
    }

    private static List<TimeChange.Snapshot> snapshotOf(Trip trip) {
        List<TimeChange.Snapshot> out = new ArrayList<>();
        for (ItineraryDay d : trip.getDays()) {
            for (Activity a : d.getActivities()) {
                out.add(new TimeChange.Snapshot(a.getId(), d.getId(), a.getSequence(), a.getStartTime(), a.getEndTime(),
                        a.getPlaceName(), a.isLocked()));
            }
        }
        return out;
    }

    @Override
    @Transactional
    public TimeChange.Preview previewActivityTime(Long tripId, Long activityId, Long userId,
                                                  LocalTime startTime, LocalTime endTime, boolean cascadeBelow) {
        Activity edited = editableActivity(tripId, activityId, userId);
        Trip trip = edited.getDay().getTrip();
        List<TimeChange.Snapshot> before = snapshotOf(trip);
        try {
            updateActivityTime(tripId, activityId, userId, startTime, endTime, cascadeBelow, OverflowPolicy.REJECT);
            List<TimeChange.Snapshot> after = snapshotOf(trip);
            List<TimeChange.Shift> shifts = TimeChange.diff(before, after);
            // locked activities after the edited one in the same day keep their time (BR-20)
            List<String> kept = new ArrayList<>();
            Short seq = edited.getSequence();
            for (Activity a : edited.getDay().getActivities()) {
                if (a.isLocked() && seq != null && a.getSequence() != null && a.getSequence() > seq) {
                    kept.add(a.getPlaceName());
                }
            }
            List<String> warnings = new ArrayList<>();
            for (TimeChange.Shift s : shifts) {
                if (s.late()) {
                    warnings.add("\"" + s.placeName() + "\" kết thúc sau 22:00 – kiểm tra giờ đóng cửa.");
                }
            }
            return new TimeChange.Preview(true, null, shifts, kept, warnings);
        } catch (ItineraryRuleException e) {
            String msg = e.getMessage() == null ? "" : e.getMessage()
                    .replaceFirst("^(DAY_OVERFLOW|OVERFLOW_NO_NEXT_DAY):\\s*", "");
            return TimeChange.Preview.failed(msg);
        } finally {
            rollbackOnly();
        }
    }

    /** The preview never saves anything. */
    private static void rollbackOnly() {
        try {
            org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        } catch (org.springframework.transaction.NoTransactionException ignored) {
            // unit tests call the service without a transaction
        }
    }

    @Override
    @Transactional
    public void restoreTimes(Long tripId, Long userId, List<TimeChange.Snapshot> snapshot) {
        Trip trip = editable(tripId, userId);
        if (snapshot == null || snapshot.isEmpty()) {
            throw new ItineraryRuleException("Không còn thay đổi giờ nào để hoàn tác.");
        }
        Map<Long, ItineraryDay> days = trip.getDays().stream()
                .collect(Collectors.toMap(ItineraryDay::getId, d -> d));
        Map<Long, Activity> acts = new java.util.HashMap<>();
        trip.getDays().forEach(d -> d.getActivities().forEach(a -> acts.put(a.getId(), a)));
        for (TimeChange.Snapshot s : snapshot) {
            if (!acts.containsKey(s.activityId()) || !days.containsKey(s.dayId())) {
                // MSG135
                throw new ItineraryRuleException("Lịch trình đã thay đổi sau lần đổi giờ đó, không hoàn tác được.");
            }
        }
        for (TimeChange.Snapshot s : snapshot) {
            Activity a = acts.get(s.activityId());
            ItineraryDay target = days.get(s.dayId());
            if (a.getDay() != target) {
                a.getDay().getActivities().remove(a);
                target.addActivity(a);
            }
            a.setSequence(s.sequence());
            a.setStartTime(s.start());
            a.setEndTime(s.end());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public int countSubsequentUnlockedActivities(Long tripId, Long activityId, Long userId) {
        Activity a = editableActivity(tripId, activityId, userId);
        List<Activity> ordered = new ArrayList<>(a.getDay().getActivities());
        ordered.sort(Comparator.comparing(x -> x.getSequence() == null ? Short.MAX_VALUE : x.getSequence()));
        int idx = ordered.indexOf(a);
        if (idx < 0) {
            return 0;
        }
        int cnt = 0;
        for (int i = idx + 1; i < ordered.size(); i++) {
            if (!ordered.get(i).isLocked()) {
                cnt++;
            }
        }
        return cnt;
    }

    /**
     * Shifts unlocked activities below {@code edited} in the same day without EVER clamping a stop at 23:55 on top
     * of a preceding stop. When a stop no longer fits before the end of the day (23:55) or before a locked stop,
     * resolves according to {@link OverflowPolicy} ({@code REJECT} throws an explicit actionable error so the UI
     * offers: shorten duration, move to next day, or drop the activity).
     */
    private int cascadeSubsequentActivities(
            ItineraryDay day,
            Activity edited,
            LocalTime oldStart,
            LocalTime oldEnd,
            LocalTime newEditedStart,
            LocalTime newEditedEnd,
            OverflowPolicy policy) {
        if (day == null || newEditedStart == null || newEditedEnd == null) {
            return 0;
        }
        List<Activity> ordered = new ArrayList<>(day.getActivities());
        ordered.sort(Comparator.comparing(x -> x.getSequence() == null ? Short.MAX_VALUE : x.getSequence()));
        int idx = ordered.indexOf(edited);
        if (idx < 0 || idx >= ordered.size() - 1) {
            return 0;
        }

        long deltaMinutes = 0L;
        if (oldEnd != null) {
            deltaMinutes = java.time.Duration.between(oldEnd, newEditedEnd).toMinutes();
        } else if (oldStart != null) {
            deltaMinutes = java.time.Duration.between(oldStart, newEditedStart).toMinutes();
        }

        record PlannedUpdate(Activity activity, LocalTime start, LocalTime end) {}
        List<PlannedUpdate> planned = new ArrayList<>();
        List<Activity> overflowList = new ArrayList<>();

        LocalTime prevEndTime = newEditedEnd;
        Activity prevStop = edited;

        for (int i = idx + 1; i < ordered.size(); i++) {
            Activity curr = ordered.get(i);
            if (curr.isLocked()) {
                if (curr.getStartTime() != null && prevEndTime != null && prevEndTime.isAfter(curr.getStartTime())) {
                    throw new ItineraryRuleException("Khung giờ mới bị chồng lấn với hoạt động đã khóa 🔒 \""
                            + curr.getPlaceName() + "\" (" + curr.getStartTime() + " – " + curr.getEndTime()
                            + "). Hãy chọn giờ sớm hơn hoặc mở khóa điểm dừng đó.");
                }
                if (curr.getEndTime() != null) {
                    prevEndTime = curr.getEndTime();
                    prevStop = curr;
                }
                continue;
            }
            if (prevEndTime == null) {
                break;
            }

            if (!overflowList.isEmpty()) {
                overflowList.add(curr);
                continue;
            }

            long visitMins = (curr.getStartTime() != null && curr.getEndTime() != null
                    && curr.getEndTime().isAfter(curr.getStartTime()))
                    ? java.time.Duration.between(curr.getStartTime(), curr.getEndTime()).toMinutes()
                    : 60L;
            visitMins = Math.max(20L, Math.min(240L, visitMins));

            int minTravelGap = estimateCascadeTravelGapMinutes(prevStop, curr);
            int prevEndMin = prevEndTime.getHour() * 60 + prevEndTime.getMinute();
            int earliestFeasible = roundUp5(prevEndMin + minTravelGap);

            // Check if there is a locked stop later in the day that caps available time
            int ceilingMin = 23 * 60 + 55;
            for (int k = i + 1; k < ordered.size(); k++) {
                Activity laterLocked = ordered.get(k);
                if (laterLocked.isLocked() && laterLocked.getStartTime() != null) {
                    ceilingMin = Math.min(ceilingMin,
                            laterLocked.getStartTime().getHour() * 60 + laterLocked.getStartTime().getMinute() - 5);
                    break;
                }
            }

            int targetStartMin;
            if (curr.getStartTime() != null) {
                int oldCurrStartMin = curr.getStartTime().getHour() * 60 + curr.getStartTime().getMinute();
                int shiftedByDelta = oldCurrStartMin + (int) deltaMinutes;
                targetStartMin = Math.max(earliestFeasible, shiftedByDelta);
            } else {
                targetStartMin = earliestFeasible;
            }

            int targetEndMin = (int) (targetStartMin + visitMins);
            if (targetEndMin > ceilingMin) {
                if (policy == OverflowPolicy.SHORTEN_DURATION) {
                    // Pull start down to earliestFeasible (if shiftedByDelta was looser) and shorten visit duration (>= 20m)
                    targetStartMin = Math.min(targetStartMin, Math.max(prevEndMin + Math.min(minTravelGap, 10), earliestFeasible - 5));
                    int remainingUnlocked = 0;
                    for (int r = i; r < ordered.size(); r++) {
                        if (!ordered.get(r).isLocked()) {
                            remainingUnlocked++;
                        } else {
                            break;
                        }
                    }
                    int slotBudget = (ceilingMin - targetStartMin) / Math.max(1, remainingUnlocked);
                    int shortenedDur = Math.max(20, Math.min((int) visitMins, slotBudget - (remainingUnlocked > 1 ? 10 : 0)));
                    targetEndMin = targetStartMin + shortenedDur;
                    if (targetStartMin >= ceilingMin || targetEndMin > ceilingMin || targetEndMin <= targetStartMin) {
                        throw buildDayOverflowException(day, curr, overflowList);
                    }
                } else {
                    overflowList.add(curr);
                    continue;
                }
            }

            LocalTime newStart = LocalTime.of(targetStartMin / 60, targetStartMin % 60);
            LocalTime newEnd = LocalTime.of(targetEndMin / 60, targetEndMin % 60);
            planned.add(new PlannedUpdate(curr, newStart, newEnd));
            prevEndTime = newEnd;
            prevStop = curr;
        }

        if (!overflowList.isEmpty()) {
            if (policy == OverflowPolicy.DROP_OVERFLOW) {
                for (Activity ov : overflowList) {
                    day.getActivities().remove(ov);
                }
                renumber(day.getActivities());
            } else if (policy == OverflowPolicy.MOVE_NEXT_DAY) {
                ItineraryDay nextDay = findNextDay(day);
                if (nextDay == null) {
                    throw new ItineraryRuleException(
                            "OVERFLOW_NO_NEXT_DAY: Đây đã là ngày cuối của chuyến đi nên không thể chuyển \""
                                    + overflowList.get(0).getPlaceName()
                                    + "\" sang ngày sau. Hãy chọn Rút ngắn thời lượng hoặc Bỏ hoạt động vượt ngày.");
                }
                moveActivitiesToNextDay(day, nextDay, overflowList);
            } else {
                throw buildDayOverflowException(day, overflowList.get(0), overflowList);
            }
        }

        int updated = overflowList.size();
        for (PlannedUpdate pu : planned) {
            if (!pu.start().equals(pu.activity().getStartTime()) || !pu.end().equals(pu.activity().getEndTime())) {
                pu.activity().setStartTime(pu.start());
                pu.activity().setEndTime(pu.end());
                updated++;
            }
        }
        return updated;
    }

    private static ItineraryDay findNextDay(ItineraryDay currentDay) {
        if (currentDay == null || currentDay.getTrip() == null || currentDay.getDayNumber() == null) {
            return null;
        }
        int nextNum = currentDay.getDayNumber() + 1;
        return currentDay.getTrip().getDays().stream()
                .filter(d -> d.getDayNumber() != null && d.getDayNumber().intValue() == nextNum)
                .findFirst()
                .orElse(null);
    }

    private static void moveActivitiesToNextDay(ItineraryDay fromDay, ItineraryDay nextDay, List<Activity> moving) {
        List<Activity> nextExisting = new ArrayList<>(nextDay.getActivities());
        nextExisting.sort(Comparator.comparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));

        LocalTime cursor = LocalTime.of(8, 0);
        if (!nextExisting.isEmpty() && nextExisting.get(0).getStartTime() != null
                && !nextExisting.get(0).isLocked() && nextExisting.get(0).getStartTime().isBefore(LocalTime.of(8, 30))) {
            // Keep morning hotel departure first if present
            Activity first = nextExisting.get(0);
            if (first.getEndTime() != null) {
                cursor = first.getEndTime().plusMinutes(15);
            }
        }

        int insertPos = 0;
        for (Activity m : moving) {
            long dur = (m.getStartTime() != null && m.getEndTime() != null && m.getEndTime().isAfter(m.getStartTime()))
                    ? Math.max(30, Math.min(120, java.time.Duration.between(m.getStartTime(), m.getEndTime()).toMinutes()))
                    : 60L;
            fromDay.getActivities().remove(m);
            LocalTime st = cursor;
            LocalTime et = st.plusMinutes(dur);
            if (et.isAfter(LocalTime.of(22, 30)) || et.isBefore(st)) {
                st = LocalTime.of(8, 0);
                et = LocalTime.of(9, 0);
            }
            m.setStartTime(st);
            m.setEndTime(et);
            nextDay.addActivity(m);
            nextExisting.add(Math.min(insertPos, nextExisting.size()), m);
            insertPos++;
            cursor = et.plusMinutes(20);
        }
        renumber(fromDay.getActivities());
        renumber(nextExisting);
        ActivityTimes.reflow(nextExisting, ActivityTimes.earliestStart(nextExisting));
    }

    private static ItineraryRuleException buildDayOverflowException(
            ItineraryDay day, Activity firstOverflow, List<Activity> allOverflow) {
        int count = Math.max(1, allOverflow.size());
        boolean hasNextDay = findNextDay(day) != null;
        String names = allOverflow.isEmpty()
                ? firstOverflow.getPlaceName()
                : allOverflow.stream().map(Activity::getPlaceName).limit(3).collect(Collectors.joining(", "));
        String optionsHint = hasNextDay
                ? "Hãy chọn 1 trong 3 cách xử lý bên dưới: (1) Rút ngắn thời lượng các điểm còn lại, (2) Chuyển hoạt động sang ngày tiếp theo, hoặc (3) Bỏ hoạt động không còn vừa trong ngày."
                : "Hãy chọn (1) Rút ngắn thời lượng các điểm còn lại, hoặc (2) Bỏ hoạt động không còn vừa trong ngày (đây là ngày cuối nên không còn ngày sau).";
        return new ItineraryRuleException("DAY_OVERFLOW: Không đủ thời gian trước cuối ngày (23:55) cho " + count
                + " hoạt động phía dưới (\"" + names + "\"). Hệ thống không ghim ép vào 23:55 để tránh trùng giờ. "
                + optionsHint);
    }

    private static void checkDayNoTimeOverlap(ItineraryDay day, Activity editedOrNull, LocalTime start, LocalTime end) {
        if (day == null || start == null || end == null) {
            return;
        }
        List<Activity> ordered = new ArrayList<>(day.getActivities());
        ordered.sort(Comparator.comparing(x -> x.getSequence() == null ? Short.MAX_VALUE : x.getSequence()));
        int editedIdx = editedOrNull == null ? ordered.size() : ordered.indexOf(editedOrNull);
        for (int i = 0; i < ordered.size(); i++) {
            Activity other = ordered.get(i);
            if (other == editedOrNull || (editedOrNull != null && editedOrNull.getId() != null && editedOrNull.getId().equals(other.getId()))) {
                continue;
            }
            if (other.getStartTime() == null || other.getEndTime() == null) {
                continue;
            }
            // Strict overlap: [start, end) intersects [otherStart, otherEnd)
            if (start.isBefore(other.getEndTime()) && end.isAfter(other.getStartTime())) {
                throw new ItineraryRuleException("Khung giờ " + start + " – " + end
                        + " bị trùng hoặc chồng giờ với hoạt động \"" + other.getPlaceName() + "\" ("
                        + other.getStartTime() + " – " + other.getEndTime()
                        + "). Hãy chỉnh lại giờ hoặc bấm \"Lưu & cập nhật các điểm bên dưới\".");
            }
            // Also guard chronological inversion against immediate neighbors
            if (editedOrNull != null && editedIdx >= 0) {
                if (i < editedIdx && start.isBefore(other.getEndTime())) {
                    throw new ItineraryRuleException("Giờ bắt đầu (" + start + ") không được sớm hơn giờ kết thúc của hoạt động đứng trước \""
                            + other.getPlaceName() + "\" (" + other.getEndTime() + ").");
                }
                if (i > editedIdx && end.isAfter(other.getStartTime())) {
                    throw new ItineraryRuleException("Giờ kết thúc (" + end + ") vượt qua giờ bắt đầu của hoạt động đứng sau \""
                            + other.getPlaceName() + "\" (" + other.getStartTime()
                            + "). Hãy chọn \"Lưu & cập nhật các điểm bên dưới\" để tự động đẩy lùi các điểm sau.");
                }
            }
        }
    }

    private static void checkNonCascadedOverlapBeforeEdited(
            ItineraryDay day, Activity edited, LocalTime newStart, LocalTime newEnd) {
        if (day == null || edited == null || newStart == null || newEnd == null) {
            return;
        }
        List<Activity> ordered = new ArrayList<>(day.getActivities());
        ordered.sort(Comparator.comparing(x -> x.getSequence() == null ? Short.MAX_VALUE : x.getSequence()));
        int idx = ordered.indexOf(edited);
        for (int i = 0; i < idx; i++) {
            Activity prev = ordered.get(i);
            if (prev.getStartTime() == null || prev.getEndTime() == null) {
                continue;
            }
            if (newStart.isBefore(prev.getEndTime())) {
                throw new ItineraryRuleException("Giờ bắt đầu mới (" + newStart
                        + ") bị chồng lên hoạt động đứng trước \"" + prev.getPlaceName()
                        + "\" (kết thúc lúc " + prev.getEndTime() + ").");
            }
        }
    }

    private static int estimateCascadeTravelGapMinutes(Activity from, Activity to) {
        if (from.getLatitude() != null && from.getLongitude() != null
                && to.getLatitude() != null && to.getLongitude() != null) {
            com.vietmate.place.dto.LatLng p1 = new com.vietmate.place.dto.LatLng(
                    from.getLatitude().doubleValue(), from.getLongitude().doubleValue());
            com.vietmate.place.dto.LatLng p2 = new com.vietmate.place.dto.LatLng(
                    to.getLatitude().doubleValue(), to.getLongitude().doubleValue());
            if (p1.equals(p2) || p1.haversineKm(p2) < 0.05) {
                return 5;
            }
            return com.vietmate.place.client.RouteDetailsClient
                    .estimateRoute(p1, p2, com.vietmate.place.dto.TravelMode.DRIVE)
                    .durationMinutes();
        }
        return 15;
    }

    private static int roundUp5(int mins) {
        return ((mins + 4) / 5) * 5;
    }

    @Override
    @Transactional
    public void deleteActivity(Long tripId, Long activityId, Long userId) {
        Activity a = editableActivity(tripId, activityId, userId);
        ItineraryDay day = a.getDay();
        day.getActivities().remove(a);
        renumber(day.getActivities());
    }

    @Override
    @Transactional
    public void moveActivity(Long tripId, Long activityId, Long userId, Direction direction) {
        Activity a = editableActivity(tripId, activityId, userId);
        List<Activity> list = new ArrayList<>(a.getDay().getActivities());
        list.sort(Comparator.comparing(Activity::getSequence));
        int i = list.indexOf(a);
        int j = direction == Direction.UP ? i - 1 : i + 1;
        if (j < 0 || j >= list.size()) {
            return;
        }
        if (a.isLocked() || list.get(j).isLocked()) {
            throw new ItineraryRuleException("Hoạt động đã khóa không đổi thứ tự được. Hãy mở khóa trước.");
        }
        LocalTime dayStart = ActivityTimes.earliestStart(list);
        list.set(i, list.get(j));
        list.set(j, a);
        renumber(list);
        ActivityTimes.reflow(list, dayStart);
    }

    @Override
    @Transactional
    public void reorderActivities(Long tripId, Long dayId, Long userId, List<Long> activityIds) {
        Trip trip = editable(tripId, userId);
        ItineraryDay day = trip.getDays().stream().filter(d -> d.getId().equals(dayId)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("Day " + dayId + " is not in trip " + tripId));
        List<Activity> current = new ArrayList<>(day.getActivities());
        current.sort(Comparator.comparing(Activity::getSequence));
        if (activityIds == null || activityIds.size() != current.size()
                || !new HashSet<>(activityIds).equals(current.stream().map(Activity::getId).collect(Collectors.toSet()))) {
            throw new ItineraryRuleException("Danh sách hoạt động đã thay đổi. Hãy tải lại trang và thử lại.");
        }
        List<Activity> ordered = new ArrayList<>();
        for (int i = 0; i < activityIds.size(); i++) {
            Long id = activityIds.get(i);
            Activity a = current.stream().filter(x -> x.getId().equals(id)).findFirst().orElseThrow();
            if (a.isLocked() && current.indexOf(a) != i) {
                throw new ItineraryRuleException("Hoạt động đã khóa không đổi thứ tự được. Hãy mở khóa trước.");
            }
            ordered.add(a);
        }
        LocalTime dayStart = ActivityTimes.earliestStart(ordered);
        renumber(ordered);
        ActivityTimes.reflow(ordered, dayStart);
    }

    @Override
    @Transactional
    public void toggleLock(Long tripId, Long activityId, Long userId) {
        Activity a = editableActivity(tripId, activityId, userId);
        a.setLocked(!a.isLocked());
    }

    @Override
    @Transactional
    public void saveTransport(Long tripId, Long activityId, Long userId, TransportForm form) {
        Activity a = editableActivity(tripId, activityId, userId);
        if (form.getDepartureTime() != null && form.getArrivalTime() != null) {
            // MSG74 (DEF-34): arrival must be strictly after departure
            if (!form.getArrivalTime().isAfter(form.getDepartureTime())) {
                throw new ItineraryRuleException("Giờ đến phải sau giờ khởi hành.");
            }
            checkLockedOverlap(a, form.getDepartureTime(), form.getArrivalTime());
        }
        Transport t = a.getTransport();
        if (t == null) {
            t = new Transport();
            t.setActivity(a);
            t.setCreatedBy(userId);
            a.setTransport(t);
        }
        t.setVehicleType(form.getVehicleType());
        t.setDepartureTime(form.getDepartureTime());
        t.setArrivalTime(form.getArrivalTime());
        t.setNote(blankToNull(form.getNote()));
    }

    @Override
    @Transactional
    public void deleteTransport(Long tripId, Long activityId, Long userId) {
        Activity a = editableActivity(tripId, activityId, userId);
        Transport t = a.getTransport();
        if (t != null) {
            fileStore.delete(t.getVehiclePhotoPath());
            fileStore.delete(t.getReceiptPath());
        }
        a.setTransport(null);
    }

    @Override
    @Transactional
    public void attachTransportFile(Long tripId, Long activityId, Long userId, TransportFileKind kind, MultipartFile file) {
        Activity a = editableActivity(tripId, activityId, userId);
        Transport t = a.getTransport();
        if (t == null) {
            throw new ItineraryRuleException("Hãy lưu phương tiện trước khi tải ảnh xe hoặc hóa đơn.");
        }
        checkTransportFile(file);
        String old = path(t, kind);
        setPath(t, kind, fileStore.save(file));
        fileStore.delete(old);
    }

    @Override
    @Transactional
    public void removeTransportFile(Long tripId, Long activityId, Long userId, TransportFileKind kind) {
        Activity a = editableActivity(tripId, activityId, userId);
        Transport t = a.getTransport();
        if (t == null || path(t, kind) == null) {
            return;
        }
        fileStore.delete(path(t, kind));
        setPath(t, kind, null);
    }

    @Override
    @Transactional(readOnly = true)
    public TransportFile transportFile(Long tripId, Long activityId, Long userId, TransportFileKind kind) {
        permissionService.requireMember(tripId, userId);
        Activity a = activityRepository.findById(activityId)
                .orElseThrow(() -> new NoSuchElementException("Activity " + activityId + " not found"));
        if (!a.getDay().getTrip().getId().equals(tripId)) {
            throw new AccessDeniedException("Activity " + activityId + " is not in trip " + tripId);
        }
        Transport t = a.getTransport();
        String p = t == null ? null : path(t, kind);
        if (p == null) {
            throw new NoSuchElementException("No " + kind + " for activity " + activityId);
        }
        return new TransportFile(fileStore.load(p), contentType(p), kind.slug() + extensionOf(p));
    }

    // ---- helpers ----

    private Trip load(Long tripId) {
        return tripRepository.findById(tripId).orElseThrow(() -> new NoSuchElementException("Trip " + tripId + " not found"));
    }

    /** Only the Trip Owner changes the itinerary (GBR-02, DR-07), and not after the trip is COMPLETED (DR-24). */
    private Trip editable(Long tripId, Long userId) {
        permissionService.requireOwner(tripId, userId);
        Trip trip = load(tripId);
        if (trip.getStatus() == TripStatus.COMPLETED) {
            throw new ItineraryRuleException("Chuyến đi đã kết thúc, không thể thay đổi lịch trình.");
        }
        return trip;
    }

    private Activity editableActivity(Long tripId, Long activityId, Long userId) {
        Trip trip = editable(tripId, userId);
        Activity a = activityRepository.findById(activityId)
                .orElseThrow(() -> new NoSuchElementException("Activity " + activityId + " not found"));
        if (!a.getDay().getTrip().getId().equals(trip.getId())) {
            throw new AccessDeniedException("Activity " + activityId + " is not in trip " + tripId);
        }
        return a;
    }

    /** UC027 steps 4 – 5: days 1 – 30 (MSG43), nights = days or days - 1 (MSG04), budget range not reversed (MSG04). */
    private static void checkForm(ItineraryForm f) {
        if (f.getStartDate() != null && (f.getStartDate().getYear() < 1900 || f.getStartDate().getYear() > 2100)) {
            throw new ItineraryRuleException("Ngày bắt đầu không hợp lệ (năm phải từ 1900 đến 2100).");
        }
        if (f.getEndDate() != null && (f.getEndDate().getYear() < 1900 || f.getEndDate().getYear() > 2100)) {
            throw new ItineraryRuleException("Ngày kết thúc không hợp lệ (năm phải từ 1900 đến 2100).");
        }
        if (f.getDayCount() == null && f.getStartDate() != null && f.getEndDate() != null && f.getEndDate().isBefore(f.getStartDate())) {
            throw new ItineraryRuleException("Ngày kết thúc không được trước ngày bắt đầu.");
        }
        int days = f.days();
        if (days < 1 || days > MAX_DAYS) {
            throw new ItineraryRuleException("Số ngày từ 1 đến " + MAX_DAYS + ".");
        }
        int nights = f.nights();
        if (nights != days && nights != days - 1) {
            throw new ItineraryRuleException("Số đêm phải bằng số ngày hoặc ít hơn một (ví dụ 3 ngày 2 đêm).");
        }
        if (f.getBudgetMinPerPerson() != null && f.getBudgetPerPerson() != null
                && f.getBudgetPerPerson().compareTo(f.getBudgetMinPerPerson()) < 0) {
            throw new ItineraryRuleException("Ngân sách mỗi người: mức \"đến\" không được nhỏ hơn mức \"từ\".");
        }
    }

    /** Day i (from 0) gets its date when the travel dates are fixed, else none (shown as "Ngày n"). */
    private static LocalDate dateOf(LocalDate start, int i) {
        return start == null ? null : start.plusDays(i);
    }

    /** MSG74 (DEF-34): the end time must be strictly after the start time. */
    private static void checkTimes(LocalTime start, LocalTime end) {
        if (start != null && end != null && !end.isAfter(start)) {
            throw new ItineraryRuleException("Giờ kết thúc phải sau giờ bắt đầu.");
        }
    }

    /**
     * MSG82 (UC038 – UC040, DEF-31): a transport must not overlap a locked activity of the trip.
     * The activity that owns the transport is not checked against itself.
     */
    private static void checkLockedOverlap(Activity owner, java.time.LocalDateTime departure, java.time.LocalDateTime arrival) {
        for (ItineraryDay d : owner.getDay().getTrip().getDays()) {
            if (d.getDate() == null) {
                continue;
            }
            for (Activity other : d.getActivities()) {
                if (other == owner || !other.isLocked() || other.getStartTime() == null || other.getEndTime() == null) {
                    continue;
                }
                java.time.LocalDateTime from = d.getDate().atTime(other.getStartTime());
                java.time.LocalDateTime to = d.getDate().atTime(other.getEndTime());
                if (departure.isBefore(to) && arrival.isAfter(from)) {
                    throw new ItineraryRuleException("Phương tiện này trùng giờ với hoạt động đã khóa \""
                            + other.getPlaceName() + "\".");
                }
            }
        }
    }

    private static void checkCoordinates(BigDecimal lat, BigDecimal lng) {
        if ((lat == null) != (lng == null)) {
            throw new ItineraryRuleException("Vui lòng nhập đầy đủ cả vĩ độ và kinh độ.");
        }
        if (lat != null && (lat.doubleValue() < -90 || lat.doubleValue() > 90
                || lng.doubleValue() < -180 || lng.doubleValue() > 180)) {
            throw new ItineraryRuleException("Tọa độ địa điểm không hợp lệ.");
        }
    }

    private static void apply(Trip trip, ItineraryForm f) {
        trip.setTitle(f.getTitle().trim());
        trip.setDescription(blankToNull(f.getDescription()));
        trip.setDestination(f.getDestination().trim());
        trip.setStartDate(f.getStartDate());
        trip.setEndDate(f.computedEndDate());
        trip.setDayCount((byte) f.days());
        trip.setNightCount((byte) f.nights());
        trip.setPartySize(f.getPartySize() == null ? 1 : f.getPartySize().byteValue());
        trip.setBudgetMin(f.getBudgetMinPerPerson());
        trip.setBudgetMax(f.getBudgetPerPerson());
        trip.setBudget(f.getBudget());
        trip.setTravelStyle(f.getTravelStyle());
        trip.setInterests(blankToNull(f.getInterests()));
    }

    private static void copy(ActivityForm f, Activity a) {
        String placeId = blankToNull(f.getPlaceId());
        a.setPlaceId(placeId);
        if (a.getActivityType() == null || !a.getActivityType().isSlot()) {
            // a meal / overnight card stays a meal / overnight card when the owner picks a real place for it
            a.setActivityType(placeId == null ? ActivityType.CUSTOM : ActivityType.PLACE);
        }
        a.setPlaceName(f.getPlaceName().trim());
        a.setAddress(blankToNull(f.getAddress()));
        a.setLatitude(f.getLatitude() == null ? null : f.getLatitude().setScale(7, RoundingMode.HALF_UP));
        a.setLongitude(f.getLongitude() == null ? null : f.getLongitude().setScale(7, RoundingMode.HALF_UP));
        a.setStartTime(f.getStartTime());
        a.setEndTime(f.getEndTime());
        a.setEstimatedCost(f.getEstimatedCost() == null ? BigDecimal.ZERO : f.getEstimatedCost());
        a.setDetails(blankToNull(f.getDetails()));
    }

    /** Sequence stays 1..n in the given order (DR-09). */
    private static void renumber(List<Activity> ordered) {
        List<Activity> list = new ArrayList<>(ordered);
        for (int i = 0; i < list.size(); i++) {
            list.get(i).setSequence((short) (i + 1));
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** JPG, PNG or PDF of up to 5 MB (DR-50); the extension and the declared type must both match. */
    private static void checkTransportFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ItineraryRuleException("Hãy chọn một tệp ảnh hoặc PDF.");
        }
        if (file.getSize() > MAX_TRANSPORT_FILE_BYTES) {
            throw new ItineraryRuleException("Tệp tối đa 5 MB.");
        }
        String ext = extensionOf(file.getOriginalFilename());
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!TRANSPORT_FILE_TYPES.containsKey(ext) || !TRANSPORT_FILE_TYPES.get(ext).equals(type)) {
            throw new ItineraryRuleException("Chỉ nhận tệp JPG, PNG hoặc PDF.");
        }
    }

    private static String path(Transport t, TransportFileKind kind) {
        return kind == TransportFileKind.VEHICLE_PHOTO ? t.getVehiclePhotoPath() : t.getReceiptPath();
    }

    private static void setPath(Transport t, TransportFileKind kind, String path) {
        if (kind == TransportFileKind.VEHICLE_PHOTO) {
            t.setVehiclePhotoPath(path);
        } else {
            t.setReceiptPath(path);
        }
    }

    private static String contentType(String path) {
        return TRANSPORT_FILE_TYPES.getOrDefault(extensionOf(path), "application/octet-stream");
    }

    private static String extensionOf(String name) {
        if (name == null || name.lastIndexOf('.') < 0) {
            return "";
        }
        return name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
    }
}
