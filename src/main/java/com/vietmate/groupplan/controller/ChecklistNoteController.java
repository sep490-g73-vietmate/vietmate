package com.vietmate.groupplan.controller;

import com.vietmate.groupplan.dto.GroupBoardViews;
import com.vietmate.groupplan.dto.NoteForm;
import com.vietmate.groupplan.service.ChecklistService;
import com.vietmate.groupplan.service.GroupNoteService;
import com.vietmate.groupplan.service.GroupPlanRuleException;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * SCR-29 Checklist & Notes: group notes (UC077 – UC080) and packing checklist (UC091 – UC096).
 * Owner: Tỉnh, module keeper: Long. Rules and permissions are checked in the services.
 */
@Controller
public class ChecklistNoteController {

    private final GroupNoteService noteService;
    private final ChecklistService checklistService;
    private final ItineraryService itineraryService;
    private final CurrentUserService currentUserService;

    public ChecklistNoteController(GroupNoteService noteService, ChecklistService checklistService,
                                   ItineraryService itineraryService, CurrentUserService currentUserService) {
        this.noteService = noteService;
        this.checklistService = checklistService;
        this.itineraryService = itineraryService;
        this.currentUserService = currentUserService;
    }

    /** Shortcut linked from the SCR-26 Group Chat tab bar. */
    @GetMapping("/trips/{tripId}/checklist")
    public String shortcut(@PathVariable Long tripId) {
        return redirect(tripId);
    }

    /** UC077 View notes and UC091 View checklist. */
    @GetMapping("/trips/{tripId}/group/checklist")
    public String page(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = userId(auth);
        return render(tripId, userId, model);
    }

    // ------------------------------------------------------------------ notes

    /** UC078 Add note. */
    @PostMapping("/trips/{tripId}/group/notes")
    public String createNote(@PathVariable Long tripId, @ModelAttribute("noteForm") NoteForm form,
                             Authentication auth, Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        try {
            noteService.create(tripId, userId, form);
            ra.addFlashAttribute("successMessage", "Đã thêm ghi chú.");
            return redirect(tripId) + "#notes";
        } catch (GroupPlanRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            model.addAttribute("openNoteForm", true);
            return render(tripId, userId, model);
        }
    }

    /** UC079 Edit note: the form. */
    @GetMapping("/trips/{tripId}/group/notes/{noteId}/edit")
    public String editNoteForm(@PathVariable Long tripId, @PathVariable Long noteId, Authentication auth,
                               Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        try {
            model.addAttribute("editNoteForm", noteService.editForm(tripId, noteId, userId));
            model.addAttribute("editNoteId", noteId);
        } catch (GroupPlanRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return redirect(tripId);
        }
        return render(tripId, userId, model);
    }

    @PostMapping("/trips/{tripId}/group/notes/{noteId}/edit")
    public String updateNote(@PathVariable Long tripId, @PathVariable Long noteId,
                             @ModelAttribute("editNoteForm") NoteForm form, Authentication auth,
                             Model model, RedirectAttributes ra) {
        Long userId = userId(auth);
        try {
            noteService.update(tripId, noteId, userId, form);
            ra.addFlashAttribute("successMessage", "Đã lưu ghi chú.");
            return redirect(tripId) + "#notes";
        } catch (GroupPlanRuleException e) {
            model.addAttribute("errorMessage", e.getMessage());
            model.addAttribute("editNoteId", noteId);
            return render(tripId, userId, model);
        }
    }

    /** UC080 Delete note (MSG09 asked on the page). */
    @PostMapping("/trips/{tripId}/group/notes/{noteId}/delete")
    public String deleteNote(@PathVariable Long tripId, @PathVariable Long noteId, Authentication auth, RedirectAttributes ra) {
        Long userId = userId(auth);
        return run(tripId, "#notes", ra, "Đã xóa ghi chú.", () -> noteService.delete(tripId, noteId, userId));
    }

    // ------------------------------------------------------------------ checklist

    /** UC092 Add item. */
    @PostMapping("/trips/{tripId}/group/checklist")
    public String addItem(@PathVariable Long tripId, @RequestParam(required = false) String name,
                          Authentication auth, RedirectAttributes ra) {
        Long userId = userId(auth);
        return run(tripId, "#checklist", ra, "Đã thêm mục vào checklist.", () -> checklistService.add(tripId, userId, name));
    }

    /** UC093 Edit item. */
    @PostMapping("/trips/{tripId}/group/checklist/{itemId}/rename")
    public String renameItem(@PathVariable Long tripId, @PathVariable Long itemId, @RequestParam(required = false) String name,
                             Authentication auth, RedirectAttributes ra) {
        Long userId = userId(auth);
        return run(tripId, "#checklist", ra, "Đã đổi tên mục.", () -> checklistService.rename(tripId, itemId, userId, name));
    }

    /** UC094: a member takes an item nobody has taken ("Nhận"). */
    @PostMapping("/trips/{tripId}/group/checklist/{itemId}/claim")
    public String claimItem(@PathVariable Long tripId, @PathVariable Long itemId, Authentication auth, RedirectAttributes ra) {
        Long userId = userId(auth);
        return run(tripId, "#checklist", ra, "Bạn đã nhận mang mục này.", () -> checklistService.claim(tripId, itemId, userId));
    }

    /** UC094: the member in charge gives the item back ("Bỏ nhận"). */
    @PostMapping("/trips/{tripId}/group/checklist/{itemId}/release")
    public String releaseItem(@PathVariable Long tripId, @PathVariable Long itemId, Authentication auth, RedirectAttributes ra) {
        Long userId = userId(auth);
        return run(tripId, "#checklist", ra, "Đã bỏ nhận mục này.", () -> checklistService.release(tripId, itemId, userId));
    }

    /** UC094: the Trip Owner names a member for an item nobody has taken. */
    @PostMapping("/trips/{tripId}/group/checklist/{itemId}/assign")
    public String assignItem(@PathVariable Long tripId, @PathVariable Long itemId,
                             @RequestParam(required = false) Long assigneeId, Authentication auth, RedirectAttributes ra) {
        Long userId = userId(auth);
        String done = "Đã giao người phụ trách.";
        return run(tripId, "#checklist", ra, done, () -> checklistService.assign(tripId, itemId, userId, assigneeId));
    }

    /** UC095 Mark done / not done. */
    @PostMapping("/trips/{tripId}/group/checklist/{itemId}/toggle")
    public String toggleItem(@PathVariable Long tripId, @PathVariable Long itemId, Authentication auth, RedirectAttributes ra) {
        Long userId = userId(auth);
        return run(tripId, "#checklist", ra, null, () -> checklistService.toggleDone(tripId, itemId, userId));
    }

    /** UC096 Delete item (MSG09 asked on the page). */
    @PostMapping("/trips/{tripId}/group/checklist/{itemId}/delete")
    public String deleteItem(@PathVariable Long tripId, @PathVariable Long itemId, Authentication auth, RedirectAttributes ra) {
        Long userId = userId(auth);
        return run(tripId, "#checklist", ra, "Đã xóa mục.", () -> checklistService.delete(tripId, itemId, userId));
    }

    // ------------------------------------------------------------------ helpers

    private String render(Long tripId, Long userId, Model model) {
        GroupBoardViews.Checklist checklist = checklistService.checklist(tripId, userId);   // checks ACTIVE member first
        TripBrief trip = itineraryService.brief(tripId);
        model.addAttribute("board", new GroupBoardViews.Page(tripId, trip.title(), userId,
                noteService.list(tripId, userId), checklist, checklistService.members(tripId, userId)));
        model.addAttribute("tripId", tripId);
        if (!model.containsAttribute("noteForm")) {
            model.addAttribute("noteForm", new NoteForm());
        }
        return "groupplan/checklist-notes";
    }

    private Long userId(Authentication auth) {
        return currentUserService.requireUserId(auth.getName());
    }

    private static String redirect(Long tripId) {
        return "redirect:/trips/" + tripId + "/group/checklist";
    }

    private static String run(Long tripId, String anchor, RedirectAttributes ra, String success, Runnable action) {
        try {
            action.run();
            if (success != null) {
                ra.addFlashAttribute("successMessage", success);
            }
        } catch (GroupPlanRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return redirect(tripId) + anchor;
    }
}
