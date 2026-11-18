package com.vietmate.member.controller;

import com.vietmate.itinerary.dto.PublishForm;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.itinerary.service.TripPublishService;
import com.vietmate.member.dto.InvitationView;
import com.vietmate.member.dto.MemberView;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.InvitationStatus;
import com.vietmate.member.entity.InvitationType;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.InvitationService;
import com.vietmate.member.service.MemberRuleException;
import com.vietmate.member.service.TripMemberService;
import com.vietmate.member.service.TripPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** SCR-17, SCR-18, SCR-19 render from the services (UC046, UC063, UC020 – UC022, UC104 – UC107). */
@SpringBootTest
@AutoConfigureMockMvc
class TripMemberPagesTest {

    private static final String EMAIL = "an@vietmate.vn";

    @Autowired MockMvc mockMvc;
    @MockitoBean CurrentUserService currentUserService;
    @MockitoBean TripMemberService memberService;
    @MockitoBean com.vietmate.member.service.OwnerElectionService electionService;
    @MockitoBean InvitationService invitationService;
    @MockitoBean TripPermissionService permissionService;
    @MockitoBean ItineraryService itineraryService;
    @MockitoBean TripPublishService publishService;

    private final LocalDate start = LocalDate.of(2026, 12, 1);

    @BeforeEach
    void setUp() {
        when(currentUserService.requireUserId(EMAIL)).thenReturn(1L);
        when(currentUserService.brief(1L)).thenReturn(new UserBrief(1L, "an", "An", EMAIL, null, true));
        when(itineraryService.brief(10L)).thenReturn(new TripBrief(10L, 1L, "Đà Lạt cuối tuần", "Đà Lạt", start, start.plusDays(1),
                TripStatus.UPCOMING, false, 4));
        when(memberService.list(10L, 1L)).thenReturn(List.of(new MemberView(1L, "An Nguyễn", "an", null, TripRole.OWNER,
                LocalDateTime.of(2026, 11, 1, 8, 0), 4.5)));
    }

    private InvitationView invitation() {
        return new InvitationView(5L, 10L, "Đà Lạt cuối tuần", "Đà Lạt", start, start.plusDays(1), "An Nguyễn",
                InvitationType.LINK, "Liên kết tham gia", "Đi cùng nhé", LocalDateTime.of(2026, 11, 9, 8, 0),
                InvitationStatus.PENDING, true);
    }

    @Test
    void ownerSeesMembersAndTheInviteForm() throws Exception {
        when(permissionService.isOwner(10L, 1L)).thenReturn(true);
        when(invitationService.pendingOfTrip(10L, 1L)).thenReturn(List.of(invitation()));

        mockMvc.perform(get("/trips/10/members").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("An Nguyễn")))
                .andExpect(content().string(containsString("Mời thành viên")))
                .andExpect(content().string(containsString("Liên kết tham gia")));
    }

    @Test
    void memberDoesNotSeeTheInviteForm() throws Exception {
        when(permissionService.isOwner(10L, 1L)).thenReturn(false);

        mockMvc.perform(get("/trips/10/members").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Mời thành viên"))));
    }

    @Test
    void aBrokenRuleReturnsToTheMembersPage() throws Exception {
        doThrow(new MemberRuleException("Không tìm thấy tên tài khoản này."))
                .when(invitationService).invite(eq(10L), eq(1L), eq("ai"), any(), any());

        mockMvc.perform(post("/trips/10/invitations").with(user(EMAIL)).with(csrf()).param("target", "ai"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/10/members"))
                .andExpect(flash().attribute("errorMessage", "Không tìm thấy tên tài khoản này."));
    }

    @Test
    void myInvitationsAndTheLinkPageRender() throws Exception {
        when(invitationService.pendingForUser(1L)).thenReturn(List.of(invitation()));
        when(invitationService.viewByToken("abc")).thenReturn(invitation());

        mockMvc.perform(get("/invitations").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Chấp nhận")));
        mockMvc.perform(get("/invitations/abc").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Tham gia chuyến đi")));
    }

    @Test
    void acceptOpensTheTrip() throws Exception {
        when(invitationService.accept(5L, 1L)).thenReturn(10L);

        mockMvc.perform(post("/invitations/5/accept").with(user(EMAIL)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/itineraries/10"));
    }

    @Test
    void publishPageWarnsAnUnverifiedAccount() throws Exception {
        when(currentUserService.brief(1L)).thenReturn(new UserBrief(1L, "an", "An", EMAIL, null, false));
        when(publishService.form(10L, 1L)).thenReturn(new PublishForm());

        mockMvc.perform(get("/trips/10/publish").with(user(EMAIL)))
                .andExpect(status().isOk())
                .andExpect(view().name("itinerary/publish-trip"))
                .andExpect(content().string(containsString("chưa xác minh danh tính")));
    }

    @Test
    void publishGoesBackToTheItinerary() throws Exception {
        mockMvc.perform(post("/trips/10/publish").with(user(EMAIL)).with(csrf()).param("openSlots", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/itineraries/10"));
    }

    @Test
    void publishWithoutPlacesShowsTheForm() throws Exception {
        mockMvc.perform(post("/trips/10/publish").with(user(EMAIL)).with(csrf()).param("openSlots", "0"))
                .andExpect(status().isOk())
                .andExpect(view().name("itinerary/publish-trip"));
    }
}
