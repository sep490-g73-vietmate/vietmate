package com.vietmate.account.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.mock.web.MockMultipartFile;

@SpringBootTest
@AutoConfigureMockMvc
class AccountControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private com.vietmate.account.repository.UserRepository userRepository;

    @Autowired
    private com.vietmate.account.repository.AuthTokenRepository authTokenRepository;

    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("GET /sign-in trả về view account/sign-in với đầy đủ base layout và design tokens")
    void testLoginPageRenders() throws Exception {
        mockMvc.perform(get("/sign-in"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/sign-in"))
                // Kiểm tra head fragment
                .andExpect(content().string(containsString("<title>Đăng nhập - VietMate</title>")))
                .andExpect(content().string(containsString("/css/style.css")))
                .andExpect(content().string(containsString("Be+Vietnam+Pro")))
                // Kiểm tra header fragment (guest mode)
                .andExpect(content().string(containsString("VietMate")))
                .andExpect(content().string(containsString("Khám phá chuyến đi")))
                .andExpect(content().string(containsString("Trang chủ")))
                .andExpect(content().string(containsString("Đăng nhập")))
                .andExpect(content().string(containsString("Đăng ký")))
                .andExpect(content().string(containsString("/register")))
                // Kiểm tra card đăng nhập theo Figma SCR-04
                .andExpect(content().string(containsString("Chào mừng trở lại")))
                .andExpect(content().string(containsString("traveler@vietmate.vn")))
                .andExpect(content().string(containsString("Quên mật khẩu?")))
                .andExpect(content().string(containsString("Ghi nhớ đăng nhập trên thiết bị này")))
                .andExpect(content().string(containsString("Tiếp tục với Google")))
                .andExpect(content().string(containsString("Bảo mật SSL 256-bit")))
                // Kiểm tra footer fragment
                .andExpect(content().string(containsString("© 2026 VietMate")))
                .andExpect(content().string(containsString("Điều khoản dịch vụ")))
                .andExpect(content().string(containsString("Chính sách bảo mật")))
                .andExpect(content().string(containsString("Hỗ trợ")));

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
    @DisplayName("GET /register trả về view account/register khớp Figma Node 23:457")
    void testRegisterPageRenders() throws Exception {
        mockMvc.perform(get("/register"))
                .andExpect(status().isOk())
                .andExpect(view().name("account/register"))
                .andExpect(content().string(containsString("Tạo tài khoản VietMate")))
                .andExpect(content().string(containsString("KHÁM PHÁ VIỆT NAM")))
                .andExpect(content().string(containsString("HỌ VÀ TÊN")))
                .andExpect(content().string(containsString("EMAIL")))
                .andExpect(content().string(containsString("MẬT KHẨU")))
                .andExpect(content().string(containsString("XÁC NHẬN MẬT KHẨU")))
                .andExpect(content().string(containsString("Điều khoản dịch vụ")))
                .andExpect(content().string(containsString("Chính sách quyền riêng tư")))
                .andExpect(content().string(containsString("Lập nhóm không giới hạn")))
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
                .andExpect(content().string(containsString("Quay lại đăng ký")));
    }

    @Test
    @DisplayName("POST /register không có CSRF token bị chặn với HTTP 403 (BR-CSRF)")
    void testRegisterPostWithoutCsrfBlocked() throws Exception {
        mockMvc.perform(post("/register")
                        .param("fullName", "Test User")
                        .param("email", "test@vietmate.vn")
                        .param("password", "Pass1234")
                        .param("confirmPassword", "Pass1234")
                        .param("agreeTerms", "true"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /register với dữ liệu không hợp lệ hiển thị lỗi validate dưới từng ô")
    void testRegisterValidationErrors() throws Exception {
        mockMvc.perform(post("/register")
                        .with(csrf())
                        .param("fullName", "")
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
                .andExpect(model().attributeHasFieldErrors("registerRequest", "agreeTerms"));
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
    @DisplayName("POST /sign-in thành công với USER chuyển hướng tới /dashboard (BR-06) và có remember-me")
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
                .andExpect(redirectedUrl("/dashboard"))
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
                .andExpect(content().string(containsString("Gửi liên kết xác thực")));
    }

    @Test
    @DisplayName("POST /forgot-password trả về thông báo trung tính (Frame 62:400)")
    void testHandleForgotPasswordSuccess() throws Exception {
        mockMvc.perform(post("/forgot-password")
                        .with(csrf())
                        .param("email", "an.nguyen@gmail.com"))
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
                .andExpect(content().string(containsString("Gửi lại liên kết")));
    }

    @Test
    @DisplayName("GET /reset-password với token hợp lệ trả về form Đặt lại mật khẩu (Frame 62:486)")
    void testResetPasswordPageWithValidTokenShowsForm() throws Exception {
        com.vietmate.account.entity.User user = userRepository.findByEmail("an.nguyen@gmail.com").orElseThrow();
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
        com.vietmate.account.entity.User user = userRepository.findByEmail("an.nguyen@gmail.com").orElseThrow();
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
