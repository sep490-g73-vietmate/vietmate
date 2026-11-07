package com.vietmate.groupplan.controller;

import com.vietmate.groupplan.dto.ApproveSuggestionForm;
import com.vietmate.groupplan.dto.CreateSuggestionForm;
import com.vietmate.groupplan.dto.SuggestionDayOptionDto;
import com.vietmate.groupplan.dto.SuggestionItemViewDto;
import com.vietmate.groupplan.dto.SuggestionPageViewDto;
import com.vietmate.groupplan.entity.SuggestionStatus;
import com.vietmate.groupplan.service.ActivitySuggestionService;
import com.vietmate.member.service.CurrentUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class GroupPlanControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ActivitySuggestionService suggestionService;

    @MockitoBean
    private CurrentUserService currentUserService;

    @Test
    @DisplayName("GET /trips/{tripId}/suggestions redirects to canonical /trips/{tripId}/group/suggestions")
    void shouldRedirectShortcutSuggestionsUrlToCanonicalGroupSuggestions() throws Exception {
        mockMvc.perform(get("/trips/2/suggestions")
                        .with(user("binh.tran@gmail.com").roles("TRAVELER")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/2/group/suggestions"));
    }

    @Test
    @DisplayName("SCR-27 Owner View: renders PENDING suggestion with Approve & Reject controls and zero non-SRS elements")
    void shouldRenderSuggestionsPageWithOwnerButtonsForTripOwner() throws Exception {
        when(currentUserService.requireUserId("binh.tran@gmail.com")).thenReturn(3L);
        when(suggestionService.getSuggestionsPage(2L, 3L)).thenReturn(samplePage(true));

        mockMvc.perform(get("/trips/2/group/suggestions")
                        .with(user("binh.tran@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("groupplan/activity-suggestions"))
                .andExpect(model().attributeExists("page", "createForm", "approveForm", "tripId"))
                .andExpect(content().string(containsString("Đà Lạt mộng mơ")))
                .andExpect(content().string(containsString("Đi xe đạp quanh hồ Tuyền Lâm")))
                .andExpect(content().string(containsString("Chấp nhận &amp; Thêm vào lịch")))
                .andExpect(content().string(containsString("/trips/2/group/suggestions/1/reject")))
                .andExpect(content().string(not(containsString("Bạn bè"))))
                .andExpect(content().string(not(containsString("Chế độ phân quyền"))));
    }

    @Test
    @DisplayName("SCR-27 Member View: hides Trip Owner Approve & Reject controls for regular member")
    void shouldHideOwnerButtonsWhenViewingAsRegularMember() throws Exception {
        when(currentUserService.requireUserId("giang.hoang@gmail.com")).thenReturn(7L);
        when(suggestionService.getSuggestionsPage(2L, 7L)).thenReturn(samplePage(false));

        mockMvc.perform(get("/trips/2/group/suggestions")
                        .with(user("giang.hoang@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("groupplan/activity-suggestions"))
                .andExpect(content().string(containsString("Đi xe đạp quanh hồ Tuyền Lâm")))
                .andExpect(content().string(containsString("Đang chờ Trưởng nhóm xem xét")))
                .andExpect(content().string(not(containsString("/trips/2/group/suggestions/1/approve"))))
                .andExpect(content().string(not(containsString("/trips/2/group/suggestions/1/reject"))));
    }

    @Test
    @DisplayName("DR-30/GBR-07: Non-member receives 403 Forbidden on GET /trips/{tripId}/group/suggestions")
    void shouldReturn403WhenNonMemberAccessesSuggestionsPage() throws Exception {
        when(currentUserService.requireUserId("em.vo@gmail.com")).thenReturn(6L);
        when(suggestionService.getSuggestionsPage(2L, 6L))
                .thenThrow(new AccessDeniedException("Not an active member"));

        mockMvc.perform(get("/trips/2/group/suggestions")
                        .with(user("em.vo@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("UC070: POST valid suggestion creates suggestion and redirects with flash message")
    void shouldCreateSuggestionAndRedirectWithSuccessFlash() throws Exception {
        when(currentUserService.requireUserId("giang.hoang@gmail.com")).thenReturn(7L);
        when(suggestionService.createSuggestion(eq(2L), eq(7L), any(CreateSuggestionForm.class))).thenReturn(15L);

        mockMvc.perform(post("/trips/2/group/suggestions")
                        .with(user("giang.hoang@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("activityName", "Cà phê Túi Mơ To")
                        .param("description", "Ngắm hoàng hôn nhà lồng"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/2/group/suggestions"))
                .andExpect(flash().attributeExists("successMessage"));

        verify(suggestionService).createSuggestion(eq(2L), eq(7L), any(CreateSuggestionForm.class));
    }

    @Test
    @DisplayName("UC070 Validation: POST blank activityName re-renders page with open modal and inline field error")
    void shouldReopenCreateModalWithFieldErrorWhenActivityNameBlank() throws Exception {
        when(currentUserService.requireUserId("giang.hoang@gmail.com")).thenReturn(7L);
        when(suggestionService.getSuggestionsPage(2L, 7L)).thenReturn(samplePage(false));

        mockMvc.perform(post("/trips/2/group/suggestions")
                        .with(user("giang.hoang@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("activityName", "   ")
                        .param("description", "Thử nghiệm lỗi"))
                .andExpect(status().isOk())
                .andExpect(view().name("groupplan/activity-suggestions"))
                .andExpect(model().attribute("openCreateModal", true))
                .andExpect(model().attributeHasFieldErrors("createForm", "activityName"))
                .andExpect(content().string(containsString("Vui lòng nhập tên hoạt động hoặc địa điểm đề xuất.")));

        verify(suggestionService, never()).createSuggestion(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("UC112: POST approve as Trip Owner calls service and redirects with flash message")
    void shouldApproveSuggestionAndRedirectWithSuccessFlashForOwner() throws Exception {
        when(currentUserService.requireUserId("binh.tran@gmail.com")).thenReturn(3L);
        when(suggestionService.approveSuggestion(eq(2L), eq(1L), eq(3L), any(ApproveSuggestionForm.class)))
                .thenReturn(88L);

        mockMvc.perform(post("/trips/2/group/suggestions/1/approve")
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("dayId", "5")
                        .param("startTime", "09:00")
                        .param("endTime", "11:00")
                        .param("estimatedCost", "100000"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/2/group/suggestions"))
                .andExpect(flash().attributeExists("successMessage"));

        verify(suggestionService).approveSuggestion(eq(2L), eq(1L), eq(3L), any(ApproveSuggestionForm.class));
    }

    @Test
    @DisplayName("GBR-02: Non-owner POST approve returns 403 Forbidden")
    void shouldReturn403WhenNonOwnerPostsApproveSuggestion() throws Exception {
        when(currentUserService.requireUserId("giang.hoang@gmail.com")).thenReturn(7L);
        when(suggestionService.approveSuggestion(eq(2L), eq(1L), eq(7L), any(ApproveSuggestionForm.class)))
                .thenThrow(new AccessDeniedException("Only owner"));

        mockMvc.perform(post("/trips/2/group/suggestions/1/approve")
                        .with(user("giang.hoang@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("dayId", "5"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("UC113: POST reject as Trip Owner calls service and redirects with flash message")
    void shouldRejectSuggestionAndRedirectWithSuccessFlashForOwner() throws Exception {
        when(currentUserService.requireUserId("binh.tran@gmail.com")).thenReturn(3L);

        mockMvc.perform(post("/trips/2/group/suggestions/1/reject")
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/2/group/suggestions"))
                .andExpect(flash().attributeExists("successMessage"));

        verify(suggestionService).rejectSuggestion(2L, 1L, 3L);
    }

    private static SuggestionPageViewDto samplePage(boolean isOwner) {
        SuggestionPageViewDto page = new SuggestionPageViewDto();
        page.setTripId(2L);
        page.setTripTitle("Đà Lạt mộng mơ");
        page.setDestination("Đà Lạt");
        page.setDateRangeLabel("01/12 - 03/12/2026 (3N2Đ)");
        page.setStatusCode("ONGOING");
        page.setStatusLabel("Đang diễn ra");
        page.setCompleted(false);
        page.setOwner(isOwner);
        page.setOwnerName("Trần Quốc Bình");
        page.setCurrentUserName(isOwner ? "Trần Quốc Bình" : "Hoàng Thị Giang");
        page.setCurrentUserEmail(isOwner ? "binh.tran@gmail.com" : "giang.hoang@gmail.com");
        page.setCurrentUserInitials(isOwner ? "TB" : "HG");
        page.setCurrentUserRoleLabel(isOwner ? "Trưởng nhóm" : "Thành viên");
        page.setActiveMemberCount(3);
        page.setPartySize(5);
        page.setTotalCount(1);
        page.setPendingCount(1);
        page.setAcceptedCount(0);
        page.setRejectedCount(0);
        page.setDays(List.of(
                new SuggestionDayOptionDto(5L, 1, LocalDate.of(2026, 12, 1), "Ngày 1 (01/12)"),
                new SuggestionDayOptionDto(6L, 2, LocalDate.of(2026, 12, 2), "Ngày 2 (02/12)")
        ));
        page.setSuggestions(List.of(
                new SuggestionItemViewDto(
                        1L,
                        "Đi xe đạp quanh hồ Tuyền Lâm",
                        "Thuê xe đạp đôi, khoảng 2 tiếng",
                        null,
                        SuggestionStatus.PENDING,
                        "pending",
                        "Chờ duyệt",
                        7L,
                        "Hoàng Thị Giang",
                        null,
                        "HG",
                        "Thành viên",
                        LocalDateTime.of(2026, 11, 4, 9, 0),
                        "09:00 04/11/2026",
                        null,
                        null,
                        null,
                        null
                )
        ));
        return page;
    }
}

