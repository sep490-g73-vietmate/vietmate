package com.vietmate.ai.controller;

import com.vietmate.ai.dto.FeasibilityReportView;
import com.vietmate.ai.dto.FixSuggestion;
import com.vietmate.ai.dto.PlaceChoiceOption;
import com.vietmate.ai.dto.RegenerateForm;
import com.vietmate.ai.dto.RegeneratePreview;
import com.vietmate.ai.dto.RegenerateScope;
import com.vietmate.ai.service.AiCoinPricing;
import com.vietmate.ai.service.AiGenerationJobService;
import com.vietmate.ai.service.AiItineraryService;
import com.vietmate.ai.service.AiRuleException;
import com.vietmate.ai.service.FeasibilityService;
import com.vietmate.ai.service.AiInputSafetyGuard;
import com.vietmate.ai.service.SpecialRequestCatalog;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.entity.FeasibilityTriggerType;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.NoSuchElementException;

/**
 * Controller for AI Itinerary & Feasibility Check features (SCR-11, SCR-12, SCR-15 | UC041–UC045 | GBR-01, GBR-04, GBR-19).
 * Owner: Tùng.
 */
@Controller
public class AiItineraryController {

    private final AiItineraryService aiItineraryService;
    private final FeasibilityService feasibilityService;
    private final ItineraryService itineraryService;
    private final CurrentUserService currentUserService;
    private AiGenerationJobService aiGenerationJobService;
    private final java.util.concurrent.ConcurrentHashMap<String, Thread> activeRegenerateThreads =
            new java.util.concurrent.ConcurrentHashMap<>();

    public AiItineraryController(AiItineraryService aiItineraryService,
                                 FeasibilityService feasibilityService,
                                 ItineraryService itineraryService,
                                 CurrentUserService currentUserService) {
        this.aiItineraryService = aiItineraryService;
        this.feasibilityService = feasibilityService;
        this.itineraryService = itineraryService;
        this.currentUserService = currentUserService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setAiGenerationJobService(AiGenerationJobService aiGenerationJobService) {
        this.aiGenerationJobService = aiGenerationJobService;
    }

    /** Full-page live itinerary workspace shown immediately while AI streams each day over SSE. */
    @GetMapping("/itineraries/ai-generating/{jobId}")
    public String viewGeneratingItinerary(@PathVariable String jobId,
                                          Authentication auth,
                                          Model model,
                                          RedirectAttributes ra) {
        if (aiGenerationJobService == null) {
            return "redirect:/itineraries";
        }
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            var st = aiGenerationJobService.status(jobId, userId);
            if ("DONE".equals(st.get("status")) && st.get("redirectUrl") != null) {
                return "redirect:" + st.get("redirectUrl");
            }
            if ("CANCELLED".equals(st.get("status"))) {
                return "redirect:/itineraries/new?mode=ai";
            }
            model.addAttribute("jobId", jobId);
            model.addAttribute("destination", st.get("destination"));
            model.addAttribute("days", st.get("days"));
            model.addAttribute("nights", st.get("nights"));
            model.addAttribute("partySize", st.get("partySize"));
            model.addAttribute("budgetPerPerson", st.get("budgetPerPerson"));
            model.addAttribute("budgetTotal", st.get("budgetTotal"));
            model.addAttribute("travelStyleLabel", st.get("travelStyleLabel"));
            return "itinerary/ai-generating";
        } catch (NoSuchElementException e) {
            ra.addFlashAttribute("errorMessage", "Tác vụ tạo lịch trình đã hết hạn hoặc không tồn tại.");
            return "redirect:/itineraries";
        }
    }

    /** Backward-compatible overload for direct Java callers where specialRequestCodes are already bound on form. */
    public String generateWithAi(ItineraryForm form,
                                 BindingResult result,
                                 String aiPrompt,
                                 Authentication auth,
                                 Model model,
                                 RedirectAttributes ra) {
        return generateWithAi(form, result, aiPrompt, null, auth, model, ra);
    }

    /** UC041: Generate a complete itinerary using the fine-tuned AI model and run feasibility check (UC043). */
    @PostMapping({"/itineraries/ai-generate", "/trips/ai-generate"})
    public String generateWithAi(@ModelAttribute("form") ItineraryForm form,
                                 BindingResult result,
                                 @RequestParam(value = "aiPrompt", required = false) String aiPrompt,
                                 @RequestParam(value = "specialRequestCodes", required = false) List<String> specialRequestCodes,
                                 Authentication auth,
                                 Model model,
                                 RedirectAttributes ra) {
        if (specialRequestCodes != null && (form.getSpecialRequestCodes() == null || form.getSpecialRequestCodes().isEmpty())) {
            form.setSpecialRequestCodes(specialRequestCodes);
        }
        Long userId = currentUserService.requireUserId(auth.getName());
        String validationError = validateAiForm(form);
        if (validationError != null) {
            model.addAttribute("errorMessage", validationError);
        } else {
            boolean hasNonTitleError = result.getFieldErrors().stream()
                    .anyMatch(fe -> !"title".equals(fe.getField()));
            if (hasNonTitleError) {
                model.addAttribute("errorMessage", result.getFieldErrors().stream()
                        .filter(fe -> !"title".equals(fe.getField()))
                        .findFirst()
                        .map(fe -> fe.getDefaultMessage())
                        .orElse("Dữ liệu nhập chưa hợp lệ."));
            } else {
                try {
                    AiInputSafetyGuard.validateItineraryInputs(form, aiPrompt);
                    SpecialRequestCatalog.validateAndNormalize(form.getSpecialRequestCodes());
                    Long tripId = aiItineraryService.generateItinerary(userId, form, aiPrompt);
                    ra.addFlashAttribute("successMessage", "✨ Đã tạo lịch trình bằng AI thành công! Bạn có thể tùy chỉnh thêm các điểm dừng bên dưới.");
                    return "redirect:/itineraries/" + tripId;
                } catch (AiRuleException | ItineraryRuleException e) {
                    model.addAttribute("errorMessage", e.getMessage());
                } catch (Exception e) {
                    org.slf4j.LoggerFactory.getLogger(AiItineraryController.class).warn("AI itinerary failed", e);
                    model.addAttribute("errorMessage", "Chưa tạo được lịch trình bằng AI lúc này. Vui lòng thử lại sau ít phút, Xu AI của bạn chưa bị trừ.");
                }
            }
        }
        model.addAttribute("aiMode", true);
        model.addAttribute("aiPrompt", aiPrompt);
        model.addAttribute("styles", TripTravelStyle.values());
        model.addAttribute("specialRequestGroups", SpecialRequestCatalog.groupedOptions());
        model.addAttribute("specialRequestConflicts", SpecialRequestCatalog.conflictRules());
        return "itinerary/new-itinerary";
    }

    private String validateAiForm(ItineraryForm form) {
        if (form.getDestination() == null || form.getDestination().isBlank()) {
            return "Vui lòng nhập điểm đến.";
        }
        // DR-08: the number of days is required, the start date is optional (fixed when the trip is published).
        int days = form.days();
        if (days < 1 || days > AiCoinPricing.MAX_AI_DAYS) {
            return "Tạo bằng AI hỗ trợ chuyến từ 1 đến " + AiCoinPricing.MAX_AI_DAYS + " ngày.";
        }
        int nights = form.nights();
        if (nights != days && nights != days - 1) {
            return "Số đêm phải bằng số ngày hoặc ít hơn một (ví dụ 3 ngày 2 đêm).";
        }
        if (form.getBudgetMinPerPerson() != null && form.getBudgetPerPerson() != null
                && form.getBudgetPerPerson().compareTo(form.getBudgetMinPerPerson()) < 0) {
            return "Ngân sách mỗi người: mức \"đến\" không được nhỏ hơn mức \"từ\".";
        }
        if (form.getPartySize() == null || form.getPartySize() < 1 || form.getPartySize() > 50) {
            return "Số người đi phải từ 1 đến 50.";
        }
        if (form.getBudget() != null && form.getBudget().signum() < 0) {
            return "Ngân sách không được âm.";
        }
        return null;
    }

    /** SCR-15 Regenerate Section – UC042: Open form to regenerate a day or session with AI. */
    @GetMapping({"/trips/{tripId}/regenerate", "/itineraries/{tripId}/regenerate"})
    public String regenerateSection(@PathVariable Long tripId,
                                    @RequestParam(required = false) Integer dayNumber,
                                    @RequestParam(required = false) RegenerateScope scope,
                                    Authentication auth,
                                    Model model,
                                    RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        ItineraryView it = itineraryService.view(tripId, userId);
        if (!it.canEdit()) {
            ra.addFlashAttribute("errorMessage", "Chỉ chủ chuyến đi mới được tạo lại lịch trình bằng AI.");
            return "redirect:/itineraries/" + tripId;
        }
        RegenerateForm form = new RegenerateForm();
        int initialDay = dayNumber != null ? dayNumber
                : (it.days() != null && !it.days().isEmpty() ? it.days().get(0).dayNumber() : 1);
        form.setDayNumber(initialDay);
        form.setScope(scope != null ? scope : RegenerateScope.ALL_DAY);

        model.addAttribute("it", it);
        model.addAttribute("tripId", tripId);
        model.addAttribute("form", form);
        model.addAttribute("scopes", RegenerateScope.values());
        return "ai/regenerate-section";
    }

    /** SCR-15 Regenerate Section – UC042: Call AI to generate preview for comparing old vs new activities. */
    @PostMapping({"/trips/{tripId}/regenerate", "/itineraries/{tripId}/regenerate"})
    public String previewRegenerate(@PathVariable Long tripId,
                                    @Valid @ModelAttribute("form") RegenerateForm form,
                                    BindingResult result,
                                    Authentication auth,
                                    Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        ItineraryView it = itineraryService.view(tripId, userId);
        model.addAttribute("it", it);
        model.addAttribute("tripId", tripId);
        model.addAttribute("scopes", RegenerateScope.values());

        if (result.hasErrors()) {
            model.addAttribute("errorMessage", result.getAllErrors().get(0).getDefaultMessage());
            return "ai/regenerate-section";
        }
        String key = userId + ":" + tripId;
        activeRegenerateThreads.put(key, Thread.currentThread());
        try {
            AiInputSafetyGuard.validateRegenerateInputs(form);
            RegeneratePreview preview = aiItineraryService.previewRegenerate(tripId, userId, form);
            model.addAttribute("preview", preview);
        } catch (java.util.concurrent.CancellationException e) {
            Thread.interrupted();
            model.addAttribute("errorMessage", "Đã hủy yêu cầu làm lại lịch trình bằng AI (0 Xu bị trừ).");
        } catch (AiRuleException | ItineraryRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
        } finally {
            activeRegenerateThreads.remove(key, Thread.currentThread());
            Thread.interrupted();
        }
        return "ai/regenerate-section";
    }

    /** DEF-60: Cancel an in-flight AI regenerate call on the server so it stops and charges 0 coins. */
    @PostMapping({"/trips/{tripId}/regenerate/cancel", "/itineraries/{tripId}/regenerate/cancel"})
    @ResponseBody
    public org.springframework.http.ResponseEntity<java.util.Map<String, Object>> cancelRegenerate(
            @PathVariable Long tripId,
            Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        String key = userId + ":" + tripId;
        Thread running = activeRegenerateThreads.remove(key);
        if (running != null) {
            running.interrupt();
        }
        return org.springframework.http.ResponseEntity.ok(java.util.Map.of(
                "cancelled", true,
                "message", "Đã hủy yêu cầu làm lại lịch trình (0 Xu bị trừ)."));
    }

    /** SCR-15 Regenerate Section – UC042: Apply the AI-regenerated preview and run UC043 feasibility check. */
    @PostMapping({"/trips/{tripId}/regenerate/apply", "/itineraries/{tripId}/regenerate/apply"})
    public String applyRegenerate(@PathVariable Long tripId,
                                  @RequestParam("dayNumber") int dayNumber,
                                  @RequestParam("scope") RegenerateScope scope,
                                  @RequestParam("planJson") String planJson,
                                  Authentication auth,
                                  RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            aiItineraryService.applyRegenerate(tripId, userId, dayNumber, scope, planJson);
            ra.addFlashAttribute("successMessage", "Đã lưu thay đổi.");
            return "redirect:/itineraries/" + tripId;
        } catch (AiRuleException | ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/trips/" + tripId + "/regenerate?dayNumber=" + dayNumber + "&scope=" + scope.name();
        }
    }

    /** UC043: Manually trigger Feasibility Check on SCR-12. */
    @PostMapping("/itineraries/{tripId}/feasibility/check")
    public String checkFeasibility(@PathVariable Long tripId,
                                   Authentication auth,
                                   RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            FeasibilityReportView report = feasibilityService.check(tripId, userId, FeasibilityTriggerType.RECHECK);
            ra.addFlashAttribute("successMessage",
                    "Đã kiểm tra tính khả thi lịch trình (Điểm khả thi: " + report.score() + "/100).");
        } catch (AiRuleException | ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/itineraries/" + tripId + "#feasibility-panel";
    }

    /** UC044: Generate AI Fix Suggestions and 3–5 nearby alternatives (GBR-19). */
    @PostMapping("/itineraries/{tripId}/feasibility/suggest")
    public String suggestFixes(@PathVariable Long tripId,
                               @RequestParam(value = "activityId", required = false) Long activityId,
                               Authentication auth,
                               RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            List<FixSuggestion> suggestions = aiItineraryService.generateFixSuggestions(tripId, userId, activityId);
            int count = suggestions != null ? suggestions.size() : 0;
            ra.addFlashAttribute("successMessage",
                    count > 0 ? "AI đã đề xuất " + count + " phương án chỉnh sửa lịch trình."
                            : "Lịch trình đã hợp lý, không cần thêm gợi ý sửa.");
        } catch (AiRuleException | ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/itineraries/" + tripId + "#feasibility-panel";
    }

    /** UC045: Apply a single AI fix suggestion and automatically re-run UC043 feasibility check. */
    @PostMapping("/itineraries/{tripId}/feasibility/fixes/{suggestionId}/apply")
    public String applyFixSuggestion(@PathVariable Long tripId,
                                     @PathVariable String suggestionId,
                                     Authentication auth,
                                     RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            aiItineraryService.applyFixSuggestion(tripId, userId, suggestionId);
            ra.addFlashAttribute("successMessage", "Đã lưu thay đổi.");
        } catch (AiRuleException | ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/itineraries/" + tripId + "#feasibility-panel";
    }

    /** UC045: Dismiss an AI fix suggestion. */
    @PostMapping("/itineraries/{tripId}/feasibility/fixes/{suggestionId}/dismiss")
    public String dismissFixSuggestion(@PathVariable Long tripId,
                                       @PathVariable String suggestionId,
                                       Authentication auth,
                                       RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            aiItineraryService.dismissFixSuggestion(tripId, userId, suggestionId);
            ra.addFlashAttribute("successMessage", "Đã bỏ qua gợi ý chỉnh sửa.");
        } catch (AiRuleException | ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/itineraries/" + tripId + "#feasibility-panel";
    }

    /** Returns candidate restaurants or hotels with comparison highlights and "Xem đặc điểm" reasons (JSON, 0 Xu). */
    @GetMapping("/itineraries/{tripId}/activities/{activityId}/place-options")
    @ResponseBody
    public List<PlaceChoiceOption> listPlaceOptions(@PathVariable Long tripId,
                                                    @PathVariable Long activityId,
                                                    Authentication auth) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            return aiItineraryService.listPlaceOptionsForActivity(tripId, activityId, userId);
        } catch (AiRuleException | ItineraryRuleException e) {
            return List.of();
        }
    }

    /** Commits the user's chosen restaurant/hotel, recalculates actual travel distances, and updates schedule times. */
    @PostMapping("/itineraries/{tripId}/activities/{activityId}/choose-place")
    public String choosePlaceForActivity(@PathVariable Long tripId,
                                         @PathVariable Long activityId,
                                         @RequestParam(value = "dayId", required = false) Long dayId,
                                         @RequestParam(value = "placeId", required = false) String placeId,
                                         @RequestParam("placeName") String placeName,
                                         @RequestParam(value = "category", defaultValue = "MEAL") String category,
                                         @RequestParam(value = "address", required = false) String address,
                                         @RequestParam(value = "latitude", required = false) Double latitude,
                                         @RequestParam(value = "longitude", required = false) Double longitude,
                                         @RequestParam(value = "estimatedGroupCost", defaultValue = "0") long estimatedGroupCost,
                                         @RequestParam(value = "highlightsText", required = false) String highlightsText,
                                         @RequestParam(value = "recommendationReason", required = false) String recommendationReason,
                                         Authentication auth,
                                         RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        String anchor = dayId != null ? "#day-" + dayId : "";
        try {
            List<String> highlights = (highlightsText == null || highlightsText.isBlank())
                    ? List.of()
                    : java.util.Arrays.stream(highlightsText.split("\\s*\\|\\|\\s*"))
                            .filter(s -> !s.isBlank())
                            .toList();
            PlaceChoiceOption option = new PlaceChoiceOption(
                    placeId, placeName, category, null, address, latitude, longitude,
                    null, null, estimatedGroupCost, null, null, null,
                    highlights, recommendationReason, null);
            aiItineraryService.choosePlaceForActivity(tripId, activityId, userId, option);
            ra.addFlashAttribute("successMessage", "LODGING".equalsIgnoreCase(category)
                    ? "✓ Đã chốt chỗ nghỉ \"" + placeName + "\" cho các đêm của chuyến (trừ thẻ chỗ nghỉ đã khóa)"
                            + " và cập nhật lại khung giờ lịch trình."
                    : "✓ Đã chốt \"" + placeName + "\", tính toán lại khoảng cách di chuyển thực tế và cập nhật khung giờ lịch trình.");
        } catch (AiRuleException | ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/itineraries/" + tripId + anchor;
    }

    /** The owner reports that an offered restaurant / hotel has closed: it is never offered again. */
    @PostMapping("/itineraries/{tripId}/activities/{activityId}/place-options/closed")
    public String reportClosedPlace(@PathVariable Long tripId,
                                    @PathVariable Long activityId,
                                    @RequestParam(value = "dayId", required = false) Long dayId,
                                    @RequestParam("placeId") String placeId,
                                    Authentication auth,
                                    RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            String name = aiItineraryService.reportClosedPlace(tripId, activityId, userId, placeId);
            ra.addFlashAttribute("successMessage",
                    "Đã ghi nhận \"" + name + "\" đã đóng cửa. Nơi này sẽ không được gợi ý lại.");
        } catch (AiRuleException | ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/itineraries/" + tripId + (dayId != null ? "#day-" + dayId : "");
    }

    /** "Bỏ chọn" on a meal / overnight card: back to the generic card with its estimated price range. */
    @PostMapping("/itineraries/{tripId}/activities/{activityId}/clear-place")
    public String clearPlaceForActivity(@PathVariable Long tripId,
                                        @PathVariable Long activityId,
                                        @RequestParam(value = "dayId", required = false) Long dayId,
                                        Authentication auth,
                                        RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            aiItineraryService.clearPlaceForActivity(tripId, activityId, userId);
            ra.addFlashAttribute("successMessage", "Đã bỏ chọn, thẻ trở về dạng ghi chung với giá dự kiến.");
        } catch (AiRuleException | ItineraryRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/itineraries/" + tripId + (dayId != null ? "#day-" + dayId : "");
    }

    @ExceptionHandler(NoSuchElementException.class)
    public String notFound(RedirectAttributes ra) {
        ra.addFlashAttribute("errorMessage", "Không tìm thấy lịch trình hoặc hoạt động.");
        return "redirect:/itineraries";
    }
}
