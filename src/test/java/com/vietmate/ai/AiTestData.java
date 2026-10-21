package com.vietmate.ai;

import com.vietmate.ai.dto.ItineraryDraft;
import com.vietmate.ai.dto.ItineraryDraft.ActivityPlan;
import com.vietmate.ai.dto.ItineraryDraft.DayPlan;
import com.vietmate.ai.dto.ItineraryDraft.TravelLeg;
import com.vietmate.ai.dto.ItineraryRequest;
import com.vietmate.ai.dto.Pace;

import java.time.LocalDate;
import java.util.List;

/** Shared test data for the ai module. */
public final class AiTestData {

    /** Saturday. */
    public static final LocalDate START = LocalDate.of(2026, 10, 24);

    private AiTestData() {
    }

    public static ItineraryRequest request(int days, long budget, Pace pace) {
        return new ItineraryRequest("Đà Lạt", days, START, 4, "2 người lớn, 2 trẻ em 6 và 9 tuổi", budget,
                List.of("thiên nhiên", "chụp ảnh"), pace, "taxi", "khu trung tâm");
    }

    public static ActivityPlan act(String start, String end, String place, String type, int travel, long cost) {
        return new ActivityPlan(start, end, place, type, new TravelLeg(travel, "TAXI"), cost, "lý do");
    }

    /** One feasible day: breakfast, sightseeing, lunch, rest, sightseeing, dinner. */
    public static ItineraryDraft goodOneDay() {
        return new ItineraryDraft("Một ngày Đà Lạt", 1_300_000L, List.of(new DayPlan(1, List.of(
                act("07:30", "08:30", "Quán A", "MEAL", 0, 200_000),
                act("09:00", "11:00", "Hồ Xuân Hương", "SIGHTSEEING", 15, 0),
                act("11:30", "12:30", "Quán B", "MEAL", 20, 300_000),
                act("12:45", "14:00", "Khách sạn", "REST", 10, 0),
                act("14:30", "16:30", "Thung lũng C", "SIGHTSEEING", 25, 400_000),
                act("17:30", "19:00", "Quán D", "MEAL", 30, 400_000)))), List.of());
    }

    public static final String GOOD_JSON = """
            {"summary":"Một ngày Đà Lạt","totalEstimatedCost":500000,"days":[{"day":1,"activities":[
              {"start":"08:00","end":"09:00","place":"Quán A","type":"MEAL","travelFromPrevious":{"minutes":0,"mode":"WALK"},"estimatedCost":200000,"reason":"gần"},
              {"start":"09:30","end":"11:00","place":"Hồ Xuân Hương","type":"SIGHTSEEING","travelFromPrevious":{"minutes":15,"mode":"TAXI"},"estimatedCost":0,"reason":"đẹp"},
              {"start":"11:30","end":"12:30","place":"Quán B","type":"MEAL","travelFromPrevious":{"minutes":20,"mode":"TAXI"},"estimatedCost":300000,"reason":"ngon"}
            ]}],"notes":["mang áo mưa"]}""";
}
