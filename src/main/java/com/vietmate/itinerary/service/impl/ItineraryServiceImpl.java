package com.vietmate.itinerary.service.impl;

import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.ItinerarySummary;
import com.vietmate.itinerary.dto.ItineraryView;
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

    public ItineraryServiceImpl(TripRepository tripRepository, ActivityRepository activityRepository,
                                TripPermissionService permissionService, TransportFileStore fileStore) {
        this.tripRepository = tripRepository;
        this.activityRepository = activityRepository;
        this.permissionService = permissionService;
        this.fileStore = fileStore;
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
        permissionService.requireMember(tripId, userId);
        Trip t = load(tripId);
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
        apply(trip, form);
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
        Activity a = new Activity();
        int next = day.getActivities().stream().mapToInt(Activity::getSequence).max().orElse(0) + 1;
        a.setSequence((short) next);
        copy(form, a);
        day.addActivity(a);
        return activityRepository.save(a).getId();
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
        Activity a = editableActivity(tripId, activityId, userId);
        checkTimes(form.getStartTime(), form.getEndTime());
        checkCoordinates(form.getLatitude(), form.getLongitude());
        copy(form, a);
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
        a.setActivityType(placeId == null ? ActivityType.CUSTOM : ActivityType.PLACE);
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
