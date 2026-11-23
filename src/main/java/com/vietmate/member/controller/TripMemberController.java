package com.vietmate.member.controller;

import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.InvitationService;
import com.vietmate.member.service.MemberRuleException;
import com.vietmate.member.service.OwnerElectionService;
import com.vietmate.member.service.TripMemberService;
import com.vietmate.member.service.TripPermissionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.NoSuchElementException;
import java.util.function.Supplier;

/** SCR-17 Members & Invitations (UC063, UC104 – UC107), SCR-18 Accept / Decline Invitation (UC020 – UC022). Owner: Bắc. */
@Controller
public class TripMemberController {

    private final TripMemberService memberService;
    private final InvitationService invitationService;
    private final TripPermissionService permissionService;
    private final ItineraryService itineraryService;
    private final CurrentUserService currentUserService;
    private final OwnerElectionService electionService;

    public TripMemberController(TripMemberService memberService, InvitationService invitationService,
                                TripPermissionService permissionService, ItineraryService itineraryService,
                                CurrentUserService currentUserService, OwnerElectionService electionService) {
        this.electionService = electionService;
        this.memberService = memberService;
        this.invitationService = invitationService;
        this.permissionService = permissionService;
        this.itineraryService = itineraryService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/trips/{tripId}/members")
    public String members(@PathVariable Long tripId, Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        boolean owner = permissionService.isOwner(tripId, userId);
        model.addAttribute("members", memberService.list(tripId, userId));
        model.addAttribute("trip", itineraryService.brief(tripId));
        model.addAttribute("isOwner", owner);
        if (owner) {
            model.addAttribute("invitations", invitationService.pendingOfTrip(tripId, userId));
            model.addAttribute("suggestions", memberService.pendingSuggestions(tripId, userId));
        }
        model.addAttribute("election", electionService.current(tripId, userId).orElse(null));
        model.addAttribute("currentUserId", userId);
        return "member/members";
    }

    /** UC064: a member suggests a new member (GBR-18). */
    @PostMapping("/trips/{tripId}/member-suggestions")
    public String suggest(@PathVariable Long tripId, @RequestParam String target, @RequestParam(required = false) String message,
                          Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/trips/" + tripId + "/members", "Đã gửi đề xuất cho chủ chuyến.", () -> {
            memberService.suggest(tripId, userId, target, message);
            return null;
        });
    }

    @PostMapping("/trips/{tripId}/member-suggestions/{suggestionId}/approve")
    public String approveSuggestion(@PathVariable Long tripId, @PathVariable Long suggestionId, Authentication auth,
                                    HttpServletRequest request, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        String baseUrl = baseUrl(request);
        return run(ra, "/trips/" + tripId + "/members", "Đã gửi lời mời cho người được đề xuất.", () -> {
            memberService.approveSuggestion(tripId, suggestionId, userId, baseUrl);
            return null;
        });
    }

    @PostMapping("/trips/{tripId}/member-suggestions/{suggestionId}/reject")
    public String rejectSuggestion(@PathVariable Long tripId, @PathVariable Long suggestionId, Authentication auth,
                                   RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/trips/" + tripId + "/members", "Đã từ chối đề xuất.", () -> {
            memberService.rejectSuggestion(tripId, suggestionId, userId);
            return null;
        });
    }

    /** UC065: leave the trip; for the Trip Owner this opens the new-owner vote (BR-11). */
    @PostMapping("/trips/{tripId}/leave")
    public String leave(@PathVariable Long tripId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            if (memberService.leave(tripId, userId)) {
                ra.addFlashAttribute("successMessage", "Bạn đã rời chuyến đi.");
                return "redirect:/itineraries";
            }
            ra.addFlashAttribute("successMessage",
                    "Đã mở cuộc bầu chủ chuyến mới trong 48 giờ. Bạn rời chuyến khi nhóm có chủ chuyến mới.");
        } catch (MemberRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/trips/" + tripId + "/members";
    }

    /** The Trip Owner stays: the open new-owner vote is cancelled. */
    @PostMapping("/trips/{tripId}/owner-election/cancel")
    public String cancelElection(@PathVariable Long tripId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/trips/" + tripId + "/members", "Đã hủy cuộc bầu, bạn vẫn là chủ chuyến.", () -> {
            electionService.cancel(tripId, userId);
            return null;
        });
    }

    /** UC066: vote for the next Trip Owner (BR-11). */
    @PostMapping("/trips/{tripId}/owner-election/votes")
    public String voteOwner(@PathVariable Long tripId, @RequestParam Long candidateId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/trips/" + tripId + "/members", "Đã ghi nhận phiếu bầu của bạn.", () -> {
            electionService.vote(tripId, userId, candidateId);
            return null;
        });
    }

    /** BR-11: on a tie the former owner picks the new owner within 24 hours. */
    @PostMapping("/trips/{tripId}/owner-election/pick")
    public String pickOwner(@PathVariable Long tripId, @RequestParam Long candidateId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            electionService.pickOnTie(tripId, userId, candidateId);
            ra.addFlashAttribute("successMessage", "Đã chọn chủ chuyến mới, bạn đã rời chuyến.");
            return "redirect:/itineraries";
        } catch (MemberRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/trips/" + tripId + "/members";
        }
    }

    /** UC111: the Trip Owner removes a member. */
    @PostMapping("/trips/{tripId}/members/{memberId}/remove")
    public String remove(@PathVariable Long tripId, @PathVariable Long memberId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/trips/" + tripId + "/members", "Đã xóa thành viên khỏi chuyến.", () -> {
            memberService.remove(tripId, memberId, userId);
            return null;
        });
    }

    @PostMapping("/trips/{tripId}/invitations")
    public String invite(@PathVariable Long tripId, @RequestParam String target, @RequestParam(required = false) String message,
                         Authentication auth, HttpServletRequest request, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        String baseUrl = baseUrl(request);
        return run(ra, "/trips/" + tripId + "/members", "Đã gửi lời mời.", () -> {
            invitationService.invite(tripId, userId, target, message, baseUrl);
            return null;
        });
    }

    @PostMapping("/trips/{tripId}/invitation-links")
    public String createLink(@PathVariable Long tripId, Authentication auth, HttpServletRequest request, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        try {
            ra.addFlashAttribute("joinLink", baseUrl(request) + "/invitations/" + invitationService.createLink(tripId, userId));
        } catch (MemberRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/trips/" + tripId + "/members";
    }

    @PostMapping("/trips/{tripId}/invitations/{invitationId}/withdraw")
    public String withdraw(@PathVariable Long tripId, @PathVariable Long invitationId, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/trips/" + tripId + "/members", "Đã hủy lời mời.", () -> {
            invitationService.withdraw(tripId, invitationId, userId);
            return null;
        });
    }

    /** The invitations addressed to the signed-in user. */
    @GetMapping("/invitations")
    public String myInvitations(Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth.getName());
        model.addAttribute("invitations", invitationService.pendingForUser(userId));
        return "member/my-invitations";
    }

    @PostMapping("/invitations/{id:\\d+}/accept")
    public String accept(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return joined(ra, "/invitations", () -> invitationService.accept(id, userId));
    }

    @PostMapping("/invitations/{id:\\d+}/decline")
    public String decline(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/invitations", "Đã từ chối lời mời.", () -> {
            invitationService.decline(id, userId);
            return null;
        });
    }

    /** UC022: opening an email invitation or a join link; signing in first is handled by Spring Security. */
    @GetMapping("/invitations/{token}")
    public String respondInvitation(@PathVariable String token, Model model) {
        model.addAttribute("token", token);
        model.addAttribute("inv", invitationService.viewByToken(token));
        return "member/respond-invitation";
    }

    @PostMapping("/invitations/tokens/{token}/accept")
    public String acceptByToken(@PathVariable String token, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return joined(ra, "/invitations/" + token, () -> invitationService.acceptByToken(token, userId));
    }

    @PostMapping("/invitations/tokens/{token}/decline")
    public String declineByToken(@PathVariable String token, Authentication auth, RedirectAttributes ra) {
        Long userId = currentUserService.requireUserId(auth.getName());
        return run(ra, "/dashboard", "Đã từ chối lời mời.", () -> {
            invitationService.declineByToken(token, userId);
            return null;
        });
    }

    @ExceptionHandler(NoSuchElementException.class)
    public String notFound(RedirectAttributes ra) {
        ra.addFlashAttribute("errorMessage", "Không tìm thấy lời mời hoặc chuyến đi.");
        return "redirect:/invitations";
    }

    private static String baseUrl(HttpServletRequest request) {
        return ServletUriComponentsBuilder.fromContextPath(request).build().toUriString();
    }

    private String joined(RedirectAttributes ra, String onError, Supplier<Long> action) {
        try {
            Long tripId = action.get();
            ra.addFlashAttribute("successMessage", "Bạn đã tham gia chuyến đi.");
            return "redirect:/itineraries/" + tripId;
        } catch (MemberRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:" + onError;
        }
    }

    private String run(RedirectAttributes ra, String target, String success, Supplier<Void> action) {
        try {
            action.get();
            ra.addFlashAttribute("successMessage", success);
        } catch (MemberRuleException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:" + target;
    }
}
