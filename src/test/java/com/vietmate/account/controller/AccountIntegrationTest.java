package com.vietmate.account.controller;

import com.vietmate.account.entity.AuthToken;
import com.vietmate.account.entity.BudgetLevel;
import com.vietmate.account.entity.Gender;
import com.vietmate.account.entity.ProfileVisibility;
import com.vietmate.account.entity.TokenType;
import com.vietmate.account.entity.TravelProfile;
import com.vietmate.account.entity.TravelStyle;
import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserRole;
import com.vietmate.account.entity.UserSettings;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.AuthTokenRepository;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.repository.UserSettingsRepository;
import com.vietmate.common.mail.EmailService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TravelProfileRepository travelProfileRepository;

    @Autowired
    private UserSettingsRepository userSettingsRepository;

    @Autowired
    private AuthTokenRepository authTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private EmailService emailService;

    @Test
    @DisplayName("IT-01 (UC001): Luồng đăng ký tài khoản mới kèm hồ sơ du lịch bắt buộc thành công")
    void shouldRegisterAccountSuccessfully() throws Exception {
        String email = "long.nguyen.it01@fpt.edu.vn";
        LocalDate dob = LocalDate.now().minusYears(22);

        mockMvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "Nguyễn Quốc Long")
                        .param("username", "long.nguyen.it01")
                        .param("email", email)
                        .param("password", "Vietmate@123")
                        .param("confirmPassword", "Vietmate@123")
                        .param("dateOfBirth", dob.toString())
                        .param("gender", "MALE")
                        .param("interests", "Biển", "Ẩm thực", "Phiêu lưu")
                        .param("travelStyle", "ADVENTUROUS")
                        .param("budgetLevel", "MEDIUM")
                        .param("budget", "6000000")
                        .param("agreeTerms", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/verify-email?email=*"));

        User savedUser = userRepository.findByEmail(email).orElseThrow();
        assertThat(savedUser.getFullName()).isEqualTo("Nguyễn Quốc Long");
        assertThat(savedUser.getUsername()).isEqualTo("long.nguyen.it01");
        assertThat(savedUser.isEmailVerified()).isFalse();
        assertThat(savedUser.getRole()).isEqualTo(UserRole.TRAVELER);

        TravelProfile savedProfile = travelProfileRepository.findByUserId(savedUser.getId()).orElseThrow();
        assertThat(savedProfile.getDateOfBirth()).isEqualTo(dob);
        assertThat(savedProfile.getAge()).isEqualTo((byte) 22);
        assertThat(savedProfile.getGender()).isEqualTo(Gender.MALE);
        assertThat(savedProfile.getInterests()).isEqualTo("[\"Biển\",\"Ẩm thực\",\"Phiêu lưu\"]");
        assertThat(savedProfile.getTravelStyle()).isEqualTo(TravelStyle.ADVENTUROUS);
        assertThat(savedProfile.getBudgetLevel()).isEqualTo(BudgetLevel.MEDIUM);
        assertThat(savedProfile.getBudget()).isEqualByComparingTo("6000000");

        assertThat(userSettingsRepository.findByUserId(savedUser.getId())).isPresent();
        assertThat(authTokenRepository.findByUserAndTypeAndUsedAtIsNull(savedUser, TokenType.EMAIL_VERIFY)).isNotEmpty();
        verify(emailService).sendVerificationEmail(eq(email), anyString());
    }

    @Test
    @DisplayName("IT-02 (UC003/GBR-06): Luồng đăng nhập thất bại khi tài khoản chưa xác thực email")
    void shouldBlockSignInWhenEmailUnverified() throws Exception {
        User user = new User();
        user.setUsername("unverified_it02");
        user.setEmail("unverified.it02@vietmate.vn");
        user.setFullName("Unverified User");
        user.setPasswordHash(passwordEncoder.encode("Vietmate@123"));
        user.setRole(UserRole.TRAVELER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(false);
        userRepository.saveAndFlush(user);

        mockMvc.perform(post("/sign-in")
                        .with(csrf())
                        .param("username", "unverified.it02@vietmate.vn")
                        .param("password", "Vietmate@123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in?error=unverified&email=unverified.it02%40vietmate.vn"));
    }

    @Test
    @DisplayName("IT-03 (UC005): Luồng quên mật khẩu trả về thông báo trung tính khi yêu cầu")
    void shouldReturnNeutralMessageOnForgotPassword() throws Exception {
        User user = new User();
        user.setUsername("resetuser_it03");
        user.setEmail("reset.it03@vietmate.vn");
        user.setFullName("Reset User");
        user.setPasswordHash(passwordEncoder.encode("Vietmate@123"));
        user.setRole(UserRole.TRAVELER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        userRepository.saveAndFlush(user);

        mockMvc.perform(post("/forgot-password")
                        .with(csrf())
                        .param("email", "reset.it03@vietmate.vn"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/forgot-password"))
                .andExpect(model().attribute("sent", true))
                .andExpect(model().attribute("email", "reset.it03@vietmate.vn"))
                .andExpect(content().string(containsString("Đã gửi liên kết khôi phục")))
                .andExpect(content().string(containsString("Nếu email này có trong hệ thống, chúng tôi đã gửi liên kết đặt lại mật khẩu")));

        assertThat(authTokenRepository.findByUserAndTypeAndUsedAtIsNull(user, TokenType.PASSWORD_RESET)).isNotEmpty();
        verify(emailService).sendPasswordResetEmail(eq("reset.it03@vietmate.vn"), anyString());
    }

    @Test
    @DisplayName("IT-04 (UC001 -> UC002 -> UC003 -> UC010): Đăng ký có hồ sơ -> Xác thực OTP -> Đăng nhập -> Xem hồ sơ đã lưu")
    void shouldCompleteFullRegistrationOtpVerificationSignInAndProfileView() throws Exception {
        String email = "traveler.it04@vietmate.vn";
        LocalDate dob = LocalDate.of(2002, 5, 15);

        // 1. Register with mandatory travel profile
        mockMvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "Phạm Minh Tuấn")
                        .param("username", "tuan.pham.it04")
                        .param("email", email)
                        .param("password", "Vietmate2026")
                        .param("confirmPassword", "Vietmate2026")
                        .param("dateOfBirth", dob.toString())
                        .param("gender", "MALE")
                        .param("interests", "Núi rừng", "Văn hóa")
                        .param("travelStyle", "BALANCED")
                        .param("budgetLevel", "HIGH")
                        .param("budget", "12000000")
                        .param("agreeTerms", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/verify-email?email=*"));

        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendVerificationEmail(eq(email), otpCaptor.capture());
        String rawOtp = otpCaptor.getValue();
        assertThat(rawOtp).matches("^[0-9]{6}$");

        // 2. Verify email with the captured 6-digit OTP
        mockMvc.perform(post("/verify-email")
                        .with(csrf())
                        .param("email", email)
                        .param("code", rawOtp))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in?verified=true"));

        User verifiedUser = userRepository.findByEmail(email).orElseThrow();
        assertThat(verifiedUser.isEmailVerified()).isTrue();
        assertThat(authTokenRepository.findByUserAndTypeAndUsedAtIsNull(verifiedUser, TokenType.EMAIL_VERIFY)).isEmpty();

        // 3. Sign in with the verified account
        mockMvc.perform(post("/sign-in")
                        .with(csrf())
                        .param("username", email)
                        .param("password", "Vietmate2026"))
                .andExpect(status().is3xxRedirection());

        // 4. View My Profile and assert registered travel profile fields render
        mockMvc.perform(get("/account/profile")
                        .with(user(email).roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/my-profile"))
                .andExpect(content().string(containsString("Phạm Minh Tuấn")))
                .andExpect(content().string(containsString("Núi rừng")))
                .andExpect(content().string(containsString("Văn hóa")));
    }

    @Test
    @DisplayName("IT-05 (UC005 -> UC003): Quên mật khẩu -> Đặt lại bằng token hợp lệ -> Đăng nhập bằng mật khẩu mới")
    void shouldResetPasswordViaCapturedTokenAndAllowSignInWithNewPassword() throws Exception {
        String email = "resetflow.it05@vietmate.vn";
        User user = new User();
        user.setUsername("resetflow_it05");
        user.setEmail(email);
        user.setFullName("Lê Hoàng Nam");
        user.setPasswordHash(passwordEncoder.encode("OldPass123"));
        user.setRole(UserRole.TRAVELER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        user.setFailedLoginCount(3);
        userRepository.saveAndFlush(user);

        // 1. Request password reset link
        mockMvc.perform(post("/forgot-password")
                        .with(csrf())
                        .param("email", email))
                .andExpect(status().isOk())
                .andExpect(model().attribute("sent", true));

        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendPasswordResetEmail(eq(email), linkCaptor.capture());
        String query = URI.create(linkCaptor.getValue()).getQuery();
        String rawToken = query.substring(query.indexOf("token=") + 6);

        // 2. Open reset form with valid token
        mockMvc.perform(get("/reset-password").param("token", rawToken))
                .andExpect(status().isOk())
                .andExpect(model().attribute("expired", false));

        // 3. Submit new password
        mockMvc.perform(post("/reset-password")
                        .with(csrf())
                        .param("token", rawToken)
                        .param("password", "NewPass2026")
                        .param("confirmPassword", "NewPass2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in?reset_success=true"));

        User updated = userRepository.findByEmail(email).orElseThrow();
        assertThat(passwordEncoder.matches("NewPass2026", updated.getPasswordHash())).isTrue();
        assertThat(updated.getFailedLoginCount()).isZero();
        List<AuthToken> unusedTokens = authTokenRepository.findByUserAndTypeAndUsedAtIsNull(updated, TokenType.PASSWORD_RESET);
        assertThat(unusedTokens).isEmpty();

        // 4. Re-using the same token renders expired state
        mockMvc.perform(get("/reset-password").param("token", rawToken))
                .andExpect(status().isOk())
                .andExpect(model().attribute("expired", true));

        // 5. Sign in succeeds with new password
        mockMvc.perform(post("/sign-in")
                        .with(csrf())
                        .param("username", email)
                        .param("password", "NewPass2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/*"));
    }

    @Test
    @DisplayName("IT-06 (UC011, UC012, UC013): Cập nhật hồ sơ cá nhân & sở thích du lịch và đổi mật khẩu thành công")
    void shouldUpdateProfileAndChangePasswordEndToEnd() throws Exception {
        String email = "profile.it06@vietmate.vn";
        User user = new User();
        user.setUsername("profile_it06");
        user.setEmail(email);
        user.setFullName("Vũ Thu Hà");
        user.setPasswordHash(passwordEncoder.encode("CurrentPass1"));
        user.setRole(UserRole.TRAVELER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        userRepository.saveAndFlush(user);

        LocalDate newDob = LocalDate.now().minusYears(25);

        // 1. Update personal info + travel preferences (UC011, UC012)
        mockMvc.perform(post("/account/profile/edit")
                        .with(user(email).roles("TRAVELER"))
                        .with(csrf())
                        .param("fullName", "Vũ Thu Hà (Đã cập nhật)")
                        .param("phoneNumber", "+84912345678")
                        .param("dateOfBirth", newDob.toString())
                        .param("gender", "FEMALE")
                        .param("bio", "Yêu thích khám phá vùng cao Tây Bắc")
                        .param("specialNeeds", "Ăn chay thanh đạm")
                        .param("budgetLevel", "MEDIUM")
                        .param("budget", "4500000")
                        .param("travelStyle", "RELAXED")
                        .param("interests", "Ẩm thực", "Nghỉ dưỡng"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account/profile"));

        User updatedUser = userRepository.findByEmail(email).orElseThrow();
        assertThat(updatedUser.getFullName()).isEqualTo("Vũ Thu Hà (Đã cập nhật)");
        assertThat(updatedUser.getPhoneNumber()).isEqualTo("0912345678");

        TravelProfile updatedProfile = travelProfileRepository.findByUserId(updatedUser.getId()).orElseThrow();
        assertThat(updatedProfile.getAge()).isEqualTo((byte) 25);
        assertThat(updatedProfile.getSpecialNeeds()).isEqualTo("Ăn chay thanh đạm");
        assertThat(updatedProfile.getBudget()).isEqualByComparingTo("4500000");
        assertThat(updatedProfile.getInterests()).contains("Ẩm thực", "Nghỉ dưỡng");

        // 2. Change password (UC013)
        mockMvc.perform(post("/account/password")
                        .with(user(email).roles("TRAVELER"))
                        .with(csrf())
                        .param("currentPassword", "CurrentPass1")
                        .param("newPassword", "UpdatedPass9")
                        .param("confirmPassword", "UpdatedPass9"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/account/password"))
                .andExpect(flash().attributeExists("successMessage"));

        User afterPwChange = userRepository.findByEmail(email).orElseThrow();
        assertThat(passwordEncoder.matches("UpdatedPass9", afterPwChange.getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("IT-07 (UC016, UC003, GBR-11): Chặn chủ chuyến chưa hoàn thành vô hiệu hóa; thành viên thường vô hiệu hóa và kích hoạt lại")
    void shouldEnforceTripOwnerBlockAndAllowMemberDeactivateThenReactivate() throws Exception {
        // 1. Seed owner of UPCOMING trip (vietmate.contact+an@gmail.com -> Trip 3 UPCOMING) is blocked from deactivating (GBR-11)
        mockMvc.perform(get("/account/deactivate")
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("blocked", true));

        // 2. Newly created member without unfinished owned trips can deactivate and reactivate
        String email = "member.it07@vietmate.vn";
        User member = new User();
        member.setUsername("member_it07");
        member.setEmail(email);
        member.setFullName("Đỗ Gia Huy");
        member.setPasswordHash(passwordEncoder.encode("Vietmate@123"));
        member.setRole(UserRole.TRAVELER);
        member.setStatus(UserStatus.ACTIVE);
        member.setEmailVerified(true);
        userRepository.saveAndFlush(member);

        mockMvc.perform(post("/account/deactivate")
                        .with(user(email).roles("TRAVELER"))
                        .with(csrf())
                        .param("password", "Vietmate@123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in?deactivated"));

        User deactivated = userRepository.findByEmail(email).orElseThrow();
        assertThat(deactivated.getStatus()).isEqualTo(UserStatus.DEACTIVATED);
        assertThat(deactivated.getDeactivatedAt()).isNotNull();

        // 3. Signing in while DEACTIVATED grants ROLE_DEACTIVATED, and sign-in lands on the home page; DeactivatedAccountFilter sends other pages to /reactivate
        MvcResult loginRes = mockMvc.perform(post("/sign-in")
                        .with(csrf())
                        .param("username", email)
                        .param("password", "Vietmate@123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andReturn();

        MockHttpSession deactivatedSession = (MockHttpSession) loginRes.getRequest().getSession(false);
        assertThat(deactivatedSession).isNotNull();

        mockMvc.perform(get("/discover").session(deactivatedSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/reactivate"));

        // 4. Confirming reactivation restores ACTIVE status
        mockMvc.perform(post("/reactivate")
                        .session(deactivatedSession)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"));

        User reactivated = userRepository.findByEmail(email).orElseThrow();
        assertThat(reactivated.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(reactivated.getDeactivatedAt()).isNull();
    }

    @Test
    @DisplayName("IT-08 (UC014, UC019): Cài đặt quyền riêng tư PRIVATE ẩn thông tin cá nhân khi người dùng khác xem hồ sơ")
    void shouldApplyPrivacySettingsWhenAnotherUserViewsPublicProfile() throws Exception {
        User target = new User();
        target.setUsername("target_it08");
        target.setEmail("target.it08@vietmate.vn");
        target.setFullName("Ngô Bảo Châu");
        target.setPhoneNumber("0988777666");
        target.setPasswordHash(passwordEncoder.encode("Vietmate@123"));
        target.setRole(UserRole.TRAVELER);
        target.setStatus(UserStatus.ACTIVE);
        target.setEmailVerified(true);
        userRepository.saveAndFlush(target);

        TravelProfile tp = new TravelProfile();
        tp.setUser(target);
        tp.setDateOfBirth(LocalDate.of(1999, 8, 20));
        tp.setAge((byte) 27);
        tp.setBio("Bio bí mật chỉ hiển thị khi công khai");
        travelProfileRepository.saveAndFlush(tp);

        userSettingsRepository.saveAndFlush(new UserSettings(target.getId()));

        // 1. Target switches profile visibility to PRIVATE via POST /settings/privacy (UC014)
        mockMvc.perform(post("/settings/privacy")
                        .with(user(target.getEmail()).roles("TRAVELER"))
                        .with(csrf())
                        .param("profileVisibility", "PRIVATE")
                        .param("showPhoneNumber", "false")
                        .param("showDateOfBirth", "false")
                        .param("showPastTrips", "false")
                        .param("invitePermission", "NOBODY"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings?tab=privacy"));

        UserSettings savedSettings = userSettingsRepository.findByUserId(target.getId()).orElseThrow();
        assertThat(savedSettings.getProfileVisibility()).isEqualTo(ProfileVisibility.PRIVATE);

        // 2. Another traveler (vietmate.contact+an@gmail.com) views /users/{id} -> phone number & secret bio are hidden (UC019)
        mockMvc.perform(get("/users/{id}", target.getId())
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("account/public-profile"))
                .andExpect(content().string(containsString("Ngô Bảo Châu")))
                .andExpect(content().string(not(containsString("0988777666"))))
                .andExpect(content().string(not(containsString("Bio bí mật chỉ hiển thị khi công khai"))));
    }
}
