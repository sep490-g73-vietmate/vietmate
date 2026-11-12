package com.vietmate.groupplan.controller;

import com.vietmate.groupplan.dto.PollForm;
import com.vietmate.groupplan.service.PollRuleException;
import com.vietmate.groupplan.service.PollService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * SCR-28 tab "Bình chọn" (UC071 – UC076). Owner: Tỉnh, module keeper: Long.
 * Every rule and permission is checked in {@link PollService}; this class only turns its answers into pages.
 */
@Controller
public class PollController {

    private final PollService pollService;
    private final CurrentUserService currentUserService;

    public PollController(PollService pollService, CurrentUserService currentUserService) {
        this.pollService = pollService;
        this.currentUserService = currentUserService;
    }

    /** Shortcut linked from the SCR-26 Group Chat tab bar. */
    @GetMapping("/trips/{tripId}/polls")
    public String shortcut(@PathVariable Long tripId) {
        return redirect(tripId);
    }

    /** UC071 View polls. */
    @GetMapping("/trips/{tripId}/group/polls")
    public String polls(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new PollForm());
        }
        return page(tripId, userId, model);
    }

    /** UC072 Create poll. */
    @PostMapping("/trips/{tripId}/group/polls")
    public String create(@PathVariable Long tripId, @ModelAttribute("form") PollForm form,
                         Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            pollService.create(tripId, userId, form);
            ra.addFlashAttribute("successMessage", "Đã tạo bình chọn và báo cho các thành viên.");
            return redirect(tripId);
        } catch (PollRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            model.addAttribute("openForm", true);
            padOptions(form);
            return page(tripId, userId, model);
        }
    }

    /** UC073 Edit poll: the form, only while nobody has voted. */
    @GetMapping("/trips/{tripId}/group/polls/{pollId}/edit")
    public String editForm(@PathVariable Long tripId, @PathVariable Long pollId, Authentication auth,
                           Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            PollForm form = pollService.editForm(tripId, pollId, userId);
            padOptions(form);
            model.addAttribute("editForm", form);
            model.addAttribute("editPollId", pollId);
        } catch (PollRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return redirect(tripId);
        }
        model.addAttribute("form", new PollForm());
        return page(tripId, userId, model);
    }

    @PostMapping("/trips/{tripId}/group/polls/{pollId}/edit")
    public String update(@PathVariable Long tripId, @PathVariable Long pollId, @ModelAttribute("editForm") PollForm form,
                         Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            pollService.update(tripId, pollId, userId, form);
            ra.addFlashAttribute("successMessage", "Đã lưu bình chọn.");
            return redirect(tripId);
        } catch (PollRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            model.addAttribute("editPollId", pollId);
            model.addAttribute("form", new PollForm());
            padOptions(form);
            return page(tripId, userId, model);
        }
    }

    /** UC074 Close poll. */
    @PostMapping("/trips/{tripId}/group/polls/{pollId}/close")
    public String close(@PathVariable Long tripId, @PathVariable Long pollId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Đã đóng bình chọn.", () -> pollService.close(tripId, pollId, userId));
    }

    /** UC075 Delete poll (the page asks MSG09 first). */
    @PostMapping("/trips/{tripId}/group/polls/{pollId}/delete")
    public String delete(@PathVariable Long tripId, @PathVariable Long pollId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Đã xóa bình chọn.", () -> pollService.delete(tripId, pollId, userId));
    }

    /** UC076 Vote; voting again changes the choice. */
    @PostMapping("/trips/{tripId}/group/polls/{pollId}/vote")
    public String vote(@PathVariable Long tripId, @PathVariable Long pollId,
                       @RequestParam(required = false) Long optionId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(tripId, ra, "Đã ghi nhận phiếu của bạn.", () -> pollService.vote(tripId, pollId, optionId, userId));
    }

    private String page(Long tripId, Long userId, Model model) {
        model.addAttribute("polls", pollService.page(tripId, userId));
        model.addAttribute("tripId", tripId);
        return "groupplan/polls";
    }

    /** The form always shows at least two option rows, plus one empty row to add a choice. */
    private static void padOptions(PollForm form) {
        if (form.getOptions() == null) {
            form.setOptions(new java.util.ArrayList<>());
        }
        while (form.getOptions().size() < 2) {
            form.getOptions().add("");
        }
    }

    private static String redirect(Long tripId) {
        return "redirect:/trips/" + tripId + "/group/polls";
    }

    private static String run(Long tripId, RedirectAttributes ra, String success, Runnable action) {
        try {
            action.run();
            ra.addFlashAttribute("successMessage", success);
        } catch (PollRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return redirect(tripId);
    }
}
