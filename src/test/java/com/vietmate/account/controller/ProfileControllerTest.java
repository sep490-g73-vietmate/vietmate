package com.vietmate.account.controller;

import com.vietmate.account.dto.ProfileUpdateForm;
import com.vietmate.account.dto.PublicProfileDto;
import com.vietmate.account.entity.BudgetLevel;
import com.vietmate.account.entity.Gender;
import com.vietmate.account.entity.TravelStyle;
import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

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
class ProfileControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProfileService profileService;

    @MockitoBean
    private UserRepository userRepository;

    private User sampleUser;

    @BeforeEach
    void setUp() {
        sampleUser = new User();
        sampleUser.setId(10L);
        sampleUser.setEmail("traveler@vietmate.vn");
        sampleUser.setUsername("traveler10");
        sampleUser.setFullName("Nguyen Quoc Long");
        sampleUser.setAvatarUrl("/images/default-avatar.svg");
    }

    @Test
    @DisplayName("Truy cập /profile khi chưa đăng nhập -> Chuyển hướng tới /sign-in")
    void getProfile_Unauthenticated_RedirectsToLogin() throws Exception {
        mockMvc.perform(get("/profile"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    @DisplayName("Truy cập GET /profile khi đã đăng nhập -> Trả về HTTP 200 và view account/my-profile")
    void getProfile_Authenticated_ReturnsEditView() throws Exception {
        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Quoc Long");
        form.setAge((byte) 25);
        form.setGender(Gender.MALE);
        form.setTravelStyle(TravelStyle.BALANCED);
        form.setBudgetLevel(BudgetLevel.MEDIUM);
        form.setInterests(List.of("BEACH", "MOUNTAIN"));

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(profileService.getProfileFormByEmail("traveler@vietmate.vn")).thenReturn(form);

        mockMvc.perform(get("/profile")
                        .with(user("traveler@vietmate.vn").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/my-profile"))
                .andExpect(model().attributeExists("form"))
                .andExpect(model().attributeExists("genders"))
                .andExpect(model().attributeExists("travelStyles"))
                .andExpect(model().attributeExists("budgetLevels"))
                .andExpect(model().attributeExists("allInterests"));
    }

    @Test
    @DisplayName("POST /profile với dữ liệu hợp lệ -> Cập nhật thành công và redirect ?saved=true")
    void postProfile_ValidData_RedirectsWithSavedParam() throws Exception {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        doNothing().when(profileService).updateProfile(eq("traveler@vietmate.vn"), any(ProfileUpdateForm.class));

        mockMvc.perform(post("/profile")
                        .with(csrf())
                        .with(user("traveler@vietmate.vn").roles("TRAVELER"))
                        .param("fullName", "Nguyen Quoc Long Updated")
                        .param("age", "26")
                        .param("gender", "MALE")
                        .param("bio", "Giới thiệu cá nhân mới")
                        .param("travelStyle", "ADVENTUROUS")
                        .param("budgetLevel", "HIGH")
                        .param("interests", "BEACH", "FOOD"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/profile?saved=true"))
                .andExpect(flash().attributeExists("successMessage"));

        verify(profileService).updateProfile(eq("traveler@vietmate.vn"), any(ProfileUpdateForm.class));
    }

    @Test
    @DisplayName("POST /profile để trống họ tên -> Báo lỗi validation và trả về view account/my-profile")
    void postProfile_ValidationErrors_ReturnsEditView() throws Exception {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));

        mockMvc.perform(post("/profile")
                        .with(csrf())
                        .with(user("traveler@vietmate.vn").roles("TRAVELER"))
                        .param("fullName", "") // Lỗi để trống
                        .param("age", "25"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/my-profile"))
                .andExpect(model().hasErrors())
                .andExpect(model().attributeHasFieldErrors("form", "fullName"));

        verify(profileService, never()).updateProfile(any(), any());
    }

    @Test
    @DisplayName("GET /users/{id} (UC08): Bất kỳ ai (kể cả khách chưa đăng nhập) đều xem được hồ sơ công khai")
    void getPublicProfile_AnonymousUser_ReturnsView() throws Exception {
        PublicProfileDto dto = new PublicProfileDto();
        dto.setId(10L);
        dto.setFullName("Nguyen Quoc Long");
        dto.setUsername("traveler10");
        dto.setRatingFormatted("4.9");
        dto.setAverageRating(4.9);
        dto.setReviewCount(5L);
        dto.setInterests(List.of("Biển 🏖️", "Núi ⛰️"));

        when(profileService.getPublicProfile(eq(10L), any())).thenReturn(dto);

        mockMvc.perform(get("/users/10"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/public-profile"))
                .andExpect(model().attributeExists("profile"))
                .andExpect(model().attribute("profile", dto));
    }

    @Test
    @DisplayName("GET /users/{id} với ID không tồn tại -> Trả về HTTP 404")
    void getPublicProfile_NonExistentUser_ReturnsNotFound() throws Exception {
        when(profileService.getPublicProfile(eq(999L), any()))
                .thenThrow(new NoSuchElementException("Không tìm thấy người dùng"));

        mockMvc.perform(get("/users/999"))
                .andExpect(status().isNotFound());
    }
}
