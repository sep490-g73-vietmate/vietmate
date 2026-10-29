package com.vietmate.account.controller;

import com.vietmate.account.dto.NotificationSettingsForm;
import com.vietmate.account.service.AccountLifecycleService;
import com.vietmate.account.service.AuthService;
import com.vietmate.account.service.UserSettingsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class NotificationSettingsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserSettingsService userSettingsService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private AccountLifecycleService accountLifecycleService;

    @Test
    @DisplayName("GET /account/settings/notifications khi chưa đăng nhập -> Chuyển hướng tới /sign-in")
    void getNotificationSettings_Unauthenticated_RedirectsToLogin() throws Exception {
        mockMvc.perform(get("/account/settings/notifications"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    @DisplayName("GET /account/settings/notifications khi đã đăng nhập -> Trả về view và model form")
    void getNotificationSettings_Authenticated_ReturnsViewWithForm() throws Exception {
        NotificationSettingsForm mockForm = new NotificationSettingsForm();
        mockForm.setNotifyEmail(false);
        mockForm.setNotifyTrip(true);

        when(userSettingsService.getNotificationSettings("an.nguyen@gmail.com")).thenReturn(mockForm);

        mockMvc.perform(get("/account/settings/notifications")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/notification-settings"))
                .andExpect(model().attributeExists("form"))
                .andExpect(content().string(containsString("Cài đặt thông báo")))
                .andExpect(content().string(containsString("Kênh nhận thông báo")))
                .andExpect(content().string(containsString("Thông báo trong ứng dụng")))
                .andExpect(content().string(containsString("Thông báo qua email")))
                .andExpect(content().string(containsString("Chuyến đi")))
                .andExpect(content().string(containsString("Lời mời")))
                .andExpect(content().string(containsString("Yêu cầu tham gia")))
                .andExpect(content().string(containsString("Đánh giá lịch trình")))
                .andExpect(content().string(containsString("Tin nhắn nhóm")))
                .andExpect(content().string(containsString("Chi tiêu chung")));

        verify(userSettingsService).getNotificationSettings("an.nguyen@gmail.com");
    }

    @Test
    @DisplayName("POST /account/settings/notifications khi chưa đăng nhập -> Chuyển hướng tới /sign-in")
    void postNotificationSettings_Unauthenticated_RedirectsToLogin() throws Exception {
        mockMvc.perform(post("/account/settings/notifications").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    @DisplayName("POST /account/settings/notifications khi đã đăng nhập -> Cập nhật thành công, chuyển hướng kèm flash message")
    void postNotificationSettings_Authenticated_UpdatesSettingsAndRedirectsWithFlash() throws Exception {
        mockMvc.perform(post("/account/settings/notifications")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("notifyInApp", "true")
                        .param("notifyEmail", "false")
                        .param("notifyTrip", "true")
                        .param("notifyInvitation", "false")
                        .param("notifyJoinRequest", "true")
                        .param("notifyReview", "false")
                        .param("notifyMessage", "true")
                        .param("notifyExpense", "false"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account/settings/notifications"))
                .andExpect(flash().attribute("successMessage", "Đã lưu cài đặt thông báo"));

        ArgumentCaptor<NotificationSettingsForm> captor = ArgumentCaptor.forClass(NotificationSettingsForm.class);
        verify(userSettingsService).updateNotificationSettings(eq("an.nguyen@gmail.com"), captor.capture());

        NotificationSettingsForm captured = captor.getValue();
        assertThat(captured.isNotifyInApp()).isTrue();
        assertThat(captured.isNotifyEmail()).isFalse();
        assertThat(captured.isNotifyTrip()).isTrue();
        assertThat(captured.isNotifyInvitation()).isFalse();
        assertThat(captured.isNotifyJoinRequest()).isTrue();
        assertThat(captured.isNotifyReview()).isFalse();
        assertThat(captured.isNotifyMessage()).isTrue();
        assertThat(captured.isNotifyExpense()).isFalse();
    }

    @Test
    @DisplayName("POST /account/settings/notifications: Chỉ cập nhật cài đặt của chính tài khoản đăng nhập")
    void postNotificationSettings_OnlyModifiesAuthenticatedUser() throws Exception {
        // Gửi request từ user 'binh.tran@gmail.com'
        mockMvc.perform(post("/account/settings/notifications")
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("notifyInApp", "false")
                        .param("notifyEmail", "false"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account/settings/notifications"));

        // Xác minh service nhận chính xác email từ Authentication principal
        verify(userSettingsService).updateNotificationSettings(eq("binh.tran@gmail.com"), org.mockito.ArgumentMatchers.any(NotificationSettingsForm.class));
    }
}

