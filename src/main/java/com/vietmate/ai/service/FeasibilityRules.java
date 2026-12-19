package com.vietmate.ai.service;

import com.vietmate.ai.dto.FeasibilityIssue;
import com.vietmate.ai.dto.FeasibilityResult;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.place.dto.OpeningPeriod;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The fixed rules of GBR-01 (UC043). Pure: no database, no HTTP, no clock, so the same plan always gives the same
 * result. {@link com.vietmate.ai.service.impl.FeasibilityServiceImpl} gathers the map data (Geoapify places and routes)
 * into a {@link Plan} and saves the result; the AI flow can call {@link #evaluate(Plan)} directly on a draft.
 * <p>
 * ERROR (-15): TIME_OVERLAP, TRAVEL_TIME (gap shorter than the travel time), OPENING_HOURS, PLACE_CLOSED, OVER_BUDGET.<br>
 * WARNING (-5): CUSTOM_PLACE, PACE_DENSITY (more than 4 / 5 / 6 activities a day without meals and rest for a
 * relaxed / balanced / adventurous pace), MISSING_MEALS (fewer than 2 meals a day), REPEATED_PLACE (a sight
 * twice in the trip or a restaurant 3 times).<br>
 * INFO (no points): MAPS_UNAVAILABLE (MSG72) on each activity whose travel time or opening hours could not be checked.
 * Overlaps, budget and pace are always checked, also without map data.
 */
public final class FeasibilityRules {

    public static final String ERROR = "ERROR";
    public static final String WARNING = "WARNING";
    public static final String INFO = "INFO";

    public static final String TIME_OVERLAP = "TIME_OVERLAP";
    public static final String TRAVEL_TIME = "TRAVEL_TIME";
    public static final String OPENING_HOURS = "OPENING_HOURS";
    public static final String PLACE_CLOSED = "PLACE_CLOSED";
    public static final String OVER_BUDGET = "OVER_BUDGET";
    public static final String CUSTOM_PLACE = "CUSTOM_PLACE";
    public static final String PACE_DENSITY = "PACE_DENSITY";
    public static final String MISSING_MEALS = "MISSING_MEALS";
    /** WARNING: the same sight twice in the trip, or the same restaurant 3 times or more. */
    public static final String REPEATED_PLACE = "REPEATED_PLACE";
    /** WARNING: violation of a ticked special-request rule (motion_sick, avoid_noon_sun, late_night). */
    public static final String SPECIAL_REQUEST = "SPECIAL_REQUEST";
    public static final String MAPS_UNAVAILABLE = "MAPS_UNAVAILABLE";

    public static final int ERROR_POINTS = 15;
    public static final int WARNING_POINTS = 5;
    public static final int MIN_MEALS_PER_DAY = 2;

    // Messages (R3 V.2, FE-03)
    public static final String MSG70_HAS_ISSUES =
            "Lịch trình có %d lỗi và %d cảnh báo. Các hoạt động được đánh dấu cần xem lại.";
    public static final String MSG71_FEASIBLE = "Lịch trình của bạn khả thi, không phát hiện xung đột.";
    public static final String MSG72_MAPS_UNAVAILABLE =
            "Không thể kiểm tra thời gian di chuyển và giờ mở cửa lúc này do dữ liệu bản đồ tạm thời gián đoạn.";
    public static final String MSG73_MAPS_DOWN =
            "Dịch vụ bản đồ không phản hồi sau 2 lần thử. Vui lòng thử lại sau; trùng giờ, ngân sách và nhịp độ vẫn đã được kiểm tra.";

    private static final Pattern SIMPLE_HOURS = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d-([01]\\d|2[0-3]):[0-5]\\d$");

    private FeasibilityRules() {
    }

    /** What an activity is for the pace and meal rules. */
    public enum StopKind { SIGHT, MEAL, REST }

    /**
     * One activity with the map facts gathered for it.
     *
     * @param placeChecked   false when the map service did not answer for this place (no hours / status known)
     * @param periods        opening periods from the map service; empty when unknown
     * @param hoursLabel     cached opening hours "HH:mm-HH:mm" when there are no periods; null when unknown
     * @param travelMinutes  travel time from the previous activity; null when unknown, the same place or the first stop
     * @param travelChecked  false when the route service did not answer for the leg from the previous activity
     */
    public record Stop(Long activityId, String name, LocalTime start, LocalTime end, BigDecimal cost, StopKind kind,
                       boolean custom, boolean closed, boolean placeChecked, List<OpeningPeriod> periods,
                       String hoursLabel, Integer travelMinutes, boolean travelChecked) {

        public Stop {
            periods = periods == null ? List.of() : List.copyOf(periods);
        }
    }

    /** One day; {@code stops} in the order of the itinerary. */
    public record Day(int dayNumber, LocalDate date, List<Stop> stops) {

        public Day {
            stops = stops == null ? List.of() : List.copyOf(stops);
        }
    }

    /** The itinerary to check: budget (null or 0 = no limit), pace, days, and optional special-request codes. */
    public record Plan(BigDecimal budget, TripTravelStyle pace, List<Day> days, java.util.Set<String> specialCodes) {

        public Plan(BigDecimal budget, TripTravelStyle pace, List<Day> days) {
            this(budget, pace, days, java.util.Set.of());
        }

        public Plan {
            days = days == null ? List.of() : List.copyOf(days);
            specialCodes = specialCodes == null ? java.util.Set.of() : java.util.Set.copyOf(specialCodes);
        }
    }

    public static FeasibilityResult evaluate(Plan plan) {
        List<FeasibilityIssue> issues = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        int maxSights = maxActivitiesPerDay(plan.pace());
        boolean checkedWithMaps = true;
        java.util.Set<String> sightsSeen = new java.util.HashSet<>();
        java.util.Map<String, Integer> mealsSeen = new java.util.HashMap<>();
        java.util.Set<String> codes = plan.specialCodes();
        boolean motionSick = codes.contains(SpecialRequestCatalog.MOTION_SICK);
        boolean avoidNoonSun = codes.contains(SpecialRequestCatalog.AVOID_NOON_SUN);
        boolean lateNight = codes.contains(SpecialRequestCatalog.LATE_NIGHT);
        LocalTime prevDayLatestEnd = null;
        int prevDayNum = 0;

        for (Day day : plan.days()) {
            if (day.stops().isEmpty()) {
                continue;
            }
            int n = day.dayNumber();
            DayOfWeek dow = day.date() == null ? null : day.date().getDayOfWeek();
            int meals = 0;
            int sights = 0;
            Stop prev = null;
            LocalTime dayLatestEnd = null;

            if (lateNight && prevDayLatestEnd != null) {
                Stop firstNonTransfer = day.stops().stream()
                        .filter(st -> !TripLegs.isTransferCard(st.name()) && st.start() != null)
                        .findFirst()
                        .orElse(null);
                if (firstNonTransfer != null) {
                    int prevEndMin = prevDayLatestEnd.getHour() * 60 + prevDayLatestEnd.getMinute();
                    int firstStartMin = firstNonTransfer.start().getHour() * 60 + firstNonTransfer.start().getMinute();
                    int restMinutes = (24 * 60 - prevEndMin) + firstStartMin;
                    if (firstNonTransfer.start().isBefore(LocalTime.of(9, 30)) || restMinutes < 8 * 60) {
                        issues.add(issue(WARNING, SPECIAL_REQUEST, n, firstNonTransfer,
                                "Sau ngày đi chơi khuya (Ngày " + prevDayNum + "), Ngày " + n
                                        + " nên cách ít nhất 8 tiếng nghỉ ngơi và bắt đầu từ 09:30 trở đi."));
                    }
                }
            }

            for (Stop s : day.stops()) {
                if (s.cost() != null) {
                    total = total.add(s.cost());
                }
                if (s.end() != null && (dayLatestEnd == null || s.end().isAfter(dayLatestEnd))) {
                    dayLatestEnd = s.end();
                }
                boolean transfer = TripLegs.isTransferCard(s.name());
                if (s.kind() == StopKind.MEAL) {
                    meals++;
                } else if (s.kind() != StopKind.REST && !transfer) {
                    sights++;
                    if (SightTiming.isFullDay(null, s.name())) {
                        meals++;   // lunch is eaten inside a whole-day place
                    }
                }
                // a generic meal / overnight card ("Ăn trưa (Chưa chọn nhà hàng)") is not a place, so it never repeats
                String key = FixedSlotScheduleHelper.isPendingChoice(null, s.name())
                        ? "" : PlanQualityGuard.plain(s.name());
                if (!key.isEmpty() && s.kind() == StopKind.SIGHT && !sightsSeen.add(key)) {
                    issues.add(issue(WARNING, REPEATED_PLACE, n, s, "\"" + s.name()
                            + "\" đã có trong lịch trình ở ngày trước, nên đổi sang điểm khác."));
                } else if (!key.isEmpty() && s.kind() == StopKind.MEAL && mealsSeen.merge(key, 1, Integer::sum) == 3) {
                    issues.add(issue(WARNING, REPEATED_PLACE, n, s, "Quán \"" + s.name()
                            + "\" lặp lại lần thứ 3 trong chuyến, nên đổi sang quán khác."));
                }

                boolean noteMaps = false;
                if (transfer) {
                    // the drive between two destinations is not a place: nothing to check on the map
                } else if (s.custom()) {
                    issues.add(issue(WARNING, CUSTOM_PLACE, n, s, "Địa điểm tự thêm (\"" + s.name()
                            + "\") không có trên bản đồ nên không kiểm tra được giờ mở cửa."));
                } else {
                    if (!s.placeChecked()) {
                        noteMaps = true;
                    }
                    if (s.closed()) {
                        issues.add(issue(ERROR, PLACE_CLOSED, n, s,
                                "Địa điểm \"" + s.name() + "\" đang đóng cửa tạm thời hoặc vĩnh viễn."));
                    }
                    if (s.start() != null && s.end() != null && dow != null && isOutsideHours(s, dow)) {
                        issues.add(issue(ERROR, OPENING_HOURS, n, s, "Hoạt động \"" + s.name() + "\" (" + s.start() + " – "
                                + s.end() + ") nằm ngoài giờ mở cửa" + hoursText(s) + "."));
                    }
                }

                if (avoidNoonSun && s.kind() == StopKind.SIGHT && !transfer && s.start() != null && s.end() != null
                        && s.start().isBefore(LocalTime.of(14, 45)) && s.end().isAfter(LocalTime.of(11, 30))
                        && !SightTiming.isFullDay(null, s.name())
                        && !PlaceMetadataExtractor.fromNameAndType(s.name(), null, null).hasAttribute("indoor")) {
                    issues.add(issue(WARNING, SPECIAL_REQUEST, n, s,
                            "Hoạt động ngoài trời \"" + s.name() + "\" (" + s.start() + " – " + s.end()
                                    + ") nằm trong khung nắng gắt 11:00 – 15:00."));
                }

                if (prev != null && prev.end() != null && s.start() != null) {
                    long gap = Duration.between(prev.end(), s.start()).toMinutes();
                    if (gap < 0) {
                        issues.add(issue(ERROR, TIME_OVERLAP, n, s, "Trùng giờ với hoạt động trước (\"" + prev.name()
                                + "\" kết thúc lúc " + prev.end() + " nhưng \"" + s.name() + "\" bắt đầu lúc " + s.start() + ")."));
                    } else if (!s.travelChecked()) {
                        noteMaps = true;
                    } else if (s.travelMinutes() != null && gap < s.travelMinutes()) {
                        issues.add(issue(ERROR, TRAVEL_TIME, n, s, "Khoảng trống giữa \"" + prev.name() + "\" và \"" + s.name()
                                + "\" chỉ có " + gap + " phút, ngắn hơn thời gian di chuyển tham khảo (~" + s.travelMinutes() + " phút)."));
                    } else if (motionSick && !transfer && s.travelMinutes() != null && s.travelMinutes() > 45) {
                        issues.add(issue(WARNING, SPECIAL_REQUEST, n, s,
                                "Chặng di chuyển tới \"" + s.name() + "\" (~" + s.travelMinutes()
                                        + " phút) vượt ngưỡng 45 phút cho đoàn có người hay say xe."));
                    }
                }

                if (noteMaps) {
                    checkedWithMaps = false;
                    issues.add(issue(INFO, MAPS_UNAVAILABLE, n, s, MSG72_MAPS_UNAVAILABLE));
                }
                prev = s;
            }

            if (sights > maxSights) {
                issues.add(new FeasibilityIssue(WARNING, PACE_DENSITY, n, null, null, "Ngày " + n + " có " + sights
                        + " hoạt động tham quan, vượt mức " + maxSights + " hoạt động/ngày của nhịp độ " + paceLabel(plan.pace()) + "."));
            }
            LocalTime firstDayStart = day.stops().stream()
                    .map(Stop::start)
                    .filter(java.util.Objects::nonNull)
                    .min(LocalTime::compareTo)
                    .orElse(null);
            boolean goingHomeByNoon = dayLatestEnd != null && dayLatestEnd.isBefore(LocalTime.of(14, 30))
                    && n == plan.days().size() && n > 1;
            int expectedMeals = goingHomeByNoon ? 1
                    : (firstDayStart != null && !firstDayStart.isBefore(LocalTime.of(19, 30))) ? 0
                    : ((firstDayStart != null && !firstDayStart.isBefore(LocalTime.of(13, 0))) ? 1
                    : (lateNight && prevDayLatestEnd != null && dayLatestEnd != null && dayLatestEnd.isBefore(LocalTime.of(18, 30)) ? 1 : MIN_MEALS_PER_DAY));
            if (meals < expectedMeals) {
                issues.add(new FeasibilityIssue(WARNING, MISSING_MEALS, n, null, null, "Ngày " + n + " mới có " + meals
                        + " bữa ăn (nên có ít nhất " + expectedMeals + " bữa)."));
            }
            prevDayLatestEnd = dayLatestEnd;
            prevDayNum = n;
        }

        if (plan.budget() != null && plan.budget().signum() > 0 && total.compareTo(plan.budget()) > 0) {
            issues.add(new FeasibilityIssue(ERROR, OVER_BUDGET, null, null, null, "Tổng chi phí dự kiến (" + vnd(total)
                    + ") vượt ngân sách (" + vnd(plan.budget()) + ") " + vnd(total.subtract(plan.budget())) + "."));
        }

        int errors = (int) issues.stream().filter(i -> ERROR.equals(i.level())).count();
        int warnings = (int) issues.stream().filter(i -> WARNING.equals(i.level())).count();
        return new FeasibilityResult(issues, errors, warnings, score(errors, warnings), checkedWithMaps);
    }

    /** GBR-01: 100 - 15 x errors - 5 x warnings, never below 0. */
    public static int score(int errors, int warnings) {
        return Math.max(0, 100 - ERROR_POINTS * errors - WARNING_POINTS * warnings);
    }

    /** Message at the top of the itinerary: MSG73 when the map service failed twice in a row, else MSG70 or MSG71. */
    public static String summary(int errors, int warnings, boolean mapsFailedTwice) {
        if (mapsFailedTwice) {
            return MSG73_MAPS_DOWN;
        }
        if (errors + warnings == 0) {
            return MSG71_FEASIBLE;
        }
        if (errors == 0) {
            return String.format("Lịch trình có %d điều nên xem lại. Các hoạt động được đánh dấu cần xem lại.", warnings);
        }
        return String.format(MSG70_HAS_ISSUES, errors, warnings);
    }

    /** Same limit for the pace text of the AI request ("RELAXED", "NORMAL", "PACKED"). */
    public static int maxActivitiesPerDay(String pace) {
        String p = pace == null ? "" : pace.trim().toUpperCase(Locale.ROOT);
        return maxActivitiesPerDay(switch (p) {
            case "RELAXED" -> TripTravelStyle.RELAXED;
            case "PACKED", "ADVENTUROUS" -> TripTravelStyle.ADVENTUROUS;
            default -> TripTravelStyle.BALANCED;
        });
    }

    /** Activities a day, without meals and rest: 4 relaxed, 5 balanced (also when unknown), 6 adventurous. */
    public static int maxActivitiesPerDay(TripTravelStyle pace) {
        if (pace == null) {
            return 5;
        }
        return switch (pace) {
            case RELAXED -> 4;
            case BALANCED -> 5;
            case ADVENTUROUS -> 6;
        };
    }

    /** True only when the hours are known and the activity does not fit in them; unknown hours are not an error. */
    static boolean isOutsideHours(Stop s, DayOfWeek day) {
        if (!s.periods().isEmpty()) {
            return s.periods().stream().noneMatch(p -> p.covers(day, s.start(), s.end()));
        }
        if (s.hoursLabel() != null && SIMPLE_HOURS.matcher(s.hoursLabel().trim()).matches()) {
            String[] parts = s.hoursLabel().trim().split("-");
            LocalTime open = LocalTime.parse(parts[0]);
            LocalTime close = LocalTime.parse(parts[1]);
            if (close.isAfter(open)) {
                return s.start().isBefore(open) || s.end().isAfter(close);
            }
        }
        return false;
    }

    private static String hoursText(Stop s) {
        return s.hoursLabel() != null && !s.hoursLabel().isBlank() ? " (giờ mở cửa: " + s.hoursLabel().trim() + ")" : "";
    }

    private static FeasibilityIssue issue(String level, String rule, int day, Stop s, String message) {
        return new FeasibilityIssue(level, rule, day, s.activityId(), s.name(), message);
    }

    private static String paceLabel(TripTravelStyle pace) {
        if (pace == null) {
            return "vừa";
        }
        return switch (pace) {
            case RELAXED -> "chậm";
            case BALANCED -> "vừa";
            case ADVENTUROUS -> "nhanh";
        };
    }

    private static String vnd(BigDecimal amount) {
        return String.format(Locale.forLanguageTag("vi-VN"), "%,d đ", amount.longValue());
    }
}
