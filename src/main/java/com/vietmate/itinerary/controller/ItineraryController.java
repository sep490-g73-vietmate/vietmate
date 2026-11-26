package com.vietmate.itinerary.controller;

import com.vietmate.ai.dto.AiItineraryRatingForm;
import com.vietmate.ai.service.AiCoinService;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.TransportFile;
import com.vietmate.itinerary.dto.TransportForm;
import com.vietmate.itinerary.entity.FeasibilityTriggerType;
import com.vietmate.itinerary.entity.TransportFileKind;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.itinerary.entity.VehicleType;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.itinerary.service.NearbySlotFinder;
import com.vietmate.itinerary.dto.NearbyPlace;
import com.vietmate.itinerary.dto.SlotAnchor;
import com.vietmate.member.service.CurrentUserService;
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

    private static final int NEARBY_LIMIT = 5;

    private NearbySlotFinder nearbySlotFinder;

    /** UC044 nearby restaurants / hotels for meal and overnight cards; the button is hidden without a finder. */
    @Autowired(required = false)
    public void setNearbySlotFinder(NearbySlotFinder nearbySlotFinder) {
        this.nearbySlotFinder = nearbySlotFinder;
    }

    @GetMapping
    public String list(@RequestParam(defaultValue = "false") boolean create, Authentication auth, Model model) {
        if (create) {
            return "redirect:/itineraries/new";   // old links of the dashboard
        }
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("itineraries", itineraryService.listMine(userId));
        return "itinerary/my-itineraries";
    }

    /** UC027 create page (mockup "Tạo lịch trình mới"); the AI choice stays locked until UC042 is built. */
    @GetMapping("/new")
    public String newItinerary(Model model) {
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new ItineraryForm());
        }
        model.addAttribute("styles", TripTravelStyle.values());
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
        model.addAttribute("nearbyEnabled", nearbySlotFinder != null);
        return "itinerary/itinerary-edit";
    }

    /** UC044: 3 – 5 real restaurants / hotels around the stop before a meal / overnight card (Trip Owner only). */
    @GetMapping("/{id}/activities/{activityId}/nearby")
    public String nearby(@PathVariable Long id, @PathVariable Long activityId, Authentication auth, Model model,
                         RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        SlotAnchor anchor;
        try {
            anchor = itineraryService.slotAnchor(id, activityId, userId);
        } catch (ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/itineraries/" + id;
        }
        List<NearbyPlace> places = List.of();
        String error = null;
        if (nearbySlotFinder == null) {
            error = "Chức năng gợi ý quán / chỗ nghỉ gần đây chưa sẵn sàng.";
        } else if (!anchor.hasAnchor()) {
            error = "Chưa có vị trí để gợi ý: hãy thêm một điểm có vị trí trước bữa ăn / chỗ nghỉ này.";
        } else {
            try {
                places = nearbySlotFinder.find(anchor, NEARBY_LIMIT);
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(ItineraryController.class).warn("Nearby search failed", e);
                error = "Chưa tìm được địa điểm gần đây lúc này, vui lòng thử lại sau.";
            }
            if (error == null && places.isEmpty()) {
                error = "Không tìm thấy địa điểm phù hợp quanh " + anchor.anchorName() + ".";
            }
        }
        model.addAttribute("tripId", id);
        model.addAttribute("anchor", anchor);
        model.addAttribute("places", places);
        model.addAttribute("nearbyError", error);
        return "itinerary/slot-nearby";
    }

    @PostMapping("/{id}/activities/{activityId}/nearby/choose")
    public String chooseNearby(@PathVariable Long id, @PathVariable Long activityId,
                               @RequestParam(required = false) String placeId,
                               @RequestParam String name,
                               @RequestParam(required = false) String address,
                               @RequestParam java.math.BigDecimal latitude,
                               @RequestParam java.math.BigDecimal longitude,
                               Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            itineraryService.chooseSlotPlace(id, activityId, userId,
                    new NearbyPlace(placeId, name, address, latitude, longitude, null, 0, null));
            recheckAfterManualEdit(id, userId);
            ra.addFlashAttribute("successMessage", "Đã chọn " + name + ".");
        } catch (ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/itineraries/" + id;
    }

    @PostMapping("/{id}/activities/{activityId}/nearby/clear")
    public String clearNearby(@PathVariable Long id, @PathVariable Long activityId, Authentication auth,
                              RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            itineraryService.clearSlotPlace(id, activityId, userId);
            recheckAfterManualEdit(id, userId);
            ra.addFlashAttribute("successMessage", "Đã bỏ chọn, thẻ trở về dạng ghi chung.");
        } catch (ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/itineraries/" + id;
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
            model.addAttribute("activityForm", itineraryService.activityForm(id, activityId, userId));
            model.addAttribute("subsequentUnlockedCount", itineraryService.countSubsequentUnlockedActivities(id, activityId, userId));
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
                                 Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!result.hasErrors()) {
            try {
                int cascaded = 0;
                ItineraryService.OverflowPolicy policy = ItineraryService.OverflowPolicy.fromParam(overflowPolicy);
                if (cascadeBelow) {
                    cascaded = itineraryService.updateActivity(id, activityId, userId, form, true, policy);
                } else {
                    itineraryService.updateActivity(id, activityId, userId, form);
                }
                recheckAfterManualEdit(id, userId);
                ra.addFlashAttribute("successMessage", cascaded > 0
                        ? "Đã lưu hoạt động và tự động cập nhật giờ cho " + cascaded + " địa điểm bên dưới."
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
                                          RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        String anchor = dayId != null ? "#day-" + dayId : "";
        try {
            ItineraryService.OverflowPolicy policy = ItineraryService.OverflowPolicy.fromParam(overflowPolicy);
            int cascaded = itineraryService.updateActivityTime(id, activityId, userId, startTime, endTime, cascadeBelow, policy);
            recheckAfterManualEdit(id, userId);
            ra.addFlashAttribute("successMessage", cascaded > 0
                    ? "⏱️ Đã cập nhật giờ và tự động điều chỉnh " + cascaded + " địa điểm phía dưới cho phù hợp."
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
                             Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/itineraries/" + id + "#day-" + dayId, "Đã đổi thứ tự, giờ các hoạt động được tính lại.",
                () -> {
                    itineraryService.reorderActivities(id, dayId, userId, activityIds);
                    recheckAfterManualEdit(id, userId);
                }, null);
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
        ra.addFlashAttribute("errorMessage", "Không tìm thấy lịch trình hoặc hoạt động.");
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
