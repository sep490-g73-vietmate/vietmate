package com.vietmate.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.ai.dto.AiItineraryPlan;
import com.vietmate.ai.dto.CandidatePlace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds the exact prompts and runs the exact validation rules of the fine-tuned itinerary model
 * ({@code ai/common.py} and {@code itinerary_schema.json}).
 */
public final class AiPromptBuilder {

    public static final String SYSTEM_PROMPT =
            "Bạn là trợ lý lập lịch trình du lịch của VietMate. Chỉ dùng các địa điểm trong danh sách ứng viên, "
            + "ghi đúng place_id và place_name của địa điểm đó. Chia mỗi ngày thành buổi MORNING, AFTERNOON, EVENING "
            + "(nếu khách yêu cầu bắt đầu muộn hoặc kết thúc sớm thì chỉ xếp hoạt động trong đúng khung giờ khách muốn); "
            + "mỗi ngày đầy đủ có bữa trưa và bữa tối ở địa điểm loại nhà hàng nếu danh sách có. Không xếp một điểm tham quan hai lần "
            + "(riêng khách sạn/nhà nghỉ có thể lặp lại qua các đêm). "
            + "Quy tắc lưu trú: nếu chuyến đi có đêm lưu trú thì MỌI ngày có đêm nghỉ (kể cả ngày cuối nếu đêm đó vẫn ở lại) "
            + "phải kết thúc ở khách sạn/nhà nghỉ trong danh sách (nếu có); chỉ ngày cuối không có đêm nghỉ mới được kết thúc ở nơi khác. "
            + "Giờ kết thúc của mỗi hoạt động phải sau giờ bắt đầu và các hoạt động trong cùng ngày không được chồng giờ nhau. "
            + "Tôn trọng giờ mở cửa và mọi yêu cầu riêng của khách. Mỗi ngày chỉ di chuyển giữa tối đa 2 khu vực (area). "
            + "estimated_cost là chi phí ước tính bằng VND cho cả nhóm; tổng không vượt ngân sách. "
            + "Viết summary tối đa 1 câu ngắn, mỗi reason tối đa 10 từ, notes để [] (hệ thống sẽ tự tính chi tiết giờ di chuyển và nơi lưu trú). "
            + "Chỉ trả về một đối tượng JSON đúng cấu trúc: {\"title\", \"summary\", \"days\": [{\"day\", \"theme\", "
            + "\"activities\": [{\"session\", \"start_time\", \"end_time\", \"place_id\", \"place_name\", \"estimated_cost\", "
            + "\"reason\"}]}], \"total_estimated_cost\", \"notes\"}. Không viết gì ngoài JSON.";

    private static final Pattern TIME_PATTERN = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
    private static final Pattern EVENING_ONLY = Pattern.compile(
            "chợ đêm|phố đi bộ|\\bbar\\b|\\bpub\\b|night",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Map<String, int[]> SESSION_BOUNDS = Map.of(
            "MORNING", new int[]{minutes("05:30"), minutes("12:00"), 0},
            "AFTERNOON", new int[]{minutes("11:00"), minutes("18:00"), 1},
            "EVENING", new int[]{minutes("17:00"), minutes("23:55"), 2}
    );

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private AiPromptBuilder() {
    }

    /**
     * Builds the exact user prompt seen by the fine-tuned model during training ({@code common.py::user_prompt}).
     */
    public static String buildUserPrompt(String request, int days, long budgetVnd, List<CandidatePlace> candidates) {
        List<Map<String, Object>> views = candidates.stream()
                .map(CandidatePlace::toPromptMap)
                .toList();
        String candidatesJson;
        try {
            candidatesJson = MAPPER.writeValueAsString(views);
        } catch (JsonProcessingException e) {
            candidatesJson = "[]";
        }
        return "Yêu cầu của khách: " + request + "\n"
                + "Số ngày: " + days + ". Ngân sách: " + budgetVnd + " VND cho cả nhóm "
                + "(không gồm vé máy bay, khách sạn).\n"
                + "Danh sách địa điểm ứng viên (JSON):\n"
                + candidatesJson;
    }

    /**
     * Builds the prompt for regenerating one day or one session while preserving locked activities (UC042).
     */
    public static String buildRegeneratePrompt(
            String destination,
            int dayNumber,
            String scopeName,
            String scopeLabel,
            long remainingBudgetVnd,
            String travelStyle,
            String interests,
            String extraNote,
            List<String> lockedDescriptions,
            List<CandidatePlace> candidates) {

        StringBuilder req = new StringBuilder();
        req.append("Tạo lại ").append(scopeLabel.toLowerCase(Locale.ROOT))
                .append(" của Ngày ").append(dayNumber)
                .append(" tại ").append(destination);
        if (interests != null && !interests.isBlank()) {
            req.append(", sở thích: ").append(interests.trim());
        }
        if (travelStyle != null && !travelStyle.isBlank()) {
            req.append(", nhịp độ: ").append(travelStyle.trim());
        }
        if (!"ALL_DAY".equalsIgnoreCase(scopeName)) {
            req.append(". Chỉ đề xuất các hoạt động trong buổi ").append(scopeName.toUpperCase(Locale.ROOT));
        }
        if (lockedDescriptions != null && !lockedDescriptions.isEmpty()) {
            req.append(". Giữ nguyên và không trùng giờ với các hoạt động đã khóa: ")
                    .append(String.join("; ", lockedDescriptions));
        }
        if (extraNote != null && !extraNote.isBlank()) {
            req.append(". Yêu cầu thêm: ").append(extraNote.trim());
        }
        return buildUserPrompt(req.toString(), 1, Math.max(500_000L, remainingBudgetVnd), candidates);
    }

    /**
     * Builds the repair prompt when the first model output has validation errors ({@code service.py}).
     */
    public static String buildRepairPrompt(List<String> errors) {
        List<String> top = errors.size() > 15 ? errors.subList(0, 15) : errors;
        return "Lịch trình trên có lỗi sau, hãy sửa và trả lại toàn bộ JSON:\n- " + String.join("\n- ", top);
    }

    /**
     * Extracts the outermost JSON object from model text (handles ```json fences).
     */
    public static String extractJsonObject(String text) {
        if (text == null) {
            throw new IllegalArgumentException("Empty AI response");
        }
        String trimmed = text.trim();
        int firstBrace = trimmed.indexOf('{');
        int lastBrace = trimmed.lastIndexOf('}');
        if (firstBrace < 0 || lastBrace <= firstBrace) {
            throw new IllegalArgumentException("No JSON object in AI response");
        }
        return trimmed.substring(firstBrace, lastBrace + 1);
    }

    public static AiItineraryPlan parsePlan(String rawText) throws JsonProcessingException {
        String json = extractJsonObject(rawText);
        return MAPPER.readValue(json, AiItineraryPlan.class);
    }

    /**
     * Fast (< 1 ms) deterministic Java normalizer run right after LLM JSON decoding.
     * Repairs inverted/overlapping activity times, deduplicates repeated sightseeing places within the plan,
     * normalizes canonical place_id/place_name from the candidate pool, aligns session labels, and sums costs
     * so we avoid burning 25–45 seconds on a second LLM self-repair round for arithmetic/time formatting quirks.
     */
    public static AiItineraryPlan autoNormalizePlan(
            AiItineraryPlan plan,
            int expectedDays,
            List<CandidatePlace> candidates) {
        if (plan == null || plan.days() == null || plan.days().isEmpty()) {
            return plan;
        }
        Map<String, CandidatePlace> byId = new LinkedHashMap<>();
        Map<String, CandidatePlace> byName = new LinkedHashMap<>();
        List<CandidatePlace> unusedSights = new ArrayList<>();
        if (candidates != null) {
            for (CandidatePlace c : candidates) {
                if (c.placeId() != null) {
                    byId.put(c.placeId(), c);
                }
                if (c.name() != null) {
                    byName.put(c.name().trim().toLowerCase(Locale.ROOT), c);
                }
                if (!c.isRestaurant() && !"HOTEL".equalsIgnoreCase(c.placeTypeCode())) {
                    unusedSights.add(c);
                }
            }
        }

        java.util.Set<String> visitedSights = new java.util.HashSet<>();
        List<AiItineraryPlan.PlanDay> fixedDays = new ArrayList<>(plan.days().size());
        long grandTotal = 0L;

        for (int dIdx = 0; dIdx < plan.days().size(); dIdx++) {
            AiItineraryPlan.PlanDay day = plan.days().get(dIdx);
            int dayNum = dIdx + 1;
            List<AiItineraryPlan.PlanActivity> rawActs = day.activities() == null ? List.of() : day.activities();
            List<AiItineraryPlan.PlanActivity> cleanActs = new ArrayList<>(rawActs.size());
            int prevEndMin = -1;

            for (int aIdx = 0; aIdx < rawActs.size(); aIdx++) {
                AiItineraryPlan.PlanActivity a = rawActs.get(aIdx);
                CandidatePlace cp = a.placeId() != null ? byId.get(a.placeId()) : null;
                if (cp == null && a.placeName() != null) {
                    cp = byName.get(a.placeName().trim().toLowerCase(Locale.ROOT));
                }
                String pid = cp != null ? cp.placeId() : a.placeId();
                String pname = cp != null ? cp.name() : a.placeName();
                boolean repeatable = cp != null && (cp.isRestaurant()
                        || "HOTEL".equalsIgnoreCase(cp.placeTypeCode())
                        || "LODGING".equalsIgnoreCase(cp.placeTypeCode()));

                // Deduplicate repeated sightseeing stops by swapping in an unused sight or dropping if redundant
                if (cp != null && !repeatable && !visitedSights.add(pid)) {
                    CandidatePlace replacement = unusedSights.stream()
                            .filter(u -> u.placeId() != null && !visitedSights.contains(u.placeId()))
                            .findFirst()
                            .orElse(null);
                    if (replacement != null && rawActs.size() <= 3) {
                        cp = replacement;
                        pid = replacement.placeId();
                        pname = replacement.name();
                        visitedSights.add(pid);
                    } else if (rawActs.size() > 1) {
                        continue;
                    }
                }

                int st = TIME_PATTERN.matcher(a.startTime() == null ? "" : a.startTime().trim()).matches()
                        ? minutes(a.startTime().trim())
                        : (prevEndMin > 0 ? prevEndMin + 20 : 8 * 60 + aIdx * 120);
                int et = TIME_PATTERN.matcher(a.endTime() == null ? "" : a.endTime().trim()).matches()
                        ? minutes(a.endTime().trim())
                        : (st + 75);
                int dur = et > st ? Math.max(30, Math.min(180, et - st)) : 75;

                if (prevEndMin >= 0 && st < prevEndMin + 10) {
                    st = ((prevEndMin + 14) / 5) * 5;
                }
                if (st + 30 > 23 * 60 + 50) {
                    // Activity overflows the end of day — drop excess late stop when day already has stops
                    if (!cleanActs.isEmpty()) {
                        continue;
                    }
                    st = 22 * 60;
                }
                et = Math.min(23 * 60 + 50, st + dur);
                if (et <= st) {
                    et = Math.min(23 * 60 + 55, st + 30);
                }
                prevEndMin = et;

                String stStr = String.format("%02d:%02d", st / 60, st % 60);
                String etStr = String.format("%02d:%02d", et / 60, et % 60);
                String sess = inferSession(stStr);
                long cost = a.estimatedCost() != null && a.estimatedCost() >= 0 ? a.estimatedCost() : 0L;
                grandTotal += cost;

                cleanActs.add(new AiItineraryPlan.PlanActivity(
                        sess,
                        stStr,
                        etStr,
                        pid,
                        pname,
                        cost,
                        a.reason(),
                        cp != null ? cp.address() : a.address(),
                        cp != null ? cp.placeTypeCode() : a.placeType(),
                        cp != null ? cp.latitude() : a.latitude(),
                        cp != null ? cp.longitude() : a.longitude()
                ));
            }
            fixedDays.add(new AiItineraryPlan.PlanDay(
                    dayNum,
                    day.theme() != null && !day.theme().isBlank() ? day.theme() : ("Ngày " + dayNum),
                    cleanActs
            ));
        }

        String safeTitle = (plan.title() != null && !plan.title().isBlank()) ? plan.title() : "Lịch trình du lịch VietMate";
        String safeSummary = (plan.summary() != null && !plan.summary().isBlank()) ? plan.summary() : safeTitle;
        return new AiItineraryPlan(safeTitle, safeSummary, fixedDays, grandTotal, plan.notes());
    }

    /**
     * Validates an AI itinerary plan against the rules of {@code common.py::validate}.
     *
     * @return list of validation error strings (empty when completely valid)
     */
    public static List<String> validatePlan(
            AiItineraryPlan it,
            int expectedDays,
            long budgetVnd,
            String pace,
            List<CandidatePlace> candidates) {

        List<String> errors = new ArrayList<>();
        if (it == null) {
            errors.add("json: null itinerary");
            return errors;
        }
        if (it.title() == null || it.title().isBlank()) {
            errors.add("missing title");
        }
        if (it.summary() == null || it.summary().isBlank()) {
            errors.add("missing summary");
        }
        if (it.days() == null || it.days().isEmpty()) {
            errors.add("missing days");
        }
        if (it.totalEstimatedCost() == null) {
            errors.add("missing total_estimated_cost");
        }

        List<AiItineraryPlan.PlanDay> days = it.days() == null ? List.of() : it.days();
        if (days.size() != expectedDays) {
            errors.add("days: expected " + expectedDays + ", got " + days.size());
        }

        Map<String, CandidatePlace> byId = new LinkedHashMap<>();
        for (CandidatePlace c : candidates) {
            if (c.placeId() != null) {
                byId.put(c.placeId(), c);
            }
        }

        Map<String, Integer> used = new HashMap<>();
        long total = 0L;
        boolean hasFoodCandidate = candidates.stream().anyMatch(CandidatePlace::isRestaurant);
        int maxActsPerDay = switch (pace == null ? "NORMAL" : pace.toUpperCase(Locale.ROOT)) {
            case "RELAXED" -> 5;
            case "PACKED", "ADVENTUROUS" -> 8;
            default -> 6;
        };

        for (int dIdx = 0; dIdx < days.size(); dIdx++) {
            int dayNum = dIdx + 1;
            AiItineraryPlan.PlanDay day = days.get(dIdx);
            if (day.day() == null || day.day() != dayNum) {
                errors.add("day " + dayNum + ": numbered " + day.day());
            }
            List<AiItineraryPlan.PlanActivity> acts = day.activities() == null ? List.of() : day.activities();
            int meals = 0;
            int lastEnd = -1;
            int lastSession = -1;

            for (AiItineraryPlan.PlanActivity a : acts) {
                String where = "day " + dayNum + " " + a.placeId();
                CandidatePlace p = byId.get(a.placeId());
                if (p == null) {
                    errors.add(where + ": not a candidate (invented place)");
                    continue;
                }
                if (a.placeName() == null || !a.placeName().trim().equalsIgnoreCase(p.name().trim())) {
                    errors.add(where + ": name '" + a.placeName() + "' != '" + p.name() + "'");
                }
                used.merge(p.placeId(), 1, Integer::sum);

                String s = a.session();
                int[] bounds = s == null ? null : SESSION_BOUNDS.get(s.toUpperCase(Locale.ROOT));
                if (bounds == null) {
                    errors.add(where + ": session " + s);
                    continue;
                }
                String st = a.startTime() == null ? "" : a.startTime().trim();
                String et = a.endTime() == null ? "" : a.endTime().trim();
                if (!TIME_PATTERN.matcher(st).matches() || !TIME_PATTERN.matcher(et).matches()
                        || minutes(et) <= minutes(st)) {
                    errors.add(where + ": time " + st + "-" + et);
                    continue;
                }
                int stMin = minutes(st);
                int etMin = minutes(et);
                if (stMin < bounds[0] || etMin > bounds[1]) {
                    errors.add(where + ": " + st + "-" + et + " outside " + s);
                }
                if (stMin < lastEnd) {
                    errors.add(where + ": overlaps the previous activity");
                }
                int order = bounds[2];
                if (order < lastSession) {
                    errors.add(where + ": " + s + " after a later session");
                }
                lastEnd = etMin;
                lastSession = order;

                if (p.openHours() != null && p.openHours().contains("-")) {
                    String[] parts = p.openHours().split("-", 2);
                    if (TIME_PATTERN.matcher(parts[0].trim()).matches() && TIME_PATTERN.matcher(parts[1].trim()).matches()) {
                        int openMin = minutes(parts[0].trim());
                        int closeMin = minutes(parts[1].trim());
                        if (closeMin > openMin && (stMin < openMin || etMin > closeMin)) {
                            errors.add(where + ": " + st + "-" + et + " outside opening hours " + p.openHours());
                        }
                    }
                }
                if (EVENING_ONLY.matcher(p.name()).find() && !"EVENING".equalsIgnoreCase(s)) {
                    errors.add(where + ": '" + p.name() + "' only makes sense in the evening");
                }
                if (p.isRestaurant()) {
                    meals++;
                }
                Long cost = a.estimatedCost();
                if (cost == null || cost < 0) {
                    errors.add(where + ": estimated_cost " + cost);
                } else {
                    total += cost;
                }
            }
            if (hasFoodCandidate && meals == 0 && expectedDays > 1) {
                errors.add("day " + dayNum + ": no meal at a restaurant");
            }
            if (acts.size() > maxActsPerDay) {
                errors.add("day " + dayNum + ": " + acts.size() + " activities is too dense for pace " + pace);
            }
        }

        for (Map.Entry<String, Integer> entry : used.entrySet()) {
            CandidatePlace p = byId.get(entry.getKey());
            boolean repeatable = p != null && (p.isRestaurant()
                    || "HOTEL".equalsIgnoreCase(p.placeTypeCode())
                    || "LODGING".equalsIgnoreCase(p.placeTypeCode()));
            if (entry.getValue() > 1 && p != null && !repeatable) {
                errors.add(entry.getKey() + ": visited " + entry.getValue() + " times");
            }
        }

        if (it.totalEstimatedCost() != null) {
            long diff = Math.abs(it.totalEstimatedCost() - total);
            if (diff > Math.max(1000L, Math.round(total * 0.02))) {
                errors.add("total_estimated_cost " + it.totalEstimatedCost() + " != sum of activities " + total);
            }
        }
        if (budgetVnd > 0 && total > budgetVnd) {
            errors.add("over budget: " + total + " > " + budgetVnd);
        }
        return errors;
    }

    /**
     * Enriches each activity in the plan with its candidate's address, place_type, coordinates, and canonical name.
     */
    public static AiItineraryPlan enrichWithCandidates(AiItineraryPlan plan, List<CandidatePlace> candidates) {
        if (plan == null || plan.days() == null) {
            return plan;
        }
        Map<String, CandidatePlace> byId = new LinkedHashMap<>();
        Map<String, CandidatePlace> byName = new LinkedHashMap<>();
        for (CandidatePlace c : candidates) {
            if (c.placeId() != null) {
                byId.put(c.placeId(), c);
            }
            if (c.name() != null) {
                byName.put(c.name().trim().toLowerCase(Locale.ROOT), c);
            }
        }

        List<AiItineraryPlan.PlanDay> newDays = new ArrayList<>();
        long sumCost = 0L;
        int dNum = 1;
        for (AiItineraryPlan.PlanDay d : plan.days()) {
            List<AiItineraryPlan.PlanActivity> newActs = new ArrayList<>();
            for (AiItineraryPlan.PlanActivity a : d.activities()) {
                CandidatePlace p = byId.get(a.placeId());
                if (p == null && a.placeName() != null) {
                    p = byName.get(a.placeName().trim().toLowerCase(Locale.ROOT));
                }
                long cost = a.estimatedCost() != null && a.estimatedCost() >= 0 ? a.estimatedCost() : 0L;
                sumCost += cost;
                if (p != null) {
                    newActs.add(new AiItineraryPlan.PlanActivity(
                            a.session() != null ? a.session() : inferSession(a.startTime()),
                            a.startTime(),
                            a.endTime(),
                            p.placeId(),
                            p.name(),
                            cost,
                            a.reason(),
                            p.address(),
                            p.placeTypeCode(),
                            p.latitude(),
                            p.longitude()
                    ));
                } else {
                    newActs.add(new AiItineraryPlan.PlanActivity(
                            a.session() != null ? a.session() : inferSession(a.startTime()),
                            a.startTime(),
                            a.endTime(),
                            a.placeId(),
                            a.placeName(),
                            cost,
                            a.reason(),
                            a.address(),
                            a.placeType(),
                            a.latitude(),
                            a.longitude()
                    ));
                }
            }
            newDays.add(new AiItineraryPlan.PlanDay(
                    d.day() != null ? d.day() : dNum,
                    d.theme(),
                    newActs
            ));
            dNum++;
        }
        return new AiItineraryPlan(plan.title(), plan.summary(), newDays, sumCost, plan.notes());
    }

    public static String inferSession(String startTime) {
        if (startTime == null || !TIME_PATTERN.matcher(startTime.trim()).matches()) {
            return "MORNING";
        }
        int m = minutes(startTime.trim());
        if (m < minutes("11:30")) {
            return "MORNING";
        }
        if (m < minutes("17:30")) {
            return "AFTERNOON";
        }
        return "EVENING";
    }

    public static int minutes(String hhmm) {
        Matcher m = TIME_PATTERN.matcher(hhmm == null ? "" : hhmm.trim());
        if (!m.matches()) {
            return 0;
        }
        String[] parts = hhmm.trim().split(":");
        return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
    }

    /**
     * Builds a grounded, realistic {@link AiItineraryPlan} when the external LLM API is unavailable or times out.
     *
     * <p>Priority order:
     * <ol>
     *   <li><b>Tier 1</b>: Real-world ground-truth tours from {@code ai/data/drafts/train} ({@code 561.json} onwards).</li>
     *   <li><b>Tier 2</b>: Approved curated itineraries from {@code ai/data/drafts/train} ({@code 1.json .. 560.json}).</li>
     *   <li><b>Tier 3</b>: Travel-time-aligned heuristic planner over retrieved {@link CandidatePlace}s when no
     *       {@code train-draft} exists for the destination.</li>
     * </ol>
     */
    public static AiItineraryPlan buildGroundedFallbackPlan(
            String requestText,
            String destination,
            int expectedDays,
            long budgetVnd,
            String pace,
            List<CandidatePlace> candidates) {
        return buildGroundedFallbackPlan(
                requestText, destination, expectedDays, budgetVnd, pace, candidates, java.util.Set.of());
    }

    public static AiItineraryPlan buildGroundedFallbackPlan(
            String requestText,
            String destination,
            int expectedDays,
            long budgetVnd,
            String pace,
            List<CandidatePlace> candidates,
            java.util.Set<String> excludePlaceIds) {

        var fromTrainDraft = TrainDraftFallbackCatalog.findBestPlan(
                requestText, destination, expectedDays, budgetVnd, pace, candidates, excludePlaceIds);
        if (fromTrainDraft.isPresent()) {
            return fromTrainDraft.get();
        }
        return buildHeuristicCandidatePlan(destination, expectedDays, budgetVnd, pace, candidates);
    }

    static AiItineraryPlan buildHeuristicCandidatePlan(
            String destination,
            int expectedDays,
            long budgetVnd,
            String pace,
            List<CandidatePlace> candidates) {

        int numDays = Math.max(1, expectedDays);
        List<CandidatePlace> rawSights = new ArrayList<>();
        List<CandidatePlace> restaurants = new ArrayList<>();
        if (candidates != null) {
            for (CandidatePlace c : candidates) {
                if (c.isLodging()) {
                    continue;
                }
                if (c.isRestaurant()) {
                    restaurants.add(c);
                } else {
                    rawSights.add(c);
                }
            }
        }
        if (rawSights.isEmpty() && candidates != null) {
            rawSights.addAll(candidates);
        }

        // Order sights along a greedy nearest-neighbor chain so consecutive stops on the same day stay geographically close
        List<CandidatePlace> sights = orderByNearestNeighbor(rawSights);

        int sightsPerDay = switch (pace == null ? "NORMAL" : pace.toUpperCase(Locale.ROOT)) {
            case "RELAXED" -> 2;
            case "PACKED", "ADVENTUROUS" -> 4;
            default -> 3;
        };

        long effectiveBudget = budgetVnd > 0 ? budgetVnd : numDays * 1_500_000L;
        int estTotalStops = numDays * (sightsPerDay + (restaurants.isEmpty() ? 0 : 2));
        long maxPerStop = Math.max(50_000L, (effectiveBudget / Math.max(1, estTotalStops)) / 10_000L * 10_000L);

        List<AiItineraryPlan.PlanDay> days = new ArrayList<>(numDays);
        int sightIdx = 0;
        int foodIdx = 0;
        long runningTotal = 0L;

        for (int d = 1; d <= numDays; d++) {
            List<AiItineraryPlan.PlanActivity> acts = new ArrayList<>();
            CandidatePlace lastStop = null;
            int curMin = 8 * 60; // 08:00 realistic start

            // 1. Morning sightseeing (1 to 2 daytime sights before lunch, respecting road travel time)
            int morningSightQuota = sightsPerDay >= 3 ? 2 : 1;
            for (int m = 0; m < morningSightQuota && sightIdx < sights.size(); m++) {
                CandidatePlace s = sights.get(sightIdx++);
                if (lastStop != null) {
                    curMin += estimateTravelMinutes(lastStop, s);
                }
                if (curMin > 10 * 60 + 30) {
                    sightIdx--;
                    break;
                }
                int visitDur = morningSightQuota == 2 ? 75 : 105;
                int endMin = Math.min(11 * 60 + 20, curMin + visitDur);
                long cost = estimateStopCost(s, maxPerStop, false);
                runningTotal += cost;
                acts.add(new AiItineraryPlan.PlanActivity(
                        "MORNING", formatHhMm(curMin), formatHhMm(endMin), s.placeId(), s.name(), cost,
                        "Tham quan và khám phá " + s.name() + " trong khung giờ buổi sáng mát mẻ."));
                lastStop = s;
                curMin = endMin;
            }

            // 2. Lunch at closest restaurant (~11:30 - 13:00)
            if (!restaurants.isEmpty()) {
                CandidatePlace lunch = pickClosestRestaurant(restaurants, lastStop, foodIdx++);
                int travel = lastStop != null ? estimateTravelMinutes(lastStop, lunch) : 15;
                int lunchStart = Math.max(11 * 60 + 30, curMin + travel);
                int lunchEnd = lunchStart + 75;
                long cLunch = estimateStopCost(lunch, maxPerStop, true);
                runningTotal += cLunch;
                acts.add(new AiItineraryPlan.PlanActivity(
                        "AFTERNOON", formatHhMm(lunchStart), formatHhMm(lunchEnd), lunch.placeId(), lunch.name(), cLunch,
                        "Thưởng thức bữa trưa đặc sản địa phương và nghỉ ngơi tại " + lunch.name() + "."));
                lastStop = lunch;
                curMin = lunchEnd;
            }

            // 3. Afternoon sightseeing (1 to 2 sights between 13:30 and 17:15 — never pushing daytime sights past closing!)
            int afternoonQuota = Math.max(1, sightsPerDay - morningSightQuota);
            for (int af = 0; af < afternoonQuota && sightIdx < sights.size(); af++) {
                CandidatePlace s = sights.get(sightIdx++);
                int travel = lastStop != null ? estimateTravelMinutes(lastStop, s) : 15;
                int stMin = Math.max(13 * 60 + 30, curMin + travel);
                if (stMin > 16 * 60 + 20) {
                    sightIdx--;
                    break;
                }
                int visitDur = afternoonQuota >= 2 ? 75 : 110;
                int etMin = Math.min(17 * 60 + 20, stMin + visitDur);
                long cost = estimateStopCost(s, maxPerStop, false);
                runningTotal += cost;
                acts.add(new AiItineraryPlan.PlanActivity(
                        "AFTERNOON", formatHhMm(stMin), formatHhMm(etMin), s.placeId(), s.name(), cost,
                        "Khám phá cảnh quan và không gian văn hóa buổi chiều tại " + s.name() + "."));
                lastStop = s;
                curMin = etMin;
            }

            // 4. Evening dinner closest to afternoon sight (~18:00 - 19:30)
            if (!restaurants.isEmpty()) {
                CandidatePlace dinner = pickClosestRestaurant(restaurants, lastStop, foodIdx++);
                int travel = lastStop != null ? estimateTravelMinutes(lastStop, dinner) : 15;
                int dinnerStart = Math.max(18 * 60, curMin + travel);
                int dinnerEnd = Math.min(21 * 60, dinnerStart + 80);
                long cDinner = estimateStopCost(dinner, maxPerStop, true);
                runningTotal += cDinner;
                acts.add(new AiItineraryPlan.PlanActivity(
                        "EVENING", formatHhMm(dinnerStart), formatHhMm(dinnerEnd), dinner.placeId(), dinner.name(), cDinner,
                        "Thưởng thức ẩm thực địa phương buổi tối tại " + dinner.name() + "."));
            }

            String theme = "Ngày " + d + ": Khám phá & trải nghiệm " + destination;
            days.add(new AiItineraryPlan.PlanDay(d, theme, acts));
        }

        String title = "Khám phá " + destination + " " + numDays + " ngày"
                + (numDays > 1 ? " " + (numDays - 1) + " đêm" : "");
        String summary = "Lịch trình " + numDays + " ngày tại " + destination
                + " được sắp xếp thuận đường giữa các điểm tham quan và ẩm thực địa phương.";
        List<String> notes = List.of(
                "Khoảng thời gian giữa các điểm đã tính thời gian di chuyển thực tế.",
                "Có thể khóa các điểm yêu thích và bấm Làm lại bằng AI nếu muốn đổi một buổi bất kỳ."
        );

        AiItineraryPlan raw = new AiItineraryPlan(title, summary, days, runningTotal, notes);
        return enrichWithCandidates(raw, candidates == null ? List.of() : candidates);
    }

    private static int estimateTravelMinutes(CandidatePlace a, CandidatePlace b) {
        double km = haversineKm(a, b);
        if (km < 0.3) {
            return 5;
        }
        return Math.max(10, Math.min(90, (int) Math.round(km * 1.35 / 32.0 * 60.0) + 4));
    }

    private static String formatHhMm(int mins) {
        int clamped = Math.max(0, Math.min(23 * 60 + 55, mins));
        return String.format("%02d:%02d", clamped / 60, clamped % 60);
    }

    private static List<CandidatePlace> orderByNearestNeighbor(List<CandidatePlace> input) {
        if (input.size() <= 2) {
            return new ArrayList<>(input);
        }
        List<CandidatePlace> remaining = new ArrayList<>(input);
        List<CandidatePlace> ordered = new ArrayList<>(input.size());
        CandidatePlace cur = remaining.remove(0);
        ordered.add(cur);
        while (!remaining.isEmpty()) {
            final CandidatePlace anchor = cur;
            int bestIdx = 0;
            double bestDist = Double.MAX_VALUE;
            for (int i = 0; i < remaining.size(); i++) {
                double d = haversineKm(anchor, remaining.get(i));
                if (d < bestDist) {
                    bestDist = d;
                    bestIdx = i;
                }
            }
            cur = remaining.remove(bestIdx);
            ordered.add(cur);
        }
        return ordered;
    }

    private static CandidatePlace pickClosestRestaurant(
            List<CandidatePlace> restaurants, CandidatePlace near, int fallbackIdx) {
        if (near == null || near.latitude() == null || near.longitude() == null || restaurants.size() <= 1) {
            return restaurants.get(fallbackIdx % restaurants.size());
        }
        List<CandidatePlace> sorted = new ArrayList<>(restaurants);
        sorted.sort((a, b) -> Double.compare(haversineKm(near, a), haversineKm(near, b)));
        return sorted.get((fallbackIdx % Math.min(2, sorted.size())));
    }

    private static double haversineKm(CandidatePlace a, CandidatePlace b) {
        if (a == null || b == null || a.latitude() == null || a.longitude() == null
                || b.latitude() == null || b.longitude() == null) {
            return 25.0;
        }
        double lat1 = Math.toRadians(a.latitude());
        double lon1 = Math.toRadians(a.longitude());
        double lat2 = Math.toRadians(b.latitude());
        double lon2 = Math.toRadians(b.longitude());
        double h = Math.pow(Math.sin((lat2 - lat1) / 2.0), 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin((lon2 - lon1) / 2.0), 2);
        return 6371.0 * 2.0 * Math.asin(Math.sqrt(h));
    }

    private static long estimateStopCost(CandidatePlace p, long maxPerStop, boolean isMeal) {
        if (p.ticketPrice() != null && p.ticketPrice().signum() > 0) {
            return Math.min(maxPerStop, p.ticketPrice().longValue());
        }
        long base = isMeal ? 250_000L : 80_000L;
        return Math.min(maxPerStop, base);
    }
}

