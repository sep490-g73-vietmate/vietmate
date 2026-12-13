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

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@SpringBootTest
@AutoConfigureMockMvc
class LayoutNavigationTest {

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
        sampleUser.setId(1L);
        sampleUser.setEmail("an.nguyen@gmail.com");
        sampleUser.setUsername("annguyen");
        sampleUser.setFullName("An Nguyen");

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("An Nguyen");
        form.setGender(Gender.MALE);
        form.setTravelStyle(TravelStyle.BALANCED);
        form.setBudgetLevel(BudgetLevel.MEDIUM);
        form.setInterests(List.of("Biển", "Ẩm thực"));

        ProfileViewDto viewDto = new ProfileViewDto();
        viewDto.setFullName("An Nguyen");
        viewDto.setEmail("an.nguyen@gmail.com");
        viewDto.setUsername("annguyen");
        viewDto.setVerified(true);

        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(profileService.getProfileFormByEmail("an.nguyen@gmail.com")).thenReturn(form);
        when(profileService.getProfileView("an.nguyen@gmail.com")).thenReturn(viewDto);

        User adminUser = new User();
        adminUser.setId(99L);
        adminUser.setEmail("admin@vietmate.vn");
        adminUser.setUsername("admin");
        adminUser.setFullName("Admin VietMate");

        when(userRepository.findByEmail("admin@vietmate.vn")).thenReturn(Optional.of(adminUser));
        when(profileService.getProfileFormByEmail("admin@vietmate.vn")).thenReturn(form);
        when(profileService.getProfileView("admin@vietmate.vn")).thenReturn(viewDto);
    }

    @Test
    @DisplayName("Khách chưa đăng nhập: Header có Trang chủ, Khám phá chuyến đi, Đăng nhập, Đăng ký và Footer hiển thị")
    void shouldRenderGuestHeaderAndFooterWhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/sign-in"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Trang chủ")))
                .andExpect(content().string(containsString("Khám phá chuyến đi")))
                .andExpect(content().string(containsString("Đăng nhập")))
                .andExpect(content().string(containsString("Đăng ký")))
                .andExpect(content().string(containsString("© 2026 VietMate")))
                // Terms of Use linked from the footer (supervisor 26/11); no help page, no Google sign-in
                .andExpect(content().string(containsString("/terms")))
                .andExpect(content().string(not(containsString("/help"))))
                .andExpect(content().string(not(containsString("oauth2/authorization/google"))));
    }

    @Test
    @DisplayName("Traveler đăng nhập: Header có Lịch trình của tôi (trang /dashboard); AccountNav có đủ 6 mục và Footer hiển thị")
    void shouldRenderTravelerHeaderAndAccountNavWhenTravelerLoggedIn() throws Exception {
        mockMvc.perform(get("/account/profile")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/my-profile"))
                .andExpect(content().string(containsString("/dashboard")))
                .andExpect(content().string(containsString("Lịch trình của tôi")))
                .andExpect(content().string(containsString("Khám phá chuyến đi")))
                .andExpect(content().string(containsString("Cài đặt")))
                .andExpect(content().string(containsString("/account/profile")))
                .andExpect(content().string(containsString("/settings?tab=privacy")))
                .andExpect(content().string(containsString("/settings?tab=notifications")))
                .andExpect(content().string(containsString("/account/password")))
                .andExpect(content().string(containsString("/id-verifications")))
                .andExpect(content().string(containsString("/account/deactivate")))
                .andExpect(content().string(containsString("Vô hiệu hóa tài khoản")))
                .andExpect(content().string(containsString("An Nguyen")))
                .andExpect(content().string(containsString("function toggleUserDropdown")))
                .andExpect(content().string(containsString("class=\"vm-brand\" href=\"/\"")))
                .andExpect(content().string(containsString("© 2026 VietMate")));
    }

    @Test
    @DisplayName("Admin đăng nhập: Header có Quản trị viên, Bảng điều khiển quản trị và Footer bị ẩn")
    void shouldRenderAdminHeaderAndHideFooterWhenAdminLoggedIn() throws Exception {
        mockMvc.perform(get("/account/profile")
                        .with(user("admin@vietmate.vn").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Quản trị viên")))
                .andExpect(content().string(containsString("Bảng điều khiển quản trị")))
                .andExpect(content().string(not(containsString("© 2026 VietMate"))));
    }
}
