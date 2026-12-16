package com.vietmate.itinerary.controller;

import com.vietmate.ai.dto.AiItineraryRatingForm;
import com.vietmate.ai.service.AiCoinService;
import com.vietmate.ai.service.AiItineraryService;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.ai.service.FixedSlotScheduleHelper;
import com.vietmate.ai.service.SpecialRequestCatalog;
import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.TimeChange;
import com.vietmate.itinerary.dto.TransportFile;
import com.vietmate.itinerary.dto.TransportForm;
import com.vietmate.itinerary.entity.FeasibilityTriggerType;
import com.vietmate.itinerary.entity.TransportFileKind;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.itinerary.entity.VehicleType;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.NoSuchElementException;

/**
 * UC12 Manage My Itineraries and UC13 Manage Transport Details (SCR-10 list, SCR-12 itinerary page). Owner: Bắc.
 * Only the Trip Owner changes an itinerary; members only view it (GBR-02).
 */
@Controller
@RequestMapping("/itineraries")
public class ItineraryController {

    private final ItineraryService itineraryService;
    private final CurrentUserService currentUserService;
    private FeasibilityService feasibilityService;
    private AiCoinService aiCoinService;
    private AiItineraryService aiItineraryService;

    public ItineraryController(ItineraryService itineraryService, CurrentUserService currentUserService) {
        this.itineraryService = itineraryService;
        this.currentUserService = currentUserService;
    }

    @Autowired(required = false)
    public void setFeasibilityService(FeasibilityService feasibilityService) {
        this.feasibilityService = feasibilityService;
    }

    @Autowired(required = false)
    public void setAiCoinService(AiCoinService aiCoinService) {
        this.aiCoinService = aiCoinService;
    }

    @Autowired(required = false)
    public void setAiItineraryService(AiItineraryService aiItineraryService) {
        this.aiItineraryService = aiItineraryService;
    }

    @GetMapping
    public String list(@RequestParam(defaultValue = "false") boolean create, Authentication auth, Model model) {
        if (create) {
            return "redirect:/itineraries/new";   // old links of the dashboard
        }
        return "forward:/dashboard?view=all";   // W14 (Bắc 09/12): My Itineraries is merged into the dashboard
    }

    /** UC027 create page (mockup "Tạo lịch trình mới"); respects ?mode=ai (DEF-74). */
    @GetMapping("/new")
    public String newItinerary(@RequestParam(value = "mode", required = false) String mode, Model model) {
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new ItineraryForm());
        }
        if ("ai".equalsIgnoreCase(mode)) {
            model.addAttribute("aiMode", true);
        }
        model.addAttribute("styles", TripTravelStyle.values());
        model.addAttribute("specialRequestGroups", SpecialRequestCatalog.groupedOptions());
        model.addAttribute("specialRequestConflicts", SpecialRequestCatalog.conflictRules());
        return "itinerary/new-itinerary";
    }

    @PostMapping
    public String create(@Valid @ModelAttribute("form") ItineraryForm form, BindingResult result,
                         Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!result.hasErrors()) {
            try {
                Long id = itineraryService.create(userId, form);
                ra.addFlashAttribute("successMessage", "Đã tạo lịch trình. Hãy thêm hoạt động cho từng ngày.");
                return "redirect:/itineraries/" + id;
            } catch (ItineraryRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        model.addAttribute("styles", TripTravelStyle.values());
        model.addAttribute("specialRequestGroups", SpecialRequestCatalog.groupedOptions());
        model.addAttribute("specialRequestConflicts", SpecialRequestCatalog.conflictRules());
        return "itinerary/new-itinerary";
    }

    @GetMapping("/{id}")
    public String view(@PathVariable Long id, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("it", itineraryService.view(id, userId));
        if (feasibilityService != null) {
            try {
                model.addAttribute("feasibility", feasibilityService.latestOrCheck(id, userId).orElse(null));
            } catch (Exception ignored) {
                // Keep itinerary view working even if trip isn't persisted in mock tests
            }
        }
        if (aiCoinService != null) {
            try {
                model.addAttribute("canRateAiTrip", aiCoinService.canRateAiTrip(userId, id));
                model.addAttribute("existingAiRating", aiCoinService.findItineraryRating(userId, id).orElse(null));
                model.addAttribute("aiRatingForm", new AiItineraryRatingForm());
            } catch (Exception ignored) {
            }
        }
        model.addAttribute("activityForm", new ActivityForm());
        model.addAttribute("transportForm", new TransportForm());
        model.addAttribute("vehicles", VehicleType.values());
        return "itinerary/itinerary-edit";
    }

    @GetMapping("/{id}/edit")
    public String editInfo(@PathVariable Long id, Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            model.addAttribute("form", itineraryService.editForm(id, userId));
        } catch (ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/itineraries/" + id;
        }
        model.addAttribute("tripId", id);
        model.addAttribute("styles", TripTravelStyle.values());
        return "itinerary/itinerary-info";
    }

    @PostMapping("/{id}/edit")
    public String updateInfo(@PathVariable Long id, @Valid @ModelAttribute("form") ItineraryForm form, BindingResult result,
                             Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!result.hasErrors()) {
            try {
                itineraryService.update(id, userId, form);
                recheckAfterManualEdit(id, userId);
                ra.addFlashAttribute("successMessage", "Đã lưu thông tin lịch trình.");
                return "redirect:/itineraries/" + id;
            } catch (ItineraryRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        model.addAttribute("tripId", id);
        model.addAttribute("styles", TripTravelStyle.values());
        return "itinerary/itinerary-info";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/itineraries", "Đã xóa lịch trình.", () -> itineraryService.delete(id, userId), "/itineraries/" + id);
    }

    @PostMapping("/{id}/days/{dayId}/activities")
    public String addActivity(@PathVariable Long id, @PathVariable Long dayId,
                              @Valid @ModelAttribute("activityForm") ActivityForm form, BindingResult result,
                              Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        String target = "redirect:/itineraries/" + id + "#day-" + dayId;
        if (result.hasErrors()) {
            return keepActivity(ra, dayId, form, result.getAllErrors().get(0).getDefaultMessage(), target);
        }
        try {
            itineraryService.addActivity(id, dayId, userId, form);
            recheckAfterManualEdit(id, userId);
            ra.addFlashAttribute("successMessage", "Đã thêm hoạt động.");
        } catch (ItineraryRuleException e) {
            return keepActivity(ra, dayId, form, e.getMessage(), target);
        }
        return target;
    }

    /** DEF-32: a refused activity keeps the typed values and shows the message under the form of its day (MSG74). */
    private static String keepActivity(RedirectAttributes ra, Long dayId, ActivityForm form, String message, String target) {
        ra.addFlashAttribute("failedActivity", form);
        ra.addFlashAttribute("failedDayId", dayId);
        ra.addFlashAttribute("activityError", message);
        return target;
    }

    @GetMapping("/{id}/activities/{activityId}/edit")
    public String editActivity(@PathVariable Long id, @PathVariable Long activityId, Authentication auth, Model model,
                               RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            ActivityForm af = itineraryService.activityForm(id, activityId, userId);
            model.addAttribute("activityForm", af);
            model.addAttribute("subsequentUnlockedCount", itineraryService.countSubsequentUnlockedActivities(id, activityId, userId));
            String slotKind = FixedSlotScheduleHelper.slotKindOf(
                    af.getPlaceId(), af.getPlaceName(), af.getDetails(), null, af.getStartTime());
            if (slotKind != null && aiItineraryService != null) {
                try {
                    model.addAttribute("placeOptions", aiItineraryService.listPlaceOptionsForActivity(id, activityId, userId));
                    model.addAttribute("slotKind", slotKind);
                } catch (Exception ignored) {
                }
            }
        } catch (ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/itineraries/" + id;
        }
        model.addAttribute("tripId", id);
        model.addAttribute("activityId", activityId);
        return "itinerary/activity-edit";
    }

    @PostMapping("/{id}/activities/{activityId}/edit")
    public String updateActivity(@PathVariable Long id, @PathVariable Long activityId,
                                 @Valid @ModelAttribute("activityForm") ActivityForm form, BindingResult result,
                                 @RequestParam(value = "cascadeBelow", defaultValue = "false") boolean cascadeBelow,
                                 @RequestParam(value = "overflowPolicy", required = false) String overflowPolicy,
                                 Authentication auth, Model model, RedirectAttributes ra, HttpSession session) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!result.hasErrors()) {
            try {
                List<TimeChange.Snapshot> before = snapshot(id, userId);
                int cascaded = 0;
                ItineraryService.OverflowPolicy policy = ItineraryService.OverflowPolicy.fromParam(overflowPolicy);
                if (cascadeBelow) {
                    cascaded = itineraryService.updateActivity(id, activityId, userId, form, true, policy);
                } else {
                    itineraryService.updateActivity(id, activityId, userId, form);
                }
                int moved = recordShifts(id, userId, activityId, before, session, ra);
                recheckAfterManualEdit(id, userId);
                ra.addFlashAttribute("successMessage", moved > 0
                        ? "Đã lưu hoạt động và dời giờ " + moved + " địa điểm bên dưới."
                        : "Đã lưu hoạt động.");
                return "redirect:/itineraries/" + id;
            } catch (ItineraryRuleException e) {
                String msg = e.getMessage() == null ? "" : e.getMessage();
                if (msg.startsWith("DAY_OVERFLOW:") || msg.startsWith("OVERFLOW_NO_NEXT_DAY:")) {
                    model.addAttribute("overflowNeedsChoice", true);
                    model.addAttribute("overflowHasNextDay", !msg.startsWith("OVERFLOW_NO_NEXT_DAY:"));
                    model.addAttribute("errorMessage", msg.replaceFirst("^(DAY_OVERFLOW|OVERFLOW_NO_NEXT_DAY):\\s*", ""));
                } else {
                    model.addAttribute("errorMessage", msg);
                }
            }
        }
        model.addAttribute("tripId", id);
        model.addAttribute("activityId", activityId);
        model.addAttribute("subsequentUnlockedCount", itineraryService.countSubsequentUnlockedActivities(id, activityId, userId));
        return "itinerary/activity-edit";
    }

    @PostMapping("/{id}/activities/{activityId}/quick-time")
    public String quickUpdateActivityTime(@PathVariable Long id,
                                          @PathVariable Long activityId,
                                          @RequestParam(value = "dayId", required = false) Long dayId,
                                          @RequestParam(value = "startTime", required = false)
                                          @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.TIME)
                                          java.time.LocalTime startTime,
                                          @RequestParam(value = "endTime", required = false)
                                          @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.TIME)
                                          java.time.LocalTime endTime,
                                          @RequestParam(value = "cascadeBelow", defaultValue = "false") boolean cascadeBelow,
                                          @RequestParam(value = "overflowPolicy", required = false) String overflowPolicy,
                                          Authentication auth,
                                          RedirectAttributes ra, HttpSession session) {
        Long userId = currentUserService.requireUserId(auth.getName());
        String anchor = dayId != null ? "#day-" + dayId : "";
        try {
            ItineraryService.OverflowPolicy policy = ItineraryService.OverflowPolicy.fromParam(overflowPolicy);
            List<TimeChange.Snapshot> before = snapshot(id, userId);
            itineraryService.updateActivityTime(id, activityId, userId, startTime, endTime, cascadeBelow, policy);
            int moved = recordShifts(id, userId, activityId, before, session, ra);
            recheckAfterManualEdit(id, userId);
            ra.addFlashAttribute("successMessage", moved > 0
                    ? "⏱️ Đã lưu giờ mới và dời giờ " + moved + " địa điểm phía dưới."
                    : "⏱️ Đã cập nhật khung giờ hoạt động.");
        } catch (ItineraryRuleException e) {
            String msg = e.getMessage() == null ? "" : e.getMessage();
            if (msg.startsWith("DAY_OVERFLOW:") || msg.startsWith("OVERFLOW_NO_NEXT_DAY:")) {
                ra.addFlashAttribute("overflowActivityId", activityId);
                ra.addFlashAttribute("overflowDayId", dayId);
                ra.addFlashAttribute("overflowStartTime", startTime != null ? startTime.toString() : "");
                ra.addFlashAttribute("overflowEndTime", endTime != null ? endTime.toString() : "");
                ra.addFlashAttribute("overflowHasNextDay", !msg.startsWith("OVERFLOW_NO_NEXT_DAY:"));
                ra.addFlashAttribute("errorMessage", msg.replaceFirst("^(DAY_OVERFLOW|OVERFLOW_NO_NEXT_DAY):\\s*", ""));
            } else {
                ra.addFlashAttribute("errorMessage", msg);
            }
        }
        return "redirect:/itineraries/" + id + anchor;
    }

    @PostMapping("/{id}/activities/{activityId}/delete")
    public String deleteActivity(@PathVariable Long id, @PathVariable Long activityId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/itineraries/" + id, "Đã xóa hoạt động.", () -> {
            itineraryService.deleteActivity(id, activityId, userId);
            recheckAfterManualEdit(id, userId);
        }, null);
    }

    @PostMapping("/{id}/activities/{activityId}/move")
    public String moveActivity(@PathVariable Long id, @PathVariable Long activityId,
                               @RequestParam ItineraryService.Direction direction, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/itineraries/" + id, null, () -> {
            itineraryService.moveActivity(id, activityId, userId, direction);
            recheckAfterManualEdit(id, userId);
        }, null);
    }

    /** UC035: the day page posts the new order after a drag and drop. */
    @PostMapping("/{id}/days/{dayId}/reorder")
    public String reorderDay(@PathVariable Long id, @PathVariable Long dayId, @RequestParam("activityIds") List<Long> activityIds,
                             Authentication auth, RedirectAttributes ra, HttpSession session) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/itineraries/" + id + "#day-" + dayId, null,
                () -> {
                    List<TimeChange.Snapshot> before = snapshot(id, userId);
                    itineraryService.reorderActivities(id, dayId, userId, activityIds);
                    int moved = recordShifts(id, userId, null, before, session, ra);
                    recheckAfterManualEdit(id, userId);
                    ra.addFlashAttribute("successMessage", moved > 0
                            ? "Đã đổi thứ tự và dời giờ " + moved + " địa điểm."
                            : "Đã đổi thứ tự.");
                }, null);
    }

    /** W13-2.3: activities that would move if the new time were saved (UC033 alternative flow); nothing is saved. */
    @GetMapping(value = "/{id}/activities/{activityId}/quick-time/preview", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public java.util.Map<String, Object> previewTime(@PathVariable Long id, @PathVariable Long activityId,
                                                     @RequestParam("startTime")
                                                     @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.TIME)
                                                     java.time.LocalTime startTime,
                                                     @RequestParam("endTime")
                                                     @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.TIME)
                                                     java.time.LocalTime endTime,
                                                     @RequestParam(value = "cascadeBelow", defaultValue = "true") boolean cascadeBelow,
                                                     Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        TimeChange.Preview p;
        try {
            p = itineraryService.previewActivityTime(id, activityId, userId, startTime, endTime, cascadeBelow);
        } catch (ItineraryRuleException e) {
            p = TimeChange.Preview.failed(e.getMessage());
        }
        List<java.util.Map<String, Object>> shifts = new java.util.ArrayList<>();
        for (TimeChange.Shift s : p.shifts()) {
            if (activityId.equals(s.activityId())) {
                continue;
            }
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("name", s.placeName());
            m.put("oldTime", hhmm(s.oldStart()) + (s.oldEnd() != null ? " – " + hhmm(s.oldEnd()) : ""));
            m.put("newTime", hhmm(s.newStart()) + (s.newEnd() != null ? " – " + hhmm(s.newEnd()) : ""));
            m.put("label", s.label());
            m.put("late", s.late());
            shifts.add(m);
        }
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("ok", p.ok());
        out.put("error", p.error());
        out.put("shifts", shifts);
        out.put("kept", p.kept());
        out.put("warnings", p.warnings());
        return out;
    }

    /** W13-2.3: puts back the times of the last change (time change or drag and drop) of this trip. */
    @PostMapping("/{id}/time-undo")
    public String undoTimes(@PathVariable Long id, Authentication auth, HttpSession session, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        Object saved = session.getAttribute(TIME_UNDO);
        if (!(saved instanceof TimeUndo undo) || !undo.tripId().equals(id)) {
            ra.addFlashAttribute("errorMessage", "Không còn thay đổi giờ nào để hoàn tác.");
            return "redirect:/itineraries/" + id;
        }
        return run(ra, "/itineraries/" + id, "Đã hoàn tác, giờ các địa điểm trở lại như trước.", () -> {
            itineraryService.restoreTimes(id, userId, undo.snapshot());
            session.removeAttribute(TIME_UNDO);
            recheckAfterManualEdit(id, userId);
        }, null);
    }

    static final String TIME_UNDO = "vm.itinerary.timeUndo";

    /** The snapshot the undo button puts back; one per session, the last change only. */
    record TimeUndo(Long tripId, List<TimeChange.Snapshot> snapshot) implements java.io.Serializable {
    }

    private List<TimeChange.Snapshot> snapshot(Long tripId, Long userId) {
        List<TimeChange.Snapshot> s = itineraryService.timeSnapshot(tripId, userId);
        return s == null ? List.of() : List.copyOf(s);
    }

    /**
     * Compares the trip with the snapshot taken before the change: the moved cards are highlighted on the page and the
     * snapshot is kept for "Hoàn tác". Returns how many activities other than {@code editedId} moved.
     */
    private int recordShifts(Long tripId, Long userId, Long editedId, List<TimeChange.Snapshot> before,
                             HttpSession session, RedirectAttributes ra) {
        if (before.isEmpty()) {
            return 0;
        }
        List<TimeChange.Snapshot> after = snapshot(tripId, userId);
        List<TimeChange.Shift> shifts = TimeChange.diff(before, after);
        if (shifts.isEmpty()) {
            return 0;
        }
        ra.addFlashAttribute("timeShifts", TimeChange.byActivity(shifts));
        if (TimeChange.sameActivities(before, after)) {
            session.setAttribute(TIME_UNDO, new TimeUndo(tripId, new java.util.ArrayList<>(before)));
            ra.addFlashAttribute("timeUndo", true);
        }
        return (int) shifts.stream().filter(s -> !s.activityId().equals(editedId)).count();
    }

    private static String hhmm(java.time.LocalTime t) {
        return t == null ? "--:--" : String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    @PostMapping("/{id}/activities/{activityId}/lock")
    public String toggleLock(@PathVariable Long id, @PathVariable Long activityId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/itineraries/" + id, null, () -> itineraryService.toggleLock(id, activityId, userId), null);
    }

    /** UC038 / UC039: the details, plus an optional vehicle photo and booking receipt (DR-50). */
    @PostMapping("/{id}/activities/{activityId}/transport")
    public String saveTransport(@PathVariable Long id, @PathVariable Long activityId,
                                @Valid @ModelAttribute("transportForm") TransportForm form, BindingResult result,
                                @RequestParam(value = "vehiclePhoto", required = false) MultipartFile vehiclePhoto,
                                @RequestParam(value = "receipt", required = false) MultipartFile receipt,
                                Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (result.hasErrors()) {
            ra.addFlashAttribute("errorMessage", result.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/itineraries/" + id;
        }
        return run(ra, "/itineraries/" + id, "Đã lưu phương tiện.", () -> {
            itineraryService.saveTransport(id, activityId, userId, form);
            if (vehiclePhoto != null && !vehiclePhoto.isEmpty()) {
                itineraryService.attachTransportFile(id, activityId, userId, TransportFileKind.VEHICLE_PHOTO, vehiclePhoto);
            }
            if (receipt != null && !receipt.isEmpty()) {
                itineraryService.attachTransportFile(id, activityId, userId, TransportFileKind.RECEIPT, receipt);
            }
            recheckAfterManualEdit(id, userId);   // the vehicle decides the travel time (GBR-01)
        }, null);
    }

    @PostMapping("/{id}/activities/{activityId}/transport/delete")
    public String deleteTransport(@PathVariable Long id, @PathVariable Long activityId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/itineraries/" + id, "Đã xóa phương tiện.", () -> {
            itineraryService.deleteTransport(id, activityId, userId);
            recheckAfterManualEdit(id, userId);
        }, null);
    }

    /** UC037: members open the vehicle photo or the receipt; the files are never served as static content (DR-50). */
    @GetMapping("/{id}/activities/{activityId}/transport/files/{kind}")
    public ResponseEntity<Resource> transportFile(@PathVariable Long id, @PathVariable Long activityId, @PathVariable String kind,
                                                  Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        TransportFile f = itineraryService.transportFile(id, activityId, userId, TransportFileKind.fromSlug(kind));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(f.fileName()).build().toString())
                .body(f.resource());
    }

    @PostMapping("/{id}/activities/{activityId}/transport/files/{kind}/delete")
    public String removeTransportFile(@PathVariable Long id, @PathVariable Long activityId, @PathVariable String kind,
                                      Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        TransportFileKind k = TransportFileKind.fromSlug(kind);
        String done = k == TransportFileKind.VEHICLE_PHOTO ? "Đã xóa ảnh xe." : "Đã xóa hóa đơn.";
        return run(ra, "/itineraries/" + id, done, () -> itineraryService.removeTransportFile(id, activityId, userId, k), null);
    }

    @ExceptionHandler(NoSuchElementException.class)
    public String notFound(RedirectAttributes ra) {
        ra.addFlashAttribute("errorMessage", "Không tìm thấy lịch trình hoặc lịch trình đã bị xóa.");
        return "redirect:/itineraries";
    }

    /** GBR-01: automatically re-check itinerary feasibility after each manual modification. */
    private void recheckAfterManualEdit(Long tripId, Long userId) {
        if (feasibilityService != null) {
            try {
                feasibilityService.check(tripId, userId, FeasibilityTriggerType.MANUAL_EDIT);
            } catch (Exception ignored) {
                // Non-blocking if mocked or maps unavailable
            }
        }
    }

    /** Runs a change; a broken business rule comes back to the page as an error message. */
    private String run(RedirectAttributes ra, String target, String success, Runnable action, String targetOnError) {
        try {
            action.run();
            if (success != null) {
                ra.addFlashAttribute("successMessage", success);
            }
            return "redirect:" + target;
        } catch (ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:" + (targetOnError != null ? targetOnError : target);
        }
    }
}
