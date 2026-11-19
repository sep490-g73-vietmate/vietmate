package com.vietmate.account.service;

import com.vietmate.account.dto.RegisterRequest;
import com.vietmate.account.entity.*;
import com.vietmate.account.repository.AuthTokenRepository;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.repository.UserSettingsRepository;
import com.vietmate.account.service.impl.AuthServiceImpl;
import com.vietmate.common.mail.EmailService;
import com.vietmate.common.util.TokenUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private TravelProfileRepository travelProfileRepository;

    @Mock
    private UserSettingsRepository userSettingsRepository;

    @Mock
    private AuthTokenRepository authTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private EmailService emailService;

    @InjectMocks
    private AuthServiceImpl authService;

    private User sampleUser;

    @BeforeEach
    void setUp() {
        lenient().when(emailService.sendVerificationEmail(anyString(), anyString())).thenReturn(true);
        sampleUser = new User();
        sampleUser.setId(1L);
        sampleUser.setEmail("traveler@vietmate.vn");
        sampleUser.setUsername("traveler");
        sampleUser.setFullName("Nguyen Van A");
        sampleUser.setPasswordHash("hashed_pw");
        sampleUser.setRole(UserRole.TRAVELER);
        sampleUser.setStatus(UserStatus.ACTIVE);
        sampleUser.setEmailVerified(false);
    }

    private RegisterRequest buildValidRegisterRequest() {
        return new RegisterRequest(
                "Nguyen Van A",
                "Nguyen.Van.A",
                "traveler@vietmate.vn",
                "Password123",
                "Password123",
                LocalDate.now().minusYears(22),
                Gender.MALE,
                List.of("Biển", "Ẩm thực"),
                TravelStyle.BALANCED,
                BudgetLevel.MEDIUM,
                new BigDecimal("5000000"),
                true
        );
    }

    // ==========================================
    // 1. ĐĂNG KÝ KÈM HỒ SƠ BẮT BUỘC (UC001 / W9-3.2)
    // ==========================================

    @Test
    @DisplayName("Đăng ký thành công: lưu username, đầy đủ travel_profile (ngày sinh, tuổi, giới tính, sở thích JSON, phong cách, ngân sách), user_settings và token xác thực")
    void testRegisterSuccess() {
        RegisterRequest request = buildValidRegisterRequest();

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyen.van.a")).thenReturn(false);
        when(passwordEncoder.encode("Password123")).thenReturn("encoded_secret");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId(1L);
            return u;
        });

        User result = authService.register(request);

        assertThat(result).isNotNull();
        assertThat(result.getEmail()).isEqualTo("traveler@vietmate.vn");
        assertThat(result.getUsername()).isEqualTo("nguyen.van.a");
        assertThat(result.isEmailVerified()).isFalse();

        // Kiểm tra lưu đầy đủ travel_profile bắt buộc (W9-3.2) và user_settings
        ArgumentCaptor<TravelProfile> profileCaptor = ArgumentCaptor.forClass(TravelProfile.class);
        verify(travelProfileRepository, times(1)).save(profileCaptor.capture());
        TravelProfile savedProfile = profileCaptor.getValue();
        assertThat(savedProfile.getDateOfBirth()).isEqualTo(request.getDateOfBirth());
        assertThat(savedProfile.getAge()).isEqualTo((byte) 22);
        assertThat(savedProfile.getGender()).isEqualTo(Gender.MALE);
        assertThat(savedProfile.getInterests()).isEqualTo("[\"Biển\",\"Ẩm thực\"]");
        assertThat(savedProfile.getTravelStyle()).isEqualTo(TravelStyle.BALANCED);
        assertThat(savedProfile.getBudgetLevel()).isEqualTo(BudgetLevel.MEDIUM);
        assertThat(savedProfile.getBudget()).isEqualByComparingTo("5000000");

        verify(userSettingsRepository, times(1)).save(any(UserSettings.class));

        // Kiểm tra tạo AuthToken type EMAIL_VERIFY
        ArgumentCaptor<AuthToken> tokenCaptor = ArgumentCaptor.forClass(AuthToken.class);
        verify(authTokenRepository, times(1)).save(tokenCaptor.capture());
        AuthToken savedToken = tokenCaptor.getValue();
        assertThat(savedToken.getType()).isEqualTo(TokenType.EMAIL_VERIFY);
        assertThat(savedToken.getExpiresAt()).isAfter(LocalDateTime.now());
        assertThat(savedToken.getTokenHash()).isNotEmpty();

        verify(emailService, times(1)).sendVerificationEmail(eq("traveler@vietmate.vn"), anyString());
    }

    @Test
    @DisplayName("Đăng ký thành công với mật khẩu chữ thường + chữ số đúng SRS MSG12 (>= 8 ký tự gồm chữ và số)")
    void testRegisterLowercaseAndDigitsAllowedBySrsMsg12() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setFullName("Nguyen Van B");
        request.setUsername("nguyenvanb");
        request.setEmail("traveler2@vietmate.vn");
        request.setPassword("vietmate123");
        request.setConfirmPassword("vietmate123");

        when(userRepository.existsByEmail("traveler2@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyenvanb")).thenReturn(false);
        when(passwordEncoder.encode("vietmate123")).thenReturn("encoded_pw");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId(2L);
            return u;
        });

        User result = authService.register(request);
        assertThat(result.getUsername()).isEqualTo("nguyenvanb");
    }

    @Test
    @DisplayName("Đăng ký thất bại khi email đã trùng (MSG10)")
    void testRegisterDuplicateEmail() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setUsername("nguyenvana");

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AuthServiceImpl.MSG10);

        verify(userRepository, never()).save(any(User.class));
        verify(travelProfileRepository, never()).save(any(TravelProfile.class));
        verify(authTokenRepository, never()).save(any(AuthToken.class));
    }

    @Test
    @DisplayName("Đăng ký thất bại khi tên tài khoản đã được sử dụng (MSG11)")
    void testRegisterDuplicateUsername() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setUsername("an.nguyen");
        request.setEmail("newtraveler@vietmate.vn");

        when(userRepository.existsByEmail("newtraveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("an.nguyen")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AuthServiceImpl.MSG11);

        verify(userRepository, never()).save(any(User.class));
        verify(travelProfileRepository, never()).save(any(TravelProfile.class));
        verify(authTokenRepository, never()).save(any(AuthToken.class));
    }

    @Test
    @DisplayName("Đăng ký không nhập tên tài khoản: hệ thống tạo từ email, thêm số khi đã có người dùng")
    void testRegisterMakesHandleFromEmail() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setUsername("");
        request.setEmail("Trần.Bình+test@gmail.com");
        when(userRepository.existsByEmail(any())).thenReturn(false);
        when(userRepository.existsByUsername("tran.binh.test")).thenReturn(true);
        when(userRepository.existsByUsername("tran.binh.test2")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User result = authService.register(request);

        assertThat(result.getUsername()).isEqualTo("tran.binh.test2");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ab",
            "bad space",
            "user@name!"
    })
    @DisplayName("Đăng ký thất bại khi tên tài khoản nhập vào sai định dạng")
    void testRegisterInvalidUsernameFormat(String badUsername) {
        RegisterRequest request = buildValidRegisterRequest();
        request.setUsername(badUsername);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Tên tài khoản");

        verify(userRepository, never()).save(any(User.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "short1A",          // ít hơn 8 ký tự
            "NoNumbersHere!",   // không có chữ số
            "1234567890"        // không có chữ cái
    })
    @DisplayName("Đăng ký thất bại khi mật khẩu yếu theo SRS MSG12")
    void testRegisterWeakPassword(String weakPassword) {
        RegisterRequest request = buildValidRegisterRequest();
        request.setUsername("nguyenvana");
        request.setPassword(weakPassword);
        request.setConfirmPassword(weakPassword);

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyenvana")).thenReturn(false);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AuthServiceImpl.MSG12);

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("Đăng ký thất bại khi mật khẩu xác nhận không khớp (MSG13)")
    void testRegisterPasswordMismatch() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setUsername("nguyenvana");
        request.setConfirmPassword("DifferentPassword123");

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyenvana")).thenReturn(false);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AuthServiceImpl.MSG13);

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("W9-3.2: Đăng ký thất bại khi thiếu ngày sinh")
    void shouldRejectRegisterWhenDateOfBirthMissing() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setDateOfBirth(null);

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyen.van.a")).thenReturn(false);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Vui lòng nhập ngày sinh.");

        verify(userRepository, never()).save(any(User.class));
        verify(travelProfileRepository, never()).save(any(TravelProfile.class));
    }

    @Test
    @DisplayName("W9-3.2: Đăng ký thất bại khi ngày sinh ở tương lai (Quy tắc 15)")
    void shouldRejectRegisterWhenDateOfBirthInFuture() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setDateOfBirth(LocalDate.now().plusDays(1));

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyen.van.a")).thenReturn(false);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Ngày sinh không được ở tương lai.");

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("W9-3.2: Đăng ký thất bại khi độ tuổi tính từ ngày sinh vượt quá 120")
    void shouldRejectRegisterWhenCalculatedAgeExceeds120() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setDateOfBirth(LocalDate.now().minusYears(121));

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyen.van.a")).thenReturn(false);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Độ tuổi tính từ ngày sinh không được vượt quá 120.");

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("W9-3.2: Đăng ký thất bại khi chưa chọn giới tính")
    void shouldRejectRegisterWhenGenderMissing() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setGender(null);

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyen.van.a")).thenReturn(false);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Vui lòng chọn giới tính.");

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("W9-3.2: Đăng ký thất bại khi chưa chọn sở thích du lịch")
    void shouldRejectRegisterWhenInterestsEmpty() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setInterests(List.of("   "));

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyen.van.a")).thenReturn(false);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Vui lòng chọn ít nhất một sở thích du lịch.");

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("W9-3.2: Đăng ký thất bại khi chưa chọn phong cách du lịch")
    void shouldRejectRegisterWhenTravelStyleMissing() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setTravelStyle(null);

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyen.van.a")).thenReturn(false);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Vui lòng chọn phong cách du lịch.");

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("W9-3.2: Đăng ký thất bại khi ngân sách âm (mức ngân sách không còn hỏi trên form)")
    void shouldRejectRegisterWhenBudgetInvalid() {
        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyen.van.a")).thenReturn(false);

        RegisterRequest negativeBudget = buildValidRegisterRequest();
        negativeBudget.setBudget(new BigDecimal("-100000"));

        assertThatThrownBy(() -> authService.register(negativeBudget))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Ngân sách dự kiến không được là số âm.");

        verify(userRepository, never()).save(any(User.class));
    }

    // ==========================================
    // 2. XÁC THỰC EMAIL (UC002)
    // ==========================================

    @Test
    @DisplayName("Xác thực email thành công: cập nhật email_verified=true, đánh dấu used_at")
    void testVerifyEmailSuccess() {
        String rawOtp = "123456";
        String hashedOtp = TokenUtil.sha256Hex(rawOtp);

        AuthToken token = new AuthToken();
        token.setUser(sampleUser);
        token.setType(TokenType.EMAIL_VERIFY);
        token.setTokenHash(hashedOtp);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        token.setCreatedAt(LocalDateTime.now().minusMinutes(1));
        token.setFailedAttempts(0);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(token));

        boolean verified = authService.verifyEmail("traveler@vietmate.vn", rawOtp);

        assertThat(verified).isTrue();
        assertThat(token.getUsedAt()).isNotNull();
        assertThat(sampleUser.isEmailVerified()).isTrue();
        assertThat(sampleUser.getStatus()).isEqualTo(UserStatus.ACTIVE);

        verify(userRepository, times(1)).save(sampleUser);
        verify(authTokenRepository, times(1)).save(token);
    }

    @Test
    @DisplayName("Xác thực email thất bại khi mã sai lần 1: tăng failedAttempts=1 và hiển thị MSG15 còn 4 lần thử")
    void testVerifyEmailWrongCode() {
        String correctOtp = "123456";
        String hashedOtp = TokenUtil.sha256Hex(correctOtp);

        AuthToken token = new AuthToken();
        token.setUser(sampleUser);
        token.setType(TokenType.EMAIL_VERIFY);
        token.setTokenHash(hashedOtp);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        token.setCreatedAt(LocalDateTime.now().minusMinutes(1));
        token.setFailedAttempts(0);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(token));

        assertThatThrownBy(() -> authService.verifyEmail("traveler@vietmate.vn", "999999"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Mã xác thực không đúng. Bạn còn 4 lần thử.");

        assertThat(token.getFailedAttempts()).isEqualTo(1);
        assertThat(token.getUsedAt()).isNull();
        assertThat(sampleUser.isEmailVerified()).isFalse();
        verify(authTokenRepository, times(1)).save(token);
    }

    @Test
    @DisplayName("Xác thực email sai lần thứ 5: tăng failedAttempts=5 và từ chối bằng MSG16")
    void testVerifyEmailFifthWrongAttemptShowsMsg16() {
        String correctOtp = "123456";
        String hashedOtp = TokenUtil.sha256Hex(correctOtp);

        AuthToken token = new AuthToken();
        token.setUser(sampleUser);
        token.setType(TokenType.EMAIL_VERIFY);
        token.setTokenHash(hashedOtp);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        token.setCreatedAt(LocalDateTime.now().minusMinutes(1));
        token.setFailedAttempts(4);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(token));

        assertThatThrownBy(() -> authService.verifyEmail("traveler@vietmate.vn", "999999"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AuthServiceImpl.MSG16);

        assertThat(token.getFailedAttempts()).isEqualTo(5);
        verify(authTokenRepository, times(1)).save(token);
    }

    @Test
    @DisplayName("Xác thực email thất bại khi mã hết hạn (MSG16)")
    void testVerifyEmailExpiredCode() {
        String rawOtp = "123456";
        String hashedOtp = TokenUtil.sha256Hex(rawOtp);

        AuthToken token = new AuthToken();
        token.setUser(sampleUser);
        token.setType(TokenType.EMAIL_VERIFY);
        token.setTokenHash(hashedOtp);
        token.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        token.setCreatedAt(LocalDateTime.now().minusMinutes(16));
        token.setFailedAttempts(0);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(token));

        assertThatThrownBy(() -> authService.verifyEmail("traveler@vietmate.vn", rawOtp))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AuthServiceImpl.MSG16);

        assertThat(sampleUser.isEmailVerified()).isFalse();
    }

    @Test
    @DisplayName("Xác thực email thất bại khi mã đã dùng lại (MSG16)")
    void testVerifyEmailReusedCode() {
        String rawOtp = "123456";
        String hashedOtp = TokenUtil.sha256Hex(rawOtp);

        AuthToken usedToken = new AuthToken();
        usedToken.setUser(sampleUser);
        usedToken.setType(TokenType.EMAIL_VERIFY);
        usedToken.setTokenHash(hashedOtp);
        usedToken.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        usedToken.setCreatedAt(LocalDateTime.now().minusMinutes(5));
        usedToken.setUsedAt(LocalDateTime.now().minusMinutes(2));

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(usedToken));

        assertThatThrownBy(() -> authService.verifyEmail("traveler@vietmate.vn", rawOtp))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AuthServiceImpl.MSG16);

        assertThat(sampleUser.isEmailVerified()).isFalse();
    }

    // ==========================================
    // 3. GỬI LẠI MÃ (UC002 Step 2.1)
    // ==========================================

    @Test
    @DisplayName("Gửi lại mã: vô hiệu hóa mã cũ và gửi mã mới")
    void testResendVerificationCodeSuccess() {
        AuthToken oldToken = new AuthToken();
        oldToken.setUser(sampleUser);
        oldToken.setType(TokenType.EMAIL_VERIFY);
        oldToken.setTokenHash("old_hash");
        oldToken.setCreatedAt(LocalDateTime.now().minusMinutes(2));
        oldToken.setUsedAt(null);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(oldToken));

        authService.resendVerificationCode("traveler@vietmate.vn");

        assertThat(oldToken.getUsedAt()).isNotNull();
        verify(authTokenRepository, times(1)).saveAll(any());
        verify(authTokenRepository, times(1)).save(any(AuthToken.class));
        verify(emailService, times(1)).sendVerificationEmail(eq("traveler@vietmate.vn"), anyString());
    }

    @Test
    @DisplayName("Gửi lại mã bị chặn khi chưa đủ 60 giây (Rate limiting)")
    void testResendVerificationCodeRateLimited() {
        AuthToken recentToken = new AuthToken();
        recentToken.setUser(sampleUser);
        recentToken.setType(TokenType.EMAIL_VERIFY);
        recentToken.setTokenHash("recent_hash");
        recentToken.setCreatedAt(LocalDateTime.now().minusSeconds(20));

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(recentToken));

        assertThatThrownBy(() -> authService.resendVerificationCode("traveler@vietmate.vn"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Vui lòng chờ");

        verify(emailService, never()).sendVerificationEmail(anyString(), anyString());
    }

    @Test
    @DisplayName("DEF-33 (TC-ACC-001): Đăng ký với email thiếu phần mở rộng domain (abc@gmail) bị ném lỗi định dạng email")
    void testRegisterEmailWithoutFullDomainThrowsException() {
        RegisterRequest request = buildValidRegisterRequest();
        request.setEmail("abc@gmail");

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Địa chỉ email không đúng định dạng.");

        verify(userRepository, never()).save(any(User.class));
        verify(emailService, never()).sendVerificationEmail(anyString(), anyString());
    }

    @Test
    @DisplayName("DEF-30 (UC001): Khi gửi email xác thực thất bại, tài khoản vẫn được lưu và đánh dấu verificationEmailSent = false")
    void testRegisterWhenEmailSendingFailsUserKeptAndFlagIsFalse() {
        RegisterRequest request = buildValidRegisterRequest();

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername("nguyen.van.a")).thenReturn(false);
        when(passwordEncoder.encode("Password123")).thenReturn("encoded_secret");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId(2L);
            return u;
        });
        when(emailService.sendVerificationEmail(eq("traveler@vietmate.vn"), anyString())).thenReturn(false);

        User result = authService.register(request);

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo(2L);
        assertThat(result.isVerificationEmailSent()).isFalse();
        verify(userRepository, times(1)).save(any(User.class));
        verify(authTokenRepository, times(1)).save(any(AuthToken.class));
        verify(emailService, times(1)).sendVerificationEmail(eq("traveler@vietmate.vn"), anyString());
    }

    @Test
    @DisplayName("DEF-30 (UC002): Gửi lại mã xác thực khi gửi email thất bại thì ném lỗi MSG26")
    void testResendVerificationCodeWhenEmailSendingFailsThrowsMsg26() {
        AuthToken oldToken = new AuthToken();
        oldToken.setUser(sampleUser);
        oldToken.setType(TokenType.EMAIL_VERIFY);
        oldToken.setTokenHash("old_hash");
        oldToken.setCreatedAt(LocalDateTime.now().minusMinutes(5));

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(oldToken));
        when(emailService.sendVerificationEmail(eq("traveler@vietmate.vn"), anyString())).thenReturn(false);

        assertThatThrownBy(() -> authService.resendVerificationCode("traveler@vietmate.vn"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(AuthServiceImpl.MSG26);
    }
}
