package com.vietmate.account.controller;

import com.vietmate.account.dto.PrivacySettingsForm;
import com.vietmate.account.entity.InvitePermission;
import com.vietmate.account.entity.ProfileVisibility;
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
class PrivacySettingsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserSettingsService userSettingsService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private AccountLifecycleService accountLifecycleService;

    @Test
    @DisplayName("GET /account/settings/privacy khi chưa đăng nhập -> Chuyển hướng tới /sign-in")
    void getPrivacySettings_Unauthenticated_RedirectsToLogin() throws Exception {
        mockMvc.perform(get("/account/settings/privacy"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    @DisplayName("GET /account/settings/privacy khi đã đăng nhập -> Trả về view và model form đầy đủ các trường")
    void getPrivacySettings_Authenticated_ReturnsViewWithForm() throws Exception {
        PrivacySettingsForm mockForm = new PrivacySettingsForm();
        mockForm.setProfileVisibility(ProfileVisibility.TRIP_MEMBERS);
        mockForm.setShowPhoneNumber(true);
        mockForm.setShowDateOfBirth(false);
        mockForm.setShowPastTrips(true);
        mockForm.setInvitePermission(InvitePermission.TRIP_MEMBERS);

        when(userSettingsService.getPrivacySettings("an.nguyen@gmail.com")).thenReturn(mockForm);

        mockMvc.perform(get("/account/settings/privacy")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/privacy-settings"))
                .andExpect(model().attributeExists("form"))
                .andExpect(content().string(containsString("Quyền riêng tư")))
                .andExpect(content().string(containsString("Ai xem được hồ sơ")))
                .andExpect(content().string(containsString("Mọi người")))
                .andExpect(content().string(containsString("Thành viên chuyến đi")))
                .andExpect(content().string(containsString("Chỉ mình tôi")))
                .andExpect(content().string(containsString("Hiện số điện thoại")))
                .andExpect(content().string(containsString("Hiện ngày sinh")))
                .andExpect(content().string(containsString("Hiện các chuyến đã đi")))
                .andExpect(content().string(containsString("Ai được gửi lời mời tham gia chuyến")))
                .andExpect(content().string(containsString("Không ai")));

        verify(userSettingsService).getPrivacySettings("an.nguyen@gmail.com");
    }

    @Test
    @DisplayName("POST /account/settings/privacy khi chưa đăng nhập -> Chuyển hướng tới /sign-in")
    void postPrivacySettings_Unauthenticated_RedirectsToLogin() throws Exception {
        mockMvc.perform(post("/account/settings/privacy").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    @DisplayName("POST /account/settings/privacy khi đã đăng nhập -> Cập nhật thành công, chuyển hướng kèm flash message")
    void postPrivacySettings_Authenticated_ValidForm_RedirectsWithFlash() throws Exception {
        mockMvc.perform(post("/account/settings/privacy")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("profileVisibility", "PRIVATE")
                        .param("showPhoneNumber", "true")
                        .param("showDateOfBirth", "false")
                        .param("showPastTrips", "false")
                        .param("invitePermission", "NOBODY"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account/settings/privacy"))
                .andExpect(flash().attribute("successMessage", "Đã lưu cài đặt riêng tư"));

        ArgumentCaptor<PrivacySettingsForm> captor = ArgumentCaptor.forClass(PrivacySettingsForm.class);
        verify(userSettingsService).updatePrivacySettings(eq("an.nguyen@gmail.com"), captor.capture());

        PrivacySettingsForm captured = captor.getValue();
        assertThat(captured.getProfileVisibility()).isEqualTo(ProfileVisibility.PRIVATE);
        assertThat(captured.isShowPhoneNumber()).isTrue();
        assertThat(captured.isShowDateOfBirth()).isFalse();
        assertThat(captured.isShowPastTrips()).isFalse();
        assertThat(captured.getInvitePermission()).isEqualTo(InvitePermission.NOBODY);
    }

    @Test
    @DisplayName("POST /account/settings/privacy: Giá trị enum không hợp lệ ngoài danh sách -> Bị từ chối và render lại form có lỗi")
    void postPrivacySettings_InvalidEnum_ReturnsViewWithErrors() throws Exception {
        mockMvc.perform(post("/account/settings/privacy")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("profileVisibility", "INVALID_VISIBILITY_OPTION")
                        .param("invitePermission", "INVALID_INVITE_OPTION"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/privacy-settings"))
                .andExpect(model().hasErrors());
    }

    @Test
    @DisplayName("POST /account/settings/privacy: Chỉ cập nhật cài đặt riêng tư của chính tài khoản đăng nhập")
    void postPrivacySettings_OnlyModifiesAuthenticatedUser() throws Exception {
        mockMvc.perform(post("/account/settings/privacy")
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("profileVisibility", "PUBLIC")
                        .param("invitePermission", "EVERYONE"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account/settings/privacy"));

        verify(userSettingsService).updatePrivacySettings(eq("binh.tran@gmail.com"), org.mockito.ArgumentMatchers.any(PrivacySettingsForm.class));
    }
}

