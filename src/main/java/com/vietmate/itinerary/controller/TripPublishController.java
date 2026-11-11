package com.vietmate.itinerary.controller;

import com.vietmate.itinerary.dto.PublishForm;
import com.vietmate.itinerary.entity.TripTravelStyle;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.itinerary.service.TripPublishService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.NoSuchElementException;

/**
 * SCR-19 Publish Itinerary (UC046, UC047), print page for PDF (UC048), view-only link (UC049), copy (UC050). Owner: Bắc.
 * UC048 uses the browser's Save as PDF on a print page, so no PDF library is added to the pom.
 */
@Controller
public class TripPublishController {

    private final TripPublishService publishService;
    private final ItineraryService itineraryService;
    private final CurrentUserService currentUserService;

    public TripPublishController(TripPublishService publishService, ItineraryService itineraryService,
                                 CurrentUserService currentUserService) {
        this.publishService = publishService;
        this.itineraryService = itineraryService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/trips/{tripId}/publish")
    public String publishPage(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("form", publishService.form(tripId, userId));
        return page(tripId, userId, model);
    }

    @PostMapping("/trips/{tripId}/publish")
    public String publish(@PathVariable Long tripId, @Valid @ModelAttribute("form") PublishForm form, BindingResult result,
                          Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!result.hasErrors()) {
            try {
                publishService.publish(tripId, userId, form);
                ra.addFlashAttribute("successMessage", "Chuyến đi đã được công khai.");
                return "redirect:/itineraries/" + tripId;
            } catch (ItineraryRuleException e) {
                model.addAttribute("errorMessage", e.getMessage());
            }
        }
        return page(tripId, userId, model);
    }

    @PostMapping("/trips/{tripId}/unpublish")
    public String unpublish(@PathVariable Long tripId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        publishService.unpublish(tripId, userId);
        ra.addFlashAttribute("successMessage", "Đã gỡ công khai chuyến đi.");
        return "redirect:/itineraries/" + tripId;
    }

    @GetMapping("/itineraries/{id}/print")
    public String print(@PathVariable Long id, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("it", itineraryService.view(id, userId));
        model.addAttribute("printable", true);
        return "itinerary/itinerary-shared";
    }

    @PostMapping("/itineraries/{id}/share")
    public String share(@PathVariable Long id, Authentication auth, HttpServletRequest request, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        String token = publishService.createShareLink(id, userId);
        ra.addFlashAttribute("shareLink", ServletUriComponentsBuilder.fromContextPath(request).build().toUriString()
                + "/shared-itineraries/" + token);
        return "redirect:/itineraries/" + id;
    }

    /** UC049: anyone with the link can read the itinerary. */
    @GetMapping("/shared-itineraries/{token}")
    public String shared(@PathVariable String token, Model model) {
        model.addAttribute("it", publishService.viewShared(token));
        model.addAttribute("printable", false);
        return "itinerary/itinerary-shared";
    }

    @PostMapping("/itineraries/{id}/copy")
    public String copy(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        Long copyId = publishService.copy(id, userId);
        ra.addFlashAttribute("successMessage", "Đã sao chép vào lịch trình của bạn. Hãy kiểm tra lại ngày đi.");
        return "redirect:/itineraries/" + copyId;
    }

    @ExceptionHandler(NoSuchElementException.class)
    public String notFound(RedirectAttributes ra) {
        ra.addFlashAttribute("errorMessage", "Không tìm thấy lịch trình hoặc liên kết đã hết hiệu lực.");
        return "redirect:/";
    }

    private String page(Long tripId, Long userId, Model model) {
        model.addAttribute("trip", itineraryService.brief(tripId));
        model.addAttribute("verified", currentUserService.brief(userId).verified());
        model.addAttribute("styles", TripTravelStyle.values());
        return "itinerary/publish-trip";
    }
}
