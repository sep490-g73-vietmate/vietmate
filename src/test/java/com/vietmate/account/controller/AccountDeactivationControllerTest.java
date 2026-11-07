package com.vietmate.account.controller;

import com.vietmate.account.dto.OwnedTripDto;
import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserRole;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.service.AccountLifecycleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AccountDeactivationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccountLifecycleService accountLifecycleService;

    @Test
    @DisplayName("GET /account/deactivate khi chưa đăng nhập -> Chuyển hướng tới /sign-in")
    void getDeactivate_Unauthenticated_RedirectsToLogin() throws Exception {
        mockMvc.perform(get("/account/deactivate"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    @DisplayName("GET /account/deactivate khi đã đăng nhập và là chủ chuyến chưa hoàn thành -> model có blocked = true")
    void getDeactivate_OwnerOfUnfinishedTrip_ModelHasBlockedTrue() throws Exception {
        when(accountLifecycleService.getUnfinishedOwnedTrips("binh.tran@gmail.com"))
                .thenReturn(List.of(new OwnedTripDto(2L, "Đà Lạt mộng mơ", "ONGOING", "Đà Lạt")));

        mockMvc.perform(get("/account/deactivate")
                        .with(user("binh.tran@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/deactivate"))
                .andExpect(model().attribute("blocked", true))
                .andExpect(model().attributeExists("unfinishedTrips"));
    }

    @Test
    @DisplayName("GET /account/deactivate khi không là chủ chuyến chưa hoàn thành -> model có blocked = false")
    void getDeactivate_AllowedUser_ModelHasBlockedFalse() throws Exception {
        when(accountLifecycleService.getUnfinishedOwnedTrips("giang.hoang@gmail.com"))
                .thenReturn(Collections.emptyList());

        mockMvc.perform(get("/account/deactivate")
                        .with(user("giang.hoang@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/deactivate"))
                .andExpect(model().attribute("blocked", false));
    }

    @Test
    @DisplayName("POST /account/deactivate sai mật khẩu -> Render lại view với lỗi")
    void postDeactivate_WrongPassword_ReturnsViewWithError() throws Exception {
        when(accountLifecycleService.getUnfinishedOwnedTrips("giang.hoang@gmail.com"))
                .thenReturn(Collections.emptyList());
        doThrow(new IllegalArgumentException("Mật khẩu không chính xác."))
                .when(accountLifecycleService).deactivateAccount(eq("giang.hoang@gmail.com"), eq("WrongPassword"));

        mockMvc.perform(post("/account/deactivate")
                        .with(user("giang.hoang@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("password", "WrongPassword"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/deactivate"))
                .andExpect(model().attribute("showModal", true))
                .andExpect(model().hasErrors());
    }

    @Test
    @DisplayName("POST /account/deactivate thành công -> Đăng xuất và redirect về /sign-in?deactivated")
    void postDeactivate_Success_RedirectsToSignInDeactivated() throws Exception {
        when(accountLifecycleService.getUnfinishedOwnedTrips("giang.hoang@gmail.com"))
                .thenReturn(Collections.emptyList());

        User sampleUser = new User();
        sampleUser.setEmail("giang.hoang@gmail.com");
        sampleUser.setStatus(UserStatus.DEACTIVATED);
        when(accountLifecycleService.deactivateAccount(eq("giang.hoang@gmail.com"), eq("Vietmate@123")))
                .thenReturn(sampleUser);

        mockMvc.perform(post("/account/deactivate")
                        .with(user("giang.hoang@gmail.com").roles("TRAVELER"))
                        .with(csrf())
                        .param("password", "Vietmate@123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in?deactivated"));

        verify(accountLifecycleService).deactivateAccount("giang.hoang@gmail.com", "Vietmate@123");
    }

    @Test
    @DisplayName("GET /reactivate khi đã đăng nhập -> Trả về HTTP 200 và view account/reactivate")
    void getReactivate_Authenticated_ReturnsView() throws Exception {
        mockMvc.perform(get("/reactivate")
                        .with(user("giang.hoang@gmail.com").roles("DEACTIVATED")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/reactivate"))
                .andExpect(model().attribute("email", "giang.hoang@gmail.com"));
    }

    @Test
    @DisplayName("POST /reactivate thành công -> Cập nhật quyền và redirect tới /discover")
    void postReactivate_Success_RedirectsToExploreTrips() throws Exception {
        User reactivatedUser = new User();
        reactivatedUser.setEmail("giang.hoang@gmail.com");
        reactivatedUser.setRole(UserRole.TRAVELER);
        reactivatedUser.setStatus(UserStatus.ACTIVE);

        when(accountLifecycleService.reactivateAccount("giang.hoang@gmail.com"))
                .thenReturn(reactivatedUser);

        mockMvc.perform(post("/reactivate")
                        .with(user("giang.hoang@gmail.com").roles("DEACTIVATED"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/discover"));

        verify(accountLifecycleService).reactivateAccount("giang.hoang@gmail.com");
    }
}

