package com.vietmate.ai.service;

import com.vietmate.ai.dto.FeasibilityIssue;
import com.vietmate.ai.dto.FeasibilityIssue.Severity;
import com.vietmate.ai.dto.FeasibilityIssue.Type;
import com.vietmate.ai.dto.FeasibilityReport;
import com.vietmate.ai.dto.ItineraryDraft;
import com.vietmate.ai.dto.ItineraryDraft.ActivityPlan;
import com.vietmate.ai.dto.ItineraryDraft.DayPlan;
import com.vietmate.ai.dto.ItineraryRequest;
import com.vietmate.place.client.MapsApiException;
import com.vietmate.place.dto.PlaceInfo;
import com.vietmate.place.dto.TravelMode;
import com.vietmate.place.service.PlaceLookupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * AI feasibility check (FE-03): the model proposes, this class checks the proposal against
 * real data from Google Maps and the user's request.
 * <ul>
 *   <li>ERROR: overlapping activities, not enough travel time, place closed at that time or for good,
 *       total cost above the budget</li>
 *   <li>WARNING: place not found on Google Maps, too many activities for the pace, fewer than two meals</li>
 * </ul>
 * Score = 100 − 15 × errors − 5 × warnings (never below 0). When Google Maps is not available the
 * time checks use the travel minutes written by the model and the report says real data was not used.
 */
@Component
public class FeasibilityChecker {

    static final int ERROR_PENALTY = 15;
    static final int WARNING_PENALTY = 5;

    private static final Logger log = LoggerFactory.getLogger(FeasibilityChecker.class);

    private final PlaceLookupService places;

    public FeasibilityChecker(PlaceLookupService places) {
        this.places = places;
    }

    public FeasibilityReport check(ItineraryRequest request, ItineraryDraft draft) {
        List<FeasibilityIssue> issues = new ArrayList<>();
        boolean useMaps = places.available();
        boolean mapsFailed = false;

        for (DayPlan day : draft.days()) {
            DayOfWeek weekday = request.startDate().plusDays(day.day() - 1L).getDayOfWeek();
            List<ActivityPlan> acts = day.activities();
            List<Optional<PlaceInfo>> found = new ArrayList<>();

            for (int j = 0; j < acts.size(); j++) {
                ActivityPlan a = acts.get(j);
                Optional<PlaceInfo> place = Optional.empty();
                if (useMaps && !mapsFailed && !a.rest()) {
                    try {
                        place = places.findPlace(a.place(), request.destination());
                    } catch (MapsApiException e) {
                        log.warn("Places lookup failed, continuing without real data: {}", e.getMessage());
                        mapsFailed = true;
                    }
                    if (!mapsFailed) {
                        checkPlace(issues, day.day(), j, a, place, weekday);
                    }
                }
                found.add(place);

                if (j > 0) {
                    ActivityPlan prev = acts.get(j - 1);
                    long gap = Duration.between(time(prev.end()), time(a.start())).toMinutes();
                    if (gap < 0) {
                        issues.add(new FeasibilityIssue(Type.OVERLAP, Severity.ERROR, day.day(), j,
                                "\"" + a.place() + "\" bắt đầu lúc " + a.start() + " trước khi \"" + prev.place()
                                        + "\" kết thúc (" + prev.end() + ")"));
                        continue;
                    }
                    Integer real = null;
                    Optional<PlaceInfo> from = found.get(j - 1);
                    if (useMaps && !mapsFailed && from.isPresent() && place.isPresent()
                            && from.get().location() != null && place.get().location() != null) {
                        try {
                            OptionalInt minutes = places.travelMinutes(from.get().location(), place.get().location(),
                                    TravelMode.fromAiMode(a.travelFromPrevious() == null ? null : a.travelFromPrevious().mode()));
                            if (minutes.isPresent()) {
                                real = minutes.getAsInt();
                            }
                        } catch (MapsApiException e) {
                            log.warn("Routes lookup failed, continuing without real data: {}", e.getMessage());
                            mapsFailed = true;
                        }
                    }
                    int declared = a.travelFromPrevious() == null || a.travelFromPrevious().minutes() == null
                            ? 0 : a.travelFromPrevious().minutes();
                    int needed = real != null ? real : declared;
                    if (gap < needed) {
                        issues.add(new FeasibilityIssue(Type.TRAVEL_TIME, Severity.ERROR, day.day(), j,
                                "Từ \"" + prev.place() + "\" đến \"" + a.place() + "\" cần khoảng " + needed + " phút"
                                        + (real != null ? " (Google Maps)" : "") + " nhưng chỉ có " + gap + " phút"));
                    }
                }
            }

            long activities = acts.stream().filter(a -> !a.meal() && !a.rest()).count();
            if (activities > request.pace().maxActivitiesPerDay()) {
                issues.add(new FeasibilityIssue(Type.TOO_MANY_ACTIVITIES, Severity.WARNING, day.day(), -1,
                        "Ngày " + day.day() + " có " + activities + " hoạt động, nhịp độ " + request.pace().label()
                                + " chỉ nên tối đa " + request.pace().maxActivitiesPerDay()));
            }
            long meals = acts.stream().filter(ActivityPlan::meal).count();
            if (meals < 2) {
                issues.add(new FeasibilityIssue(Type.MISSING_MEAL, Severity.WARNING, day.day(), -1,
                        "Ngày " + day.day() + " chỉ có " + meals + " bữa ăn"));
            }
        }

        long total = draft.sumOfCosts();
        if (total > request.budget()) {
            issues.add(new FeasibilityIssue(Type.BUDGET, Severity.ERROR, 0, -1,
                    "Tổng chi phí ước tính " + PromptService.money(total) + " vượt ngân sách "
                            + PromptService.money(request.budget())));
        }

        boolean realData = useMaps && !mapsFailed;
        if (!realData) {
            issues.add(new FeasibilityIssue(Type.CHECK_SKIPPED, Severity.WARNING, 0, -1,
                    "Chưa kiểm tra được bằng Google Maps; thời gian di chuyển dùng ước tính của AI"));
        }
        return new FeasibilityReport(score(issues), realData, issues);
    }

    private static void checkPlace(List<FeasibilityIssue> issues, int day, int index, ActivityPlan a,
                                   Optional<PlaceInfo> place, DayOfWeek weekday) {
        if (place.isEmpty()) {
            issues.add(new FeasibilityIssue(Type.PLACE_NOT_FOUND, Severity.WARNING, day, index,
                    "Không tìm thấy \"" + a.place() + "\" trên Google Maps"));
            return;
        }
        PlaceInfo p = place.get();
        if (p.closed()) {
            issues.add(new FeasibilityIssue(Type.PLACE_CLOSED, Severity.ERROR, day, index,
                    "\"" + a.place() + "\" đã đóng cửa theo Google Maps"));
        } else if (!p.isOpen(weekday, time(a.start()), time(a.end()))) {
            issues.add(new FeasibilityIssue(Type.OPENING_HOURS, Severity.ERROR, day, index,
                    "\"" + a.place() + "\" không mở cửa trong khung " + a.start() + " – " + a.end()));
        }
    }

    /** The skipped-check notice is informative only and does not lower the score. */
    static int score(List<FeasibilityIssue> issues) {
        int score = 100;
        for (FeasibilityIssue i : issues) {
            if (i.type() == Type.CHECK_SKIPPED) {
                continue;
            }
            score -= i.severity() == Severity.ERROR ? ERROR_PENALTY : WARNING_PENALTY;
        }
        return Math.max(0, score);
    }

    private static LocalTime time(String hhmm) {
        return LocalTime.parse(hhmm);
    }
}
