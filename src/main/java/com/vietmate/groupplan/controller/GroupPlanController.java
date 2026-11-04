package com.vietmate.groupplan.controller;

import com.vietmate.common.exception.BusinessException;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.groupplan.dto.ApproveSuggestionForm;
import com.vietmate.groupplan.dto.CreateSuggestionForm;
import com.vietmate.groupplan.dto.SuggestionPageViewDto;
import com.vietmate.groupplan.service.ActivitySuggestionService;
import com.vietmate.member.service.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Pages of the groupplan module (SCR-27, SCR-28, SCR-29). Keeper: Long.
 * SCR-27 implements Activity Suggestions (UC070, UC112, UC113; DR-30, DR-31, GBR-02).
 */
@Controller
public class GroupPlanController {

    private final ActivitySuggestionService suggestionService;
    private final CurrentUserService currentUserService;
    private final MessageSource messageSource;

    public GroupPlanController(ActivitySuggestionService suggestionService,
                               CurrentUserService currentUserService,
                               MessageSource messageSource) {
        this.suggestionService = suggestionService;
        this.currentUserService = currentUserService;
        this.messageSource = messageSource;
    }

    /** Shortcut route linked from SCR-26 Group Chat tab bar. */
    @GetMapping("/trips/{tripId}/suggestions")
    public String redirectToSuggestions(@PathVariable Long tripId) {
        return "redirect:/trips/" + tripId + "/group/suggestions";
    }

    /** SCR-27 Activity Suggestions – UC070, UC112, UC113. */
    @GetMapping("/trips/{tripId}/group/suggestions")
    public String activitySuggestions(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = requireUserId(auth);
        if (!model.containsAttribute("createForm")) {
            model.addAttribute("createForm", new CreateSuggestionForm());
        }
        if (!model.containsAttribute("approveForm")) {
            model.addAttribute("approveForm", new ApproveSuggestionForm());
        }
        return renderSuggestionsPage(tripId, userId, model);
    }

    /** UC070 Suggest Trip Activity (ACTIVE trip members). */
    @PostMapping("/trips/{tripId}/group/suggestions")
    public String createSuggestion(@PathVariable Long tripId,
                                   @Valid @ModelAttribute("createForm") CreateSuggestionForm createForm,
                                   BindingResult bindingResult,
                                   Authentication auth,
                                   Model model,
                                   RedirectAttributes redirectAttributes) {
        Long userId = requireUserId(auth);
        if (bindingResult.hasErrors()) {
            model.addAttribute("approveForm", new ApproveSuggestionForm());
            model.addAttribute("openCreateModal", true);
            return renderSuggestionsPage(tripId, userId, model);
        }

        try {
            suggestionService.createSuggestion(tripId, userId, createForm);
            redirectAttributes.addFlashAttribute("successMessage", msg("groupplan.suggestions.flash.created"));
            return "redirect:/trips/" + tripId + "/group/suggestions";
        } catch (BusinessException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("approveForm", new ApproveSuggestionForm());
            model.addAttribute("openCreateModal", true);
            return renderSuggestionsPage(tripId, userId, model);
        }
    }

    /** UC112 Approve Activity Suggestion and add to itinerary (Trip Owner only – GBR-02, DR-31). */
    @PostMapping("/trips/{tripId}/group/suggestions/{suggestionId}/approve")
    public String approveSuggestion(@PathVariable Long tripId,
                                    @PathVariable Long suggestionId,
                                    @Valid @ModelAttribute("approveForm") ApproveSuggestionForm approveForm,
                                    BindingResult bindingResult,
                                    Authentication auth,
                                    RedirectAttributes redirectAttributes) {
        Long userId = requireUserId(auth);
        if (bindingResult.hasErrors() && bindingResult.getFieldError() != null) {
            redirectAttributes.addFlashAttribute("errorMessage", bindingResult.getFieldError().getDefaultMessage());
            return "redirect:/trips/" + tripId + "/group/suggestions";
        }

        try {
            suggestionService.approveSuggestion(tripId, suggestionId, userId, approveForm);
            redirectAttributes.addFlashAttribute("successMessage", msg("groupplan.suggestions.flash.approved"));
        } catch (BusinessException | NotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/trips/" + tripId + "/group/suggestions";
    }

    /** UC113 Reject Activity Suggestion (Trip Owner only – GBR-02, DR-31). */
    @PostMapping("/trips/{tripId}/group/suggestions/{suggestionId}/reject")
    public String rejectSuggestion(@PathVariable Long tripId,
                                   @PathVariable Long suggestionId,
                                   Authentication auth,
                                   RedirectAttributes redirectAttributes) {
        Long userId = requireUserId(auth);
        try {
            suggestionService.rejectSuggestion(tripId, suggestionId, userId);
            redirectAttributes.addFlashAttribute("successMessage", msg("groupplan.suggestions.flash.rejected"));
        } catch (BusinessException | NotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/trips/" + tripId + "/group/suggestions";
    }

    /** SCR-28 Polls & New-Owner Vote – UC55 (UC38 by the member module). */
    @GetMapping("/trips/{tripId}/group/polls")
    public String polls(@PathVariable Long tripId) {
        return "groupplan/polls";
    }

    /** SCR-29 Checklist & Notes – UC56, UC57. */
    @GetMapping("/trips/{tripId}/group/checklist")
    public String checklistNotes(@PathVariable Long tripId) {
        return "groupplan/checklist-notes";
    }

    private String renderSuggestionsPage(Long tripId, Long userId, Model model) {
        SuggestionPageViewDto page = suggestionService.getSuggestionsPage(tripId, userId);
        model.addAttribute("tripId", tripId);
        model.addAttribute("page", page);
        return "groupplan/activity-suggestions";
    }

    private Long requireUserId(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new AccessDeniedException("Authentication required");
        }
        return currentUserService.requireUserId(auth.getName());
    }

    private String msg(String key, Object... args) {
        return messageSource.getMessage(key, args, LocaleContextHolder.getLocale());
    }
}
