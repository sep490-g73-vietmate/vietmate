package com.vietmate.account.controller;

import com.vietmate.account.dto.ProfileUpdateForm;
import com.vietmate.account.dto.ProfileViewDto;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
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
        sampleUser.setPhoneNumber("0912345678");
        sampleUser.setAvatarUrl("/images/default-avatar.svg");
    }

    @Test
    @DisplayName("Truy cập GET /account/profile khi chưa đăng nhập -> Chuyển hướng tới /sign-in")
    void getProfileView_Unauthenticated_RedirectsToLogin() throws Exception {
        mockMvc.perform(get("/account/profile"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    @DisplayName("Truy cập GET /profile -> Chuyển hướng tới /account/profile")
    void getProfile_RedirectsToAccountProfile() throws Exception {
        mockMvc.perform(get("/profile")
                        .with(user("traveler@vietmate.vn").roles("TRAVELER")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account/profile"));
    }

    @Test
    @DisplayName("Truy cập GET /account/profile khi đã đăng nhập -> Trả về HTTP 200 và view account/my-profile (UC010)")
    void getProfileView_Authenticated_ReturnsViewMode() throws Exception {
        ProfileViewDto viewDto = new ProfileViewDto();
        viewDto.setFullName("Nguyen Quoc Long");
        viewDto.setUsername("traveler10");
        viewDto.setEmail("traveler@vietmate.vn");
        viewDto.setPhoneNumber("0912345678");
        viewDto.setVerified(true);
        viewDto.setAverageRating(4.9);
        viewDto.setReviewCount(5L);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(profileService.getProfileView("traveler@vietmate.vn")).thenReturn(viewDto);

        mockMvc.perform(get("/account/profile")
                        .with(user("traveler@vietmate.vn").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/my-profile"))
                .andExpect(model().attributeExists("profile"))
                .andExpect(model().attributeExists("user"));
    }

    @Test
    @DisplayName("Truy cập GET /account/profile/edit khi đã đăng nhập -> Trả về HTTP 200 và view account/profile-edit (UC011, UC012)")
    void getProfileEdit_Authenticated_ReturnsEditMode() throws Exception {
        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Quoc Long");
        form.setPhoneNumber("0912345678");
        form.setDateOfBirth(LocalDate.of(1998, 5, 20));
        form.setGender(Gender.MALE);
        form.setTravelStyle(TravelStyle.BALANCED);
        form.setBudgetLevel(BudgetLevel.MEDIUM);
        form.setBudget(new BigDecimal("5000000"));
        form.setInterests(List.of("Biển", "Leo núi"));

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(profileService.getProfileFormByEmail("traveler@vietmate.vn")).thenReturn(form);

        mockMvc.perform(get("/account/profile/edit")
                        .with(user("traveler@vietmate.vn").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/profile-edit"))
                .andExpect(model().attributeExists("form"))
                .andExpect(model().attributeExists("genders"))
                .andExpect(model().attributeExists("travelStyles"))
                .andExpect(model().attributeExists("budgetLevels"))
                .andExpect(model().attributeExists("allInterests"));
    }

    @Test
    @DisplayName("POST /account/profile/edit với dữ liệu hợp lệ -> Cập nhật thành công, flash message 'Đã lưu hồ sơ' và redirect về /account/profile")
    void postProfileEdit_ValidData_RedirectsToProfileView() throws Exception {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        doNothing().when(profileService).updateProfile(eq("traveler@vietmate.vn"), any(ProfileUpdateForm.class));

        mockMvc.perform(post("/account/profile/edit")
                        .with(csrf())
                        .with(user("traveler@vietmate.vn").roles("TRAVELER"))
                        .param("fullName", "Nguyen Quoc Long Mới")
                        .param("phoneNumber", "0987654321")
                        .param("dateOfBirth", "1999-01-01")
                        .param("gender", "MALE")
                        .param("travelStyle", "ADVENTUROUS")
                        .param("budgetLevel", "HIGH")
                        .param("budget", "10000000")
                        .param("interests", "Biển", "Leo núi"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account/profile"))
                .andExpect(flash().attribute("successMessage", "Đã lưu hồ sơ"));

        verify(profileService).updateProfile(eq("traveler@vietmate.vn"), any(ProfileUpdateForm.class));
    }

    @Test
    @DisplayName("POST /account/profile/edit với họ tên trống -> Báo lỗi validate và render lại form")
    void postProfileEdit_BlankFullName_ReturnsFormWithErrors() throws Exception {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));

        mockMvc.perform(post("/account/profile/edit")
                        .with(csrf())
                        .with(user("traveler@vietmate.vn").roles("TRAVELER"))
                        .param("fullName", "")
                        .param("phoneNumber", "0987654321"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/profile-edit"))
                .andExpect(model().hasErrors())
                .andExpect(model().attributeHasFieldErrors("form", "fullName"));

        verify(profileService, never()).updateProfile(anyString(), any());
    }

    @Test
    @DisplayName("POST /account/profile/edit với ngày sinh ở tương lai -> Báo lỗi validate và render lại form")
    void postProfileEdit_FutureDateOfBirth_ReturnsFormWithErrors() throws Exception {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));

        String futureDate = LocalDate.now().plusYears(1).toString();

        mockMvc.perform(post("/account/profile/edit")
                        .with(csrf())
                        .with(user("traveler@vietmate.vn").roles("TRAVELER"))
                        .param("fullName", "Nguyen Van A")
                        .param("dateOfBirth", futureDate))
                .andExpect(status().isOk())
                .andExpect(view().name("account/profile-edit"))
                .andExpect(model().hasErrors())
                .andExpect(model().attributeHasFieldErrors("form", "dateOfBirth"));

        verify(profileService, never()).updateProfile(anyString(), any());
    }

    @Test
    @DisplayName("POST /account/profile/edit với số điện thoại sai định dạng -> Báo lỗi validate")
    void postProfileEdit_InvalidPhoneNumber_ReturnsFormWithErrors() throws Exception {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));

        mockMvc.perform(post("/account/profile/edit")
                        .with(csrf())
                        .with(user("traveler@vietmate.vn").roles("TRAVELER"))
                        .param("fullName", "Nguyen Van A")
                        .param("phoneNumber", "12345"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/profile-edit"))
                .andExpect(model().hasErrors())
                .andExpect(model().attributeHasFieldErrors("form", "phoneNumber"));

        verify(profileService, never()).updateProfile(anyString(), any());
    }
}
