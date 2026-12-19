package com.vietmate.account.controller;

import com.vietmate.account.dto.ChangePasswordForm;
import com.vietmate.account.service.AuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ChangePasswordControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @Test
    @DisplayName("GET /account/password khi chưa đăng nhập -> Chuyển hướng tới /sign-in")
    void getChangePassword_Unauthenticated_RedirectsToLogin() throws Exception {
        mockMvc.perform(get("/account/password"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    @DisplayName("GET /account/password khi đã đăng nhập -> Trả về HTTP 200 và view account/change-password")
    void getChangePassword_Authenticated_ReturnsView() throws Exception {
        mockMvc.perform(get("/account/password")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/change-password"))
                .andExpect(model().attributeExists("form"));
    }

    @Test
    @DisplayName("POST /account/password khi chưa đăng nhập -> Chuyển hướng tới /sign-in")
    void postChangePassword_Unauthenticated_RedirectsToLogin() throws Exception {
        mockMvc.perform(post("/account/password")
                        .with(csrf())
                        .param("currentPassword", "Vietmate@123")
                        .param("newPassword", "Vietmate@456")
                        .param("confirmPassword", "Vietmate@456"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    @DisplayName("POST /account/password với các trường để trống -> Trả về form kèm lỗi validation")
    void postChangePassword_BlankFields_ReturnsFormWithErrors() throws Exception {
        mockMvc.perform(post("/account/password")
                        .with(csrf())
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .param("currentPassword", "")
                        .param("newPassword", "")
                        .param("confirmPassword", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("account/change-password"))
                .andExpect(model().hasErrors())
                .andExpect(model().attributeHasFieldErrors("form", "currentPassword"))
                .andExpect(model().attributeHasFieldErrors("form", "newPassword"))
                .andExpect(model().attributeHasFieldErrors("form", "confirmPassword"));

        verify(authService, never()).changePassword(anyString(), any());
    }

    @Test
    @DisplayName("POST /account/password hợp lệ -> Đổi thành công, redirect kèm flash message 'Đã đổi mật khẩu'")
    void postChangePassword_ValidData_RedirectsWithSuccessMessage() throws Exception {
        doNothing().when(authService).changePassword(eq("an.nguyen@gmail.com"), any(ChangePasswordForm.class));

        mockMvc.perform(post("/account/password")
                        .with(csrf())
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .param("currentPassword", "Vietmate@123")
                        .param("newPassword", "Vietmate@456")
                        .param("confirmPassword", "Vietmate@456"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account/password"))
                .andExpect(flash().attribute("successMessage", "Đã đổi mật khẩu"));

        verify(authService).changePassword(eq("an.nguyen@gmail.com"), any(ChangePasswordForm.class));
    }

    @Test
    @DisplayName("POST /account/password khi mật khẩu hiện tại sai -> Báo lỗi trên field currentPassword")
    void postChangePassword_WrongCurrentPassword_FieldHasError() throws Exception {
        doThrow(new IllegalArgumentException("Mật khẩu hiện tại không đúng."))
                .when(authService).changePassword(eq("an.nguyen@gmail.com"), any(ChangePasswordForm.class));

        mockMvc.perform(post("/account/password")
                        .with(csrf())
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .param("currentPassword", "WrongPass123")
                        .param("newPassword", "Vietmate@456")
                        .param("confirmPassword", "Vietmate@456"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/change-password"))
                .andExpect(model().attributeHasFieldErrors("form", "currentPassword"));
    }

    @Test
    @DisplayName("POST /account/password khi mật khẩu mới trùng mật khẩu cũ -> Báo lỗi trên field newPassword")
    void postChangePassword_SameAsOldPassword_FieldHasError() throws Exception {
        doThrow(new IllegalArgumentException("Mật khẩu mới phải khác mật khẩu hiện tại."))
                .when(authService).changePassword(eq("an.nguyen@gmail.com"), any(ChangePasswordForm.class));

        mockMvc.perform(post("/account/password")
                        .with(csrf())
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .param("currentPassword", "Vietmate@123")
                        .param("newPassword", "Vietmate@123")
                        .param("confirmPassword", "Vietmate@123"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/change-password"))
                .andExpect(model().attributeHasFieldErrors("form", "newPassword"));
    }

    @Test
    @DisplayName("POST /account/password khi mật khẩu nhập lại không khớp -> Báo lỗi trên field confirmPassword")
    void postChangePassword_ConfirmMismatch_FieldHasError() throws Exception {
        doThrow(new IllegalArgumentException("Mật khẩu nhập lại không khớp."))
                .when(authService).changePassword(eq("an.nguyen@gmail.com"), any(ChangePasswordForm.class));

        mockMvc.perform(post("/account/password")
                        .with(csrf())
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .param("currentPassword", "Vietmate@123")
                        .param("newPassword", "Vietmate@456")
                        .param("confirmPassword", "Vietmate@789"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/change-password"))
                .andExpect(model().attributeHasFieldErrors("form", "confirmPassword"));
    }
}

