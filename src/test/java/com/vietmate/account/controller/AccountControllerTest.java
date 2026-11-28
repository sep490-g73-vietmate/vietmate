package com.vietmate.account.controller;

import com.vietmate.account.entity.BudgetLevel;
import com.vietmate.account.entity.Gender;
import com.vietmate.account.entity.TravelProfile;
import com.vietmate.account.entity.TravelStyle;
import com.vietmate.account.service.impl.AuthServiceImpl;
import com.vietmate.common.mail.EmailService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private com.vietmate.account.repository.UserRepository userRepository;

    @Autowired
    private com.vietmate.account.repository.TravelProfileRepository travelProfileRepository;

    @Autowired
    private com.vietmate.account.repository.AuthTokenRepository authTokenRepository;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @MockitoBean
    private EmailService emailService;

    @Test
    @DisplayName("GET /sign-in trả về view account/sign-in với đầy đủ base layout và design tokens")
    void testLoginPageRenders() throws Exception {
        mockMvc.perform(get("/sign-in"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/sign-in"))
                .andExpect(content().string(containsString("<title>Đăng nhập - VietMate</title>")))
                .andExpect(content().string(containsString("/css/style.css")))
                .andExpect(content().string(containsString("Be+Vietnam+Pro")))
                .andExpect(content().string(containsString("VietMate")))
                .andExpect(content().string(containsString("Khám phá chuyến đi")))
                .andExpect(content().string(containsString("Trang chủ")))
                .andExpect(content().string(containsString("Đăng nhập")))
                .andExpect(content().string(containsString("Đăng ký")))
                .andExpect(content().string(containsString("/register")))
                .andExpect(content().string(containsString("Chào mừng trở lại")))
                .andExpect(content().string(containsString("ten.ban@gmail.com")))
                .andExpect(content().string(containsString("Quên mật khẩu?")))
                .andExpect(content().string(containsString("Ghi nhớ đăng nhập trên thiết bị này")))
                .andExpect(content().string(not(containsString("Tiếp tục với Google"))))
                .andExpect(content().string(not(containsString("Bảo mật SSL 256-bit"))))
                .andExpect(content().string(not(containsString("Hỗ trợ 24/7"))))
                .andExpect(content().string(containsString("© 2026 VietMate")))
                // Terms of Use page linked from the footer (supervisor 26/11)
                .andExpect(content().string(containsString("/terms")));
    }

    @Test
    @DisplayName("GET / trả về trang chủ SCR-01 (common/landing)")
    void testRootShowsLandingPage() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("common/landing"));
    }

    @Test
    @DisplayName("GET /css/style.css trả về file static CSS với HTTP 200")
    void testStaticCssAccessible() throws Exception {
        mockMvc.perform(get("/css/style.css"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("--vm-primary: #2563eb")));
    }

    @Test
    @DisplayName("GET /register trả về view account/register có đầy đủ thông tin tài khoản và hồ sơ du lịch bắt buộc")
    void testRegisterPageRenders() throws Exception {
        mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/register"))
                .andExpect(content().string(containsString("Tạo tài khoản VietMate")))
                .andExpect(content().string(containsString("KHÁM PHÁ VIỆT NAM")))
                .andExpect(content().string(containsString("HỌ VÀ TÊN")))
                .andExpect(content().string(not(containsString("TÊN ĐĂNG NHẬP"))))
                .andExpect(content().string(containsString("TÊN TÀI KHOẢN")))
                .andExpect(content().string(containsString("EMAIL")))
                .andExpect(content().string(containsString("MẬT KHẨU")))
                .andExpect(content().string(containsString("Ít nhất 8 ký tự, bao gồm chữ cái và chữ số")))
                .andExpect(content().string(containsString("XÁC NHẬN MẬT KHẨU")))
                .andExpect(content().string(containsString("Hồ sơ du lịch của bạn")))
                .andExpect(content().string(containsString("NGÀY SINH")))
                .andExpect(content().string(containsString("GIỚI TÍNH")))
                .andExpect(content().string(containsString("PHONG CÁCH DU LỊCH")))
                .andExpect(content().string(containsString("NGÂN SÁCH CỦA BẠN CHO MỘT CHUYẾN")))
                .andExpect(content().string(containsString("SỞ THÍCH DU LỊCH")))
                .andExpect(content().string(containsString("Điều khoản sử dụng")))
                .andExpect(content().string(containsString("/terms")))
                .andExpect(content().string(not(containsString("Lập nhóm không giới hạn"))))
                .andExpect(content().string(not(containsString("Bảo mật SSL 256-bit"))))
                .andExpect(content().string(containsString("Đăng ký →")));
    }

    @Test
    @DisplayName("GET /verify-email trả về view account/verify-email khớp Figma Node 23:654")
    void testVerifyEmailPageRenders() throws Exception {
        mockMvc.perform(get("/verify-email").param("email", "test@vietmate.vn"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/verify-email"))
                .andExpect(content().string(containsString("BẢO MẬT TÀI KHOẢN")))
                .andExpect(content().string(containsString("Xác thực email")))
                .andExpect(content().string(containsString("test@vietmate.vn")))
                .andExpect(content().string(containsString("Mã có hiệu lực trong:")))
                .andExpect(content().string(containsString("Chưa nhận được mã?")))
                .andExpect(content().string(containsString("Gửi lại mã")))
                .andExpect(content().string(containsString("Quay lại đăng ký")))
                .andExpect(content().string(not(containsString("Bảo mật SSL 256-bit"))))
                .andExpect(content().string(not(containsString("Hỗ trợ 24/7"))));
    }

    @Test
    @DisplayName("POST /register không có CSRF token bị chặn với HTTP 403 (BR-CSRF)")
    void testRegisterPostWithoutCsrfBlocked() throws Exception {
        mockMvc.perform(post("/register")
                        .param("fullName", "Test User")
                        .param("username", "test.user")
                        .param("email", "test@vietmate.vn")
                        .param("password", "Pass1234")
                        .param("confirmPassword", "Pass1234")
                        .param("agreeTerms", "true"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /register bỏ trống tài khoản và hồ sơ du lịch hiển thị lỗi validate dưới từng ô")
    void testRegisterValidationErrors() throws Exception {
        mockMvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "")
                        .param("username", "")
                        .param("email", "invalid-email")
                        .param("password", "weak")
                        .param("confirmPassword", "other")
                        .param("agreeTerms", "false"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/register"))
                .andExpect(model().hasErrors())
                .andExpect(model().attributeHasFieldErrors("registerRequest", "fullName"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "email"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "password"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "confirmPassword"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "dateOfBirth"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "gender"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "interests"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "travelStyle"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "budget"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "agreeTerms"));
    }

    @Test
    @DisplayName("W9-3.2: POST /register với ngày sinh ở tương lai báo lỗi dưới ô dateOfBirth")
    void shouldRejectRegisterPostWhenDateOfBirthInFuture() throws Exception {
        mockMvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "Nguyễn Văn Tương Lai")
                        .param("username", "nguyentuonglai")
                        .param("email", "future.dob@vietmate.vn")
                        .param("password", "vietmate123")
                        .param("confirmPassword", "vietmate123")
                        .param("dateOfBirth", LocalDate.now().plusDays(5).toString())
                        .param("gender", "MALE")
                        .param("interests", "Biển", "Ẩm thực")
                        .param("travelStyle", "BALANCED")
                        .param("budgetLevel", "MEDIUM")
                        .param("budget", "4000000")
                        .param("agreeTerms", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/register"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "dateOfBirth"))
                .andExpect(content().string(containsString("Ngày sinh không được ở tương lai.")));
    }

    @Test
    @DisplayName("W9-3.2: POST /register đầy đủ hồ sơ du lịch lưu thành công vào travel_profiles và chuyển hướng /verify-email")
    void shouldRegisterWithMandatoryTravelProfileAndPersistAllFields() throws Exception {
        String email = "w932.profile@vietmate.vn";
        LocalDate dob = LocalDate.now().minusYears(24);

        mockMvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "Lê Minh Châu")
                        .param("username", "le.minh.chau")
                        .param("email", email)
                        .param("password", "Vietmate123")
                        .param("confirmPassword", "Vietmate123")
                        .param("dateOfBirth", dob.toString())
                        .param("gender", "FEMALE")
                        .param("interests", "Biển", "Cà phê")
                        .param("travelStyle", "RELAXED")
                        .param("budgetLevel", "HIGH")
                        .param("budget", "8500000")
                        .param("agreeTerms", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/verify-email?email=*"));

        com.vietmate.account.entity.User savedUser = userRepository.findByEmail(email).orElseThrow();
        TravelProfile savedProfile = travelProfileRepository.findByUserId(savedUser.getId()).orElseThrow();
        assertThat(savedProfile.getDateOfBirth()).isEqualTo(dob);
        assertThat(savedProfile.getAge()).isEqualTo((byte) 24);
        assertThat(savedProfile.getGender()).isEqualTo(Gender.FEMALE);
        assertThat(savedProfile.getInterests()).isEqualTo("[\"Biển\",\"Cà phê\"]");
        assertThat(savedProfile.getTravelStyle()).isEqualTo(TravelStyle.RELAXED);
        assertThat(savedProfile.getBudgetLevel()).isEqualTo(BudgetLevel.HIGH);
        assertThat(savedProfile.getBudget()).isEqualByComparingTo("8500000");
    }

    @Test
    @DisplayName("DEF-33 (TC-ACC-001): POST /register với email không có đuôi domain (ví dụ abc@gmail) bị từ chối với lỗi định dạng email")
    void shouldRejectRegisterWhenEmailHasNoDomainExtension() throws Exception {
        mockMvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "Nguyễn Văn Test")
                        .param("username", "test.nodomain")
                        .param("email", "abc@gmail")
                        .param("password", "Vietmate123")
                        .param("confirmPassword", "Vietmate123")
                        .param("dateOfBirth", "2000-01-01")
                        .param("gender", "MALE")
                        .param("interests", "Biển")
                        .param("travelStyle", "BALANCED")
                        .param("budgetLevel", "MEDIUM")
                        .param("budget", "5000000")
                        .param("agreeTerms", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/register"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "email"));
    }

    @Test
    @DisplayName("DEF-30 (UC001): POST /register khi không gửi được email xác thực thì vẫn lưu tài khoản và chuyển hướng /verify-email kèm thông báo lỗi MSG26")
    void shouldKeepAccountAndShowMsg26WhenVerificationEmailFailsToSend() throws Exception {
        String email = "def30.nomail@vietmate.vn";
        LocalDate dob = LocalDate.now().minusYears(22);

        mockMvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "Trần DEF30")
                        .param("username", "tran.def30")
                        .param("email", email)
                        .param("password", "Vietmate123")
                        .param("confirmPassword", "Vietmate123")
                        .param("dateOfBirth", dob.toString())
                        .param("gender", "MALE")
                        .param("interests", "Biển")
                        .param("travelStyle", "BALANCED")
                        .param("budgetLevel", "MEDIUM")
                        .param("budget", "5000000")
                        .param("agreeTerms", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/verify-email?email=*"))
                .andExpect(flash().attribute("errorMessage", AuthServiceImpl.MSG26))
                .andExpect(result -> assertThat(result.getFlashMap().containsKey("infoMessage")).isFalse());

        // Xác nhận tài khoản vẫn được tạo trong DB
        assertThat(userRepository.existsByEmail(email)).isTrue();
    }

    @Test
    @DisplayName("POST /register với tên tài khoản đã tồn tại hiển thị MSG11 dưới ô tên tài khoản (UC001)")
    void testRegisterDuplicateUsernameShowsMsg11() throws Exception {
        mockMvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "Nguyễn Văn Trùng")
                        .param("username", "an.nguyen")
                        .param("email", "brandnew.unique@vietmate.vn")
                        .param("password", "vietmate123")
                        .param("confirmPassword", "vietmate123")
                        .param("dateOfBirth", "2002-05-15")
                        .param("gender", "MALE")
                        .param("interests", "Biển")
                        .param("travelStyle", "BALANCED")
                        .param("budgetLevel", "MEDIUM")
                        .param("budget", "5000000")
                        .param("agreeTerms", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/register"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "username"))
                .andExpect(content().string(containsString(AuthServiceImpl.MSG11)));
    }

    @Test
    @DisplayName("POST /register với mật khẩu thiếu chữ số hiển thị MSG12 dưới ô password (UC001)")
    void testRegisterWeakPasswordShowsMsg12() throws Exception {
        mockMvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "Nguyễn Văn Yếu")
                        .param("username", "nguyenvanyeu")
                        .param("email", "weakpw.unique@vietmate.vn")
                        .param("password", "onlyletters")
                        .param("confirmPassword", "onlyletters")
                        .param("dateOfBirth", "2002-05-15")
                        .param("gender", "MALE")
                        .param("interests", "Biển")
                        .param("travelStyle", "BALANCED")
                        .param("budgetLevel", "MEDIUM")
                        .param("budget", "5000000")
                        .param("agreeTerms", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/register"))
                .andExpect(model().attributeHasFieldErrors("registerRequest", "password"))
                .andExpect(content().string(containsString(AuthServiceImpl.MSG12)));
    }

    @Test
    @DisplayName("POST /verify-email với mã không đủ 6 chữ số báo lỗi validate")
    void testVerifyEmailInvalidCodeValidation() throws Exception {
        mockMvc.perform(post("/verify-email")
                        .with(csrf())
                        .param("email", "test@vietmate.vn")
                        .param("code", "123"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/verify-email"))
                .andExpect(model().attribute("errorMessage", containsString("6 chữ số")));
    }

    @Test
    @DisplayName("POST /verify-email với mã OTP sai hiển thị MSG15 kèm số lần thử còn lại (UC002)")
    void testVerifyEmailWrongOtpShowsMsg15() throws Exception {
        com.vietmate.account.entity.User u = new com.vietmate.account.entity.User();
        u.setEmail("otp_msg15@vietmate.vn");
        u.setUsername("otp_msg15");
        u.setFullName("OTP Msg15 User");
        u.setPasswordHash(passwordEncoder.encode("vietmate123"));
        u.setRole(com.vietmate.account.entity.UserRole.TRAVELER);
        u.setStatus(com.vietmate.account.entity.UserStatus.ACTIVE);
        u.setEmailVerified(false);
        u = userRepository.save(u);

        com.vietmate.account.entity.AuthToken token = new com.vietmate.account.entity.AuthToken(
                u,
                com.vietmate.account.entity.TokenType.EMAIL_VERIFY,
                com.vietmate.common.util.TokenUtil.sha256Hex("654321"),
                java.time.LocalDateTime.now().plusMinutes(15)
        );
        authTokenRepository.save(token);

        mockMvc.perform(post("/verify-email")
                        .with(csrf())
                        .param("email", "otp_msg15@vietmate.vn")
                        .param("code", "111111"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/verify-email"))
                .andExpect(model().attribute("errorMessage", "Mã xác thực không đúng. Bạn còn 4 lần thử."))
                .andExpect(content().string(containsString("Mã xác thực không đúng. Bạn còn 4 lần thử.")));
    }

    @Test
    @DisplayName("Truy cập /dashboard khi chưa đăng nhập bị chuyển hướng về /sign-in")
    void testDashboardRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }

    @Test
    @DisplayName("POST /sign-in với mật khẩu sai báo lỗi chung bad_credentials (BR-07)")
    void testLoginBadCredentials() throws Exception {
        mockMvc.perform(post("/sign-in")
                        .with(csrf())
                        .param("username", "nonexistent@vietmate.vn")
                        .param("password", "WrongPassword123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in?error=bad_credentials"));
    }

    @Test
    @DisplayName("POST /sign-in thành công với USER chuyển hướng tới Khám phá chuyến đi (W09-3.1) và có remember-me")
    void testLoginSuccessUser() throws Exception {
        String email = "active_traveler@vietmate.vn";
        if (userRepository.findByEmail(email).isEmpty()) {
            com.vietmate.account.entity.User u = new com.vietmate.account.entity.User();
            u.setEmail(email);
            u.setUsername("active_traveler");
            u.setFullName("Active Traveler");
            u.setPasswordHash(passwordEncoder.encode("Secret123!"));
            u.setRole(com.vietmate.account.entity.UserRole.TRAVELER);
            u.setStatus(com.vietmate.account.entity.UserStatus.ACTIVE);
            u.setEmailVerified(true);
            userRepository.save(u);
        }

        mockMvc.perform(post("/sign-in")
                        .with(csrf())
                        .param("username", email)
                        .param("password", "Secret123!")
                        .param("remember-me", "on"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andExpect(cookie().exists("remember-me"));
    }

    @Test
    @DisplayName("POST /sign-in thành công với ADMIN chuyển hướng tới /admin (BR-06)")
    void testLoginSuccessAdmin() throws Exception {
        String email = "admin_user@vietmate.vn";
        if (userRepository.findByEmail(email).isEmpty()) {
            com.vietmate.account.entity.User u = new com.vietmate.account.entity.User();
            u.setEmail(email);
            u.setUsername("admin_user");
            u.setFullName("Administrator");
            u.setPasswordHash(passwordEncoder.encode("AdminSecret123!"));
            u.setRole(com.vietmate.account.entity.UserRole.ADMIN);
            u.setStatus(com.vietmate.account.entity.UserStatus.ACTIVE);
            u.setEmailVerified(true);
            userRepository.save(u);
        }

        mockMvc.perform(post("/sign-in")
                        .with(csrf())
                        .param("username", email)
                        .param("password", "AdminSecret123!"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin"));
    }

    @Test
    @DisplayName("POST /sign-in với tài khoản chưa xác thực email chuyển hướng error=unverified (BR-03 & BR-07)")
    void testLoginUnverifiedAccount() throws Exception {
        String email = "unverified_test@vietmate.vn";
        if (userRepository.findByEmail(email).isEmpty()) {
            com.vietmate.account.entity.User u = new com.vietmate.account.entity.User();
            u.setEmail(email);
            u.setUsername("unverified_test");
            u.setFullName("Unverified User");
            u.setPasswordHash(passwordEncoder.encode("Secret123!"));
            u.setRole(com.vietmate.account.entity.UserRole.TRAVELER);
            u.setStatus(com.vietmate.account.entity.UserStatus.ACTIVE);
            u.setEmailVerified(false);
            userRepository.save(u);
        }

        mockMvc.perform(post("/sign-in")
                        .with(csrf())
                        .param("username", email)
                        .param("password", "Secret123!"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/sign-in?error=unverified&email=*"));
    }

    @Test
    @DisplayName("POST /logout kèm CSRF hủy phiên và chuyển hướng về /sign-in?logout (BR-08)")
    void testLogoutSuccess() throws Exception {
        mockMvc.perform(post("/logout")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in?logout"));
    }

    @Test
    @DisplayName("GET /forgot-password trả về view account/forgot-password (Frame 62:269)")
    void testForgotPasswordPageRenders() throws Exception {
        mockMvc.perform(get("/forgot-password"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/forgot-password"))
                .andExpect(content().string(containsString("Quên mật khẩu?")))
                .andExpect(content().string(containsString("EMAIL TÀI KHOẢN")))
                .andExpect(content().string(containsString("Gửi liên kết xác thực")))
                .andExpect(content().string(not(containsString("Bảo mật SSL 256-bit"))))
                .andExpect(content().string(not(containsString("Liên kết mã hóa an toàn"))))
                .andExpect(content().string(not(containsString("Hỗ trợ 24/7"))));
    }

    @Test
    @DisplayName("POST /forgot-password trả về thông báo trung tính (Frame 62:400)")
    void testHandleForgotPasswordSuccess() throws Exception {
        mockMvc.perform(post("/forgot-password")
                        .with(csrf())
                        .param("email", "vietmate.contact+an@gmail.com"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/forgot-password"))
                .andExpect(content().string(containsString("Đã gửi liên kết khôi phục")))
                .andExpect(content().string(containsString("Nếu email này có trong hệ thống, chúng tôi đã gửi liên kết đặt lại mật khẩu")));
    }

    @Test
    @DisplayName("GET /reset-password không có token hoặc token sai trả về màn Liên kết không còn hiệu lực (Frame 62:604)")
    void testResetPasswordPageWithInvalidTokenShowsExpired() throws Exception {
        mockMvc.perform(get("/reset-password").param("token", "invalid_random_token_123"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/reset-password"))
                .andExpect(content().string(containsString("Liên kết không còn hiệu lực")))
                .andExpect(content().string(containsString("Gửi lại liên kết")))
                .andExpect(content().string(not(containsString("Bảo mật SSL 256-bit"))))
                .andExpect(content().string(not(containsString("Liên kết mã hóa an toàn"))))
                .andExpect(content().string(not(containsString("Hỗ trợ 24/7"))));
    }

    @Test
    @DisplayName("GET /reset-password với token hợp lệ trả về form Đặt lại mật khẩu (Frame 62:486)")
    void testResetPasswordPageWithValidTokenShowsForm() throws Exception {
        com.vietmate.account.entity.User user = userRepository.findByEmail("vietmate.contact+an@gmail.com").orElseThrow();
        String rawToken = "valid_token_" + java.util.UUID.randomUUID();
        String tokenHash = com.vietmate.common.util.TokenUtil.sha256Hex(rawToken);

        com.vietmate.account.entity.AuthToken token = new com.vietmate.account.entity.AuthToken(
                user,
                com.vietmate.account.entity.TokenType.PASSWORD_RESET,
                tokenHash,
                java.time.LocalDateTime.now().plusMinutes(30)
        );
        authTokenRepository.save(token);

        mockMvc.perform(get("/reset-password").param("token", rawToken))
                .andExpect(status().isOk())
                .andExpect(view().name("account/reset-password"))
                .andExpect(content().string(containsString("Đặt lại mật khẩu")))
                .andExpect(content().string(containsString("MẬT KHẨU MỚI")))
                .andExpect(content().string(containsString("XÁC NHẬN MẬT KHẨU MỚI")));
    }

    @Test
    @DisplayName("POST /reset-password thành công cập nhật mật khẩu và chuyển hướng /sign-in?reset_success=true")
    void testResetPasswordSubmitSuccess() throws Exception {
        com.vietmate.account.entity.User user = userRepository.findByEmail("vietmate.contact+an@gmail.com").orElseThrow();
        String rawToken = "submit_token_" + java.util.UUID.randomUUID();
        String tokenHash = com.vietmate.common.util.TokenUtil.sha256Hex(rawToken);

        com.vietmate.account.entity.AuthToken token = new com.vietmate.account.entity.AuthToken(
                user,
                com.vietmate.account.entity.TokenType.PASSWORD_RESET,
                tokenHash,
                java.time.LocalDateTime.now().plusMinutes(30)
        );
        authTokenRepository.save(token);

        mockMvc.perform(post("/reset-password")
                        .with(csrf())
                        .param("token", rawToken)
                        .param("password", "BrandNewPass@123")
                        .param("confirmPassword", "BrandNewPass@123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in?reset_success=true"));
    }

    @Test
    @DisplayName("GET /users/{id} chưa đăng nhập chuyển hướng đến đăng nhập (UC019: Traveler đã đăng nhập)")
    void testViewProfileRequiresLogin() throws Exception {
        mockMvc.perform(get("/users/3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/sign-in"));
    }
}
