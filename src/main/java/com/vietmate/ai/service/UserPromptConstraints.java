package com.vietmate.ai.service;

import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;
import com.vietmate.itinerary.entity.TripTravelStyle;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and deterministically enforces natural-language scheduling & preference constraints
 * typed by the user in {@code aiPrompt} (UC041 initial AI generation) or {@code note}
 * (UC042 partial / full-trip AI regeneration), such as:
 * <ul>
 *   <li>"tôi muốn bắt đầu lúc 11h", "ngày 2 xuất phát từ 10:30", "mỗi ngày dậy muộn 9h30", "không đi buổi sáng"</li>
 *   <li>"kết thúc trước 16h", "ngày cuối ra sân bay lúc 15h30", "không đi buổi tối"</li>
 *   <li>"không đi chùa", "tránh hải sản", "bỏ chợ đêm"</li>
 *   <li>"đi thư thả cùng trẻ nhỏ / người lớn tuổi" vs "đi nhiều nơi khám phá"</li>
 * </ul>
 */
public record UserPromptConstraints(
        LocalTime earliestStart,
        boolean applyStartToAllDays,
        Integer startSpecificDay,
        LocalTime latestEnd,
        boolean applyEndToAllDays,
        Integer endSpecificDay,
        List<String> excludedKeywords,
        TripTravelStyle inferredStyle
) {

    public static final UserPromptConstraints NONE =
            new UserPromptConstraints(null, false, null, null, false, null, List.of(), null);

    // Matches: "bắt đầu lúc 11h", "bắt đầu từ 11:30", "xuất phát 10h", "đi lúc 10h", "tới nơi lúc 13h15", "từ 11h mới đi"
    private static final Pattern START_TIME_CUE = Pattern.compile(
            "(?:bắt\\s*đầu|khởi\\s*hành|xuất\\s*phát|mở\\s*đầu|đi\\s*chơi|đi\\s*tham\\s*quan|lịch\\s*trình|tới\\s*nơi|đến\\s*nơi|hạ\\s*cánh|nhận\\s*phòng|dậy\\s*muộn|(?<!không\\s)(?<!tránh\\s)đi\\s+(?:lúc|từ|sau))"
                    + "[^.;\\n]{0,25}?(?:lúc|từ|sau|vào|khoảng)?\\s*(\\d{1,2})\\s*(?:h|giờ|:)\\s*(\\d{1,2})?\\s*(sáng|trưa|chiều|tối)?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    // Matches: "từ 10h mới đi chơi", "10 giờ mới bắt đầu", "10h mới đi", "9h30 sáng thì xuất phát", or standalone "từ 10h" at start of clause
    private static final Pattern TIME_BEFORE_START_VERB = Pattern.compile(
            "(?:(?:từ|sau|lúc|khoảng)\\s*)?(\\d{1,2})\\s*(?:h|giờ|:)\\s*(\\d{1,2})?\\s*(sáng|trưa|chiều|tối)?\\s*"
                    + "(?:(?:mới|thì|là)\\s*)?(?:bắt\\s*đầu|khởi\\s*hành|xuất\\s*phát|đi\\s*chơi|tới\\s*nơi|đến\\s*nơi"
                    + "|(?<=mới\\s)đi|(?<=thì\\s)đi)"
                    + "|(?:^|[.,;\\n]\\s*)(?:từ|sau)\\s*(\\d{1,2})\\s*(?:h|giờ|:)\\s*(\\d{1,2})?\\s*(sáng|trưa|chiều|tối)?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** A start time tied to arriving (flight, coach, check-in) only concerns the first day. */
    private static final Pattern ARRIVAL_CUE = Pattern.compile(
            "tới\\s*nơi|đến\\s*nơi|hạ\\s*cánh|nhận\\s*phòng|máy\\s*bay|xe\\s*tới|tàu\\s*tới",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    // Matches: "kết thúc trước 16h", "về lúc 15:30", "ra sân bay lúc 17h", "xong trước 16h30", "chơi đến 17h"
    private static final Pattern END_TIME_CUE = Pattern.compile(
            "(?:kết\\s*thúc|hoàn\\s*tất|xong|nghỉ|ra\\s*sân\\s*bay|lên\\s*xe\\s*về|trả\\s*phòng\\s*về|về\\s*trước|về\\s*lúc|chơi\\s*đến|đi\\s*đến)"
                    + "[^.,;\\n]{0,25}?(?:trước|lúc|vào|khoảng|đến)?\\s*(\\d{1,2})\\s*(?:h|giờ|:)\\s*(\\d{1,2})?\\s*(sáng|trưa|chiều|tối)?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern ALL_DAYS_KEYWORDS = Pattern.compile(
            "mỗi\\s*ngày|hằng\\s*ngày|hàng\\s*ngày|các\\s*ngày|tất\\s*cả\\s*các\\s*ngày|ngày\\s*nào\\s*cũng|cả\\s*chuyến|dậy\\s*muộn",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern SPECIFIC_DAY_PATTERN = Pattern.compile(
            "ngày\\s*(?:thứ\\s*)?(\\d{1,2})(?!\\d|\\s*(?:h|giờ|:))",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern SKIP_MORNING = Pattern.compile(
            "(?:không|bỏ|khỏi|tránh)\\s*(?:đi\\s*|xếp\\s*)?buổi\\s*sáng|nghỉ\\s*buổi\\s*sáng|chỉ\\s*đi\\s*(?:từ\\s*)?buổi\\s*(?:trưa|chiều)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern ONLY_EVENING = Pattern.compile(
            "chỉ\\s*đi\\s*buổi\\s*tối",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern SKIP_EVENING = Pattern.compile(
            "(?:không|bỏ|khỏi|tránh)\\s*(?:đi\\s*|xếp\\s*)?buổi\\s*tối|nghỉ\\s*sớm\\s*buổi\\s*tối",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern EXCLUDE_CLAUSE = Pattern.compile(
            "(?:không\\s*(?:muốn\\s*)?(?:đi|ăn|ghé|vào|thích|chọn)|tránh|bỏ\\s*qua)\\s+([^.,;\\n]{2,35})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern RELAXED_CUE = Pattern.compile(
            "thư\\s*thả|thong\\s*thả|nhẹ\\s*nhàng|nghỉ\\s*dưỡng|ít\\s*điểm|ít\\s*di\\s*chuyển|trẻ\\s*nhỏ|em\\s*bé|người\\s*già|người\\s*lớn\\s*tuổi|người\\s*cao\\s*tuổi",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern ADVENTUROUS_CUE = Pattern.compile(
            "đi\\s*nhiều\\s*nơi|khám\\s*phá\\s*nhiều|lịch\\s*dày|nhiều\\s*điểm\\s*nhất",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    public static UserPromptConstraints parse(String rawText) {
        if (!StringUtils.hasText(rawText)) {
            return NONE;
        }
        String text = rawText.trim();
        boolean allDays = ALL_DAYS_KEYWORDS.matcher(text).find();

        LocalTime earliest = null;
        Integer startDay = null;
        boolean startAllDays = allDays;
        String startClause = null;
        Matcher mStart = START_TIME_CUE.matcher(text);
        if (mStart.find()) {
            earliest = toLocalTime(mStart.group(1), mStart.group(2), mStart.group(3), false);
            startDay = detectNearbyDayNumber(text, mStart.start());
            startClause = mStart.group();
        } else {
            Matcher mBefore = TIME_BEFORE_START_VERB.matcher(text);
            if (mBefore.find()) {
                String h = mBefore.group(1) != null ? mBefore.group(1) : mBefore.group(4);
                String min = mBefore.group(1) != null ? mBefore.group(2) : mBefore.group(5);
                String mer = mBefore.group(1) != null ? mBefore.group(3) : mBefore.group(6);
                earliest = toLocalTime(h, min, mer, false);
                startDay = detectNearbyDayNumber(text, mBefore.start());
                startClause = mBefore.group();
            }
        }
        // "10 giờ mới bắt đầu" without a day means every day; an arrival time ("hạ cánh 13h") only Day 1.
        if (earliest != null && startDay == null && !startAllDays
                && !ARRIVAL_CUE.matcher(startClause == null ? "" : startClause).find()
                && !text.toLowerCase(Locale.ROOT).contains("ngày đầu")) {
            startAllDays = true;
        }
        if (earliest == null) {
            if (ONLY_EVENING.matcher(text).find()) {
                earliest = LocalTime.of(17, 30);
                allDays = true;
            } else if (SKIP_MORNING.matcher(text).find()) {
                earliest = LocalTime.of(11, 30);
                if (startDay == null && !text.toLowerCase(Locale.ROOT).contains("ngày đầu")
                        && !text.toLowerCase(Locale.ROOT).contains("ngày 1")) {
                    allDays = true;
                }
            }
        }

        LocalTime latest = null;
        Integer endDay = null;
        boolean endAllDays = allDays;
        Matcher mEnd = END_TIME_CUE.matcher(text);
        if (mEnd.find()) {
            latest = toLocalTime(mEnd.group(1), mEnd.group(2), mEnd.group(3), true);
            endDay = detectNearbyDayNumber(text, mEnd.start());
        } else if (SKIP_EVENING.matcher(text).find()) {
            latest = LocalTime.of(18, 0);
            endAllDays = true;
        }

        // Guard against nonsensical inverted window on the same day
        if (earliest != null && latest != null && !latest.isAfter(earliest.plusMinutes(45))) {
            latest = null;
        }

        List<String> excluded = extractExcludedKeywords(text);

        TripTravelStyle style = null;
        if (RELAXED_CUE.matcher(text).find()) {
            style = TripTravelStyle.RELAXED;
        } else if (ADVENTUROUS_CUE.matcher(text).find()) {
            style = TripTravelStyle.ADVENTUROUS;
        }

        return new UserPromptConstraints(
                earliest,
                allDays || startAllDays,
                startDay,
                latest,
                endAllDays,
                endDay,
                excluded,
                style
        );
    }

    public boolean hasAny() {
        return earliestStart != null || latestEnd != null || !excludedKeywords.isEmpty() || inferredStyle != null;
    }

    /**
     * Returns the earliest allowed start time for {@code dayNumber} (1-based) in a {@code totalDays} trip.
     * When regenerating a single day ({@code singleRegenDay != null}), an unspecified-day start constraint
     * applies directly to that regenerated day.
     */
    public Optional<LocalTime> earliestStartForDay(int dayNumber, int totalDays, Integer singleRegenDay) {
        if (earliestStart == null) {
            return Optional.empty();
        }
        if (singleRegenDay != null && dayNumber == singleRegenDay) {
            if (startSpecificDay == null || startSpecificDay == dayNumber) {
                return Optional.of(earliestStart);
            }
            return Optional.empty();
        }
        if (applyStartToAllDays) {
            return Optional.of(earliestStart);
        }
        if (startSpecificDay != null) {
            return dayNumber == startSpecificDay ? Optional.of(earliestStart) : Optional.empty();
        }
        // Default on multi-day trips: "bắt đầu lúc 11h" applies to Day 1 (arrival day)
        return dayNumber == 1 ? Optional.of(earliestStart) : Optional.empty();
    }

    /**
     * Returns the latest allowed end time for {@code dayNumber} (1-based) in a {@code totalDays} trip.
     */
    public Optional<LocalTime> latestEndForDay(int dayNumber, int totalDays, Integer singleRegenDay) {
        if (latestEnd == null) {
            return Optional.empty();
        }
        if (singleRegenDay != null && dayNumber == singleRegenDay) {
            if (endSpecificDay == null || endSpecificDay == dayNumber) {
                return Optional.of(latestEnd);
            }
            return Optional.empty();
        }
        if (applyEndToAllDays) {
            return Optional.of(latestEnd);
        }
        if (endSpecificDay != null) {
            return dayNumber == endSpecificDay ? Optional.of(latestEnd) : Optional.empty();
        }
        // Default on multi-day trips: "kết thúc trước 16h / ra sân bay 16h" applies to the final day
        return dayNumber == Math.max(1, totalDays) ? Optional.of(latestEnd) : Optional.empty();
    }

    /**
     * Filters out candidates matching explicit negative user phrases (e.g., "không đi chùa", "tránh hải sản"),
     * never emptying the entire candidate pool.
     */
    public List<CandidatePlace> filterCandidates(List<CandidatePlace> candidates) {
        if (candidates == null || candidates.isEmpty() || excludedKeywords.isEmpty()) {
            return candidates;
        }
        List<CandidatePlace> filtered = candidates.stream()
                .filter(c -> !matchesExcluded(c))
                .toList();
        // Safety guard: keep original list if aggressive exclusion wiped out almost everything
        return filtered.size() >= Math.min(4, candidates.size()) ? filtered : candidates;
    }

    private boolean matchesExcluded(CandidatePlace c) {
        String hay = ((c.name() == null ? "" : c.name()) + " "
                + (c.typeLabel() == null ? "" : c.typeLabel()) + " "
                + (c.description() == null ? "" : c.description())).toLowerCase(Locale.ROOT);
        for (String kw : excludedKeywords) {
            if (hay.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Builds an explicit high-priority instruction block injected into the AI prompt.
     */
    public String toPromptDirective(int totalDays, Integer singleRegenDay) {
        List<String> rules = new ArrayList<>();
        if (earliestStart != null) {
            if (singleRegenDay != null) {
                rules.add("Ngày " + singleRegenDay + " CHỈ bắt đầu hoạt động đầu tiên từ " + earliestStart
                        + " trở đi (tuyệt đối không xếp hoạt động nào trước " + earliestStart + ").");
            } else if (applyStartToAllDays || totalDays <= 1) {
                rules.add("Mỗi ngày CHỈ bắt đầu hoạt động đầu tiên từ " + earliestStart
                        + " trở đi (không xếp hoạt động trước " + earliestStart + ").");
            } else {
                int d = startSpecificDay != null ? startSpecificDay : 1;
                rules.add("Ngày " + d + " CHỈ bắt đầu hoạt động đầu tiên từ " + earliestStart
                        + " trở đi (bỏ qua khung giờ trước " + earliestStart + " của Ngày " + d + ").");
            }
        }
        if (latestEnd != null) {
            if (singleRegenDay != null) {
                rules.add("Ngày " + singleRegenDay + " PHẢI kết thúc toàn bộ hoạt động trước " + latestEnd + ".");
            } else if (applyEndToAllDays || totalDays <= 1) {
                rules.add("Mỗi ngày PHẢI kết thúc toàn bộ hoạt động trước " + latestEnd + ".");
            } else {
                int d = endSpecificDay != null ? endSpecificDay : totalDays;
                rules.add("Ngày " + d + " PHẢI kết thúc toàn bộ hoạt động trước " + latestEnd + ".");
            }
        }
        if (!excludedKeywords.isEmpty()) {
            rules.add("Tuyệt đối KHÔNG chọn địa điểm thuộc nhóm: " + String.join(", ", excludedKeywords) + ".");
        }
        if (rules.isEmpty()) {
            return "";
        }
        return "RÀNG BUỘC BẮT BUỘC TỪ KHÁCH (ưu tiên cao nhất): " + String.join(" ", rules);
    }

    /**
     * Deterministically enforces earliestStart / latestEnd on a generated {@link AiItineraryPlan}
     * (even when the fine-tuned QLoRA model outputs a habitual 08:00 morning activity),
     * trimming excess stops when the available day window is shortened and reflowing times cleanly.
     */
    public AiItineraryPlan enforceOnPlan(
            AiItineraryPlan plan,
            int totalDays,
            Integer singleRegenDay,
            List<CandidatePlace> candidates) {
        if (plan == null || plan.days() == null || plan.days().isEmpty()
                || (earliestStart == null && latestEnd == null && excludedKeywords.isEmpty())) {
            return plan;
        }

        List<AiItineraryPlan.PlanDay> updatedDays = new ArrayList<>(plan.days().size());
        long grandTotal = 0L;

        for (int i = 0; i < plan.days().size(); i++) {
            AiItineraryPlan.PlanDay pd = plan.days().get(i);
            int logicalDayNum = singleRegenDay != null
                    ? singleRegenDay
                    : (pd.day() != null ? pd.day() : (i + 1));

            Optional<LocalTime> minStartOpt = earliestStartForDay(logicalDayNum, totalDays, singleRegenDay);
            Optional<LocalTime> maxEndOpt = latestEndForDay(logicalDayNum, totalDays, singleRegenDay);

            List<AiItineraryPlan.PlanActivity> acts = pd.activities() == null
                    ? new ArrayList<>()
                    : new ArrayList<>(pd.activities());

            // 1. Remove any activity matching excluded keywords if another activity remains
            if (!excludedKeywords.isEmpty() && acts.size() > 1) {
                List<AiItineraryPlan.PlanActivity> nonExcluded = acts.stream()
                        .filter(a -> {
                            String hay = ((a.placeName() == null ? "" : a.placeName()) + " "
                                    + (a.reason() == null ? "" : a.reason())).toLowerCase(Locale.ROOT);
                            return excludedKeywords.stream().noneMatch(hay::contains);
                        })
                        .toList();
                if (!nonExcluded.isEmpty()) {
                    acts = new ArrayList<>(nonExcluded);
                }
            }

            if (acts.isEmpty() || (minStartOpt.isEmpty() && maxEndOpt.isEmpty())) {
                for (AiItineraryPlan.PlanActivity a : acts) {
                    if (a.estimatedCost() != null && a.estimatedCost() > 0) {
                        grandTotal += a.estimatedCost();
                    }
                }
                updatedDays.add(new AiItineraryPlan.PlanDay(pd.day(), pd.theme(), acts));
                continue;
            }

            int windowStart = minStartOpt.map(t -> t.getHour() * 60 + t.getMinute()).orElse(7 * 60 + 30);
            int windowEnd = maxEndOpt.map(t -> t.getHour() * 60 + t.getMinute()).orElse(22 * 60);
            int availableSpan = Math.max(90, windowEnd - windowStart);

            // Estimate maximum comfortable stops inside [windowStart, windowEnd] (~120 min per stop + travel)
            int maxStopsInWindow = Math.max(1, Math.min(6, (availableSpan + 30) / 115));

            // If AI generated full-day stops (e.g. 4-5 stops from 08:00) for a half-day window (e.g. from 11:00 or 14:00),
            // drop excess morning/late stops intelligently while keeping meals appropriate to the window!
            if (acts.size() > maxStopsInWindow) {
                acts = trimActivitiesToWindow(acts, windowStart, windowEnd, maxStopsInWindow, candidates);
            }

            // Reflow activity times so first activity starts >= windowStart and last ends <= windowEnd
            List<AiItineraryPlan.PlanActivity> reflowed = reflowPlanActivities(acts, minStartOpt.orElse(null), maxEndOpt.orElse(null));
            for (AiItineraryPlan.PlanActivity a : reflowed) {
                if (a.estimatedCost() != null && a.estimatedCost() > 0) {
                    grandTotal += a.estimatedCost();
                }
            }
            updatedDays.add(new AiItineraryPlan.PlanDay(pd.day(), pd.theme(), reflowed));
        }

        return new AiItineraryPlan(plan.title(), plan.summary(), updatedDays, grandTotal, plan.notes());
    }

    private static List<AiItineraryPlan.PlanActivity> trimActivitiesToWindow(
            List<AiItineraryPlan.PlanActivity> acts,
            int windowStart,
            int windowEnd,
            int maxStops,
            List<CandidatePlace> candidates) {

        // Prefer activities whose original start_time already falls near/inside [windowStart - 60, windowEnd]
        List<AiItineraryPlan.PlanActivity> inside = new ArrayList<>();
        List<AiItineraryPlan.PlanActivity> outside = new ArrayList<>();
        for (AiItineraryPlan.PlanActivity a : acts) {
            int st = AiPromptBuilder.minutes(a.startTime());
            if (st >= windowStart - 45 && st < windowEnd - 30) {
                inside.add(a);
            } else {
                outside.add(a);
            }
        }
        List<AiItineraryPlan.PlanActivity> picked = new ArrayList<>(inside);
        // Supplement from outside (preferring later stops when starting late, or earlier stops when ending early)
        if (picked.size() < maxStops) {
            if (windowStart >= 10 * 60 + 30) {
                for (int i = outside.size() - 1; i >= 0 && picked.size() < maxStops; i--) {
                    picked.add(0, outside.get(i));
                }
            } else {
                for (int i = 0; i < outside.size() && picked.size() < maxStops; i++) {
                    picked.add(outside.get(i));
                }
            }
        }
        if (picked.size() > maxStops) {
            picked = new ArrayList<>(picked.subList(0, maxStops));
        }
        return picked;
    }

    private static List<AiItineraryPlan.PlanActivity> reflowPlanActivities(
            List<AiItineraryPlan.PlanActivity> acts,
            LocalTime minStart,
            LocalTime maxEnd) {
        if (acts.isEmpty()) {
            return acts;
        }
        int n = acts.size();
        int[] stMins = new int[n];
        int[] durMins = new int[n];
        int[] gaps = new int[n];

        for (int i = 0; i < n; i++) {
            AiItineraryPlan.PlanActivity a = acts.get(i);
            int st = AiPromptBuilder.minutes(a.startTime());
            int et = AiPromptBuilder.minutes(a.endTime());
            if (st <= 0) {
                st = 8 * 60 + i * 150;
            }
            int dur = et > st ? (et - st) : 75;
            stMins[i] = st;
            durMins[i] = Math.max(45, Math.min(135, dur));
            if (i > 0) {
                int prevEnd = stMins[i - 1] + durMins[i - 1];
                gaps[i] = Math.max(25, Math.min(60, st - prevEnd));
            }
        }

        int floorMin = minStart != null ? (minStart.getHour() * 60 + minStart.getMinute()) : -1;
        int ceilMin = maxEnd != null ? (maxEnd.getHour() * 60 + maxEnd.getMinute()) : 22 * 60 + 30;

        boolean needsShiftForward = floorMin >= 0 && stMins[0] < floorMin;
        boolean needsPullToRequestedStart = floorMin >= 0 && stMins[0] > floorMin + 15;
        boolean needsFitBeforeCeil = (stMins[n - 1] + durMins[n - 1]) > ceilMin;

        if (!needsShiftForward && !needsPullToRequestedStart && !needsFitBeforeCeil) {
            return acts;
        }

        if (needsShiftForward || needsPullToRequestedStart) {
            stMins[0] = floorMin;
            for (int i = 1; i < n; i++) {
                int minNext = roundUp5(stMins[i - 1] + durMins[i - 1] + gaps[i]);
                if (needsPullToRequestedStart) {
                    stMins[i] = minNext;
                } else if (stMins[i] < minNext) {
                    stMins[i] = minNext;
                }
            }
        }

        // If end exceeds ceilMin, compact durations & gaps proportionally so everything finishes <= ceilMin
        int projectedEnd = stMins[n - 1] + durMins[n - 1];
        if (projectedEnd > ceilMin) {
            int anchorStart = floorMin >= 0 ? floorMin : Math.min(stMins[0], 8 * 60);
            int avail = Math.max(n * 45, ceilMin - anchorStart);
            int perSlot = avail / n;
            int gap = n > 1 ? Math.max(15, Math.min(30, perSlot / 4)) : 0;
            int visit = Math.max(40, Math.min(90, perSlot - gap));
            int cur = anchorStart;
            for (int i = 0; i < n; i++) {
                stMins[i] = roundUp5(cur);
                durMins[i] = visit;
                cur = stMins[i] + visit + gap;
            }
            if (stMins[n - 1] + durMins[n - 1] > ceilMin) {
                durMins[n - 1] = Math.max(30, ceilMin - stMins[n - 1]);
            }
        }

        List<AiItineraryPlan.PlanActivity> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            AiItineraryPlan.PlanActivity old = acts.get(i);
            int sm = Math.max(0, Math.min(23 * 60 + 15, stMins[i]));
            int em = Math.max(sm + 30, Math.min(23 * 60 + 50, sm + durMins[i]));
            String sStr = formatHm(sm);
            String eStr = formatHm(em);
            out.add(new AiItineraryPlan.PlanActivity(
                    AiPromptBuilder.inferSession(sStr),
                    sStr,
                    eStr,
                    old.placeId(),
                    old.placeName(),
                    old.estimatedCost(),
                    old.reason(),
                    old.address(),
                    old.placeType(),
                    old.latitude(),
                    old.longitude()
            ));
        }
        return out;
    }

    private static List<String> extractExcludedKeywords(String text) {
        List<String> result = new ArrayList<>();
        Matcher m = EXCLUDE_CLAUSE.matcher(text);
        while (m.find()) {
            String phrase = m.group(1).trim().toLowerCase(Locale.ROOT);
            // Skip time/session exclusions already handled above
            if (phrase.startsWith("buổi sáng") || phrase.startsWith("buổi tối")
                    || phrase.startsWith("sáng sớm") || phrase.startsWith("khuya")
                    || phrase.contains("di chuyển xa") || phrase.contains("nắng") || phrase.contains("mưa")) {
                continue;
            }
            // Trim trailing conjunctions
            phrase = phrase.replaceAll("\\s+(và|hoặc|nhưng|vì|do|nên).*$", "").trim();
            if (phrase.length() >= 2 && phrase.length() <= 30 && !result.contains(phrase)) {
                result.add(phrase);
            }
        }
        return List.copyOf(result);
    }

    private static Integer detectNearbyDayNumber(String text, int matchPos) {
        int from = Math.max(0, matchPos - 25);
        int to = Math.min(text.length(), matchPos + 35);
        String slice = text.substring(from, to).toLowerCase(Locale.ROOT);
        if (slice.contains("ngày đầu") || slice.contains("hôm đầu")) {
            return 1;
        }
        Matcher m = SPECIFIC_DAY_PATTERN.matcher(slice);
        if (m.find()) {
            try {
                int d = Integer.parseInt(m.group(1));
                if (d >= 1 && d <= 30) {
                    return d;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private static LocalTime toLocalTime(String hourStr, String minStr, String meridiem, boolean isEndCue) {
        try {
            int h = Integer.parseInt(hourStr);
            int m = (minStr == null || minStr.isBlank()) ? 0 : Integer.parseInt(minStr);
            if (m < 0 || m > 59) {
                m = 0;
            }
            if (meridiem != null) {
                String mer = meridiem.trim().toLowerCase(Locale.ROOT);
                if ((mer.equals("chiều") || mer.equals("tối")) && h >= 1 && h <= 11) {
                    h += 12;
                } else if (mer.equals("trưa") && h >= 1 && h <= 2) {
                    h += 12;
                }
            } else if (isEndCue && h >= 1 && h <= 7) {
                // "kết thúc trước 4h" -> 16:00
                h += 12;
            }
            if (h < 0 || h > 23) {
                return null;
            }
            return LocalTime.of(h, m);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int roundUp5(int mins) {
        return ((mins + 4) / 5) * 5;
    }

    private static String formatHm(int totalMinutes) {
        return String.format("%02d:%02d", totalMinutes / 60, totalMinutes % 60);
    }
}
