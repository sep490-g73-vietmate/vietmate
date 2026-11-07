package com.vietmate.notification.controller;

import com.vietmate.member.service.CurrentUserService;
import com.vietmate.notification.entity.Notification;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** UC018 notification center: the page shows the signed-in user's own notifications and no mock content. */
@SpringBootTest
@AutoConfigureMockMvc
class NotificationControllerTest {

    private static final String EMAIL = "traveler@vietmate.vn";

    @Autowired MockMvc mockMvc;
    @MockitoBean NotificationService notificationService;
    @MockitoBean CurrentUserService currentUserService;

    @BeforeEach
    void setUp() {
        when(currentUserService.requireUserId(EMAIL)).thenReturn(1L);
    }

    @Test
    void guestIsSentToSignIn() throws Exception {
        mockMvc.perform(get("/notifications"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    void pageShowsTheUsersNotificationsWithoutMockContent() throws Exception {
        Notification n = new Notification();
        ReflectionTestUtils.setField(n, "id", 9L);
        ReflectionTestUtils.setField(n, "type", NotificationType.EXPENSE);
        ReflectionTestUtils.setField(n, "title", "Khoản chi mới");
        ReflectionTestUtils.setField(n, "content", "Bữa tối 900.000 đ");
        ReflectionTestUtils.setField(n, "link", "/trips/3/group/expenses");
        ReflectionTestUtils.setField(n, "createdAt", LocalDateTime.of(2026, 11, 5, 8, 0));
        when(notificationService.list(1L, 0)).thenReturn(new PageImpl<>(List.of(n), PageRequest.of(0, 20), 1));
        when(notificationService.countUnread(1L)).thenReturn(1L);

        mockMvc.perform(get("/notifications").with(user(EMAIL).roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("notification/notifications"))
                .andExpect(content().string(containsString("Bữa tối 900.000 đ")))
                .andExpect(content().string(containsString("/notifications/9/read")))
                .andExpect(content().string(containsString("/notifications/read-all")))
                .andExpect(content().string(containsString("/trips/3/group/expenses")))
                .andExpect(content().string(not(containsString("Minh Long"))))
                .andExpect(content().string(not(containsString("Đà Nẵng"))));
    }

    @Test
    void emptyPageShowsTheEmptyState() throws Exception {
        when(notificationService.list(1L, 0)).thenReturn(Page.empty());

        mockMvc.perform(get("/notifications").with(user(EMAIL).roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Bạn chưa có thông báo nào")));
    }

    @Test
    void markReadCallsTheServiceForTheSignedInUser() throws Exception {
        mockMvc.perform(post("/notifications/9/read").with(user(EMAIL).roles("TRAVELER")).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/notifications?page=0"));
        verify(notificationService).markRead(1L, 9L);
    }

    @Test
    void markAllReadCallsTheService() throws Exception {
        when(notificationService.markAllRead(1L)).thenReturn(2);

        mockMvc.perform(post("/notifications/read-all").with(user(EMAIL).roles("TRAVELER")).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("successMessage", "Đã đánh dấu tất cả thông báo là đã đọc."));
        verify(notificationService).markAllRead(1L);
    }
}
