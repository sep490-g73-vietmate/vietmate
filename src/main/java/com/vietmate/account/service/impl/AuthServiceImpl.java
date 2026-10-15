package com.vietmate.account.service.impl;

import com.vietmate.account.dto.RegisterRequest;
import com.vietmate.account.entity.*;
import com.vietmate.account.repository.AuthTokenRepository;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.AuthService;
import com.vietmate.common.mail.EmailService;
import com.vietmate.common.util.TokenUtil;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class AuthServiceImpl implements AuthService {

    private static final Pattern PASSWORD_PATTERN = Pattern.compile("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,}$");

    private final UserRepository userRepository;
    private final TravelProfileRepository travelProfileRepository;
    private final AuthTokenRepository authTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    public AuthServiceImpl(UserRepository userRepository,
                           TravelProfileRepository travelProfileRepository,
                           AuthTokenRepository authTokenRepository,
                           PasswordEncoder passwordEncoder,
                           EmailService emailService) {
        this.userRepository = userRepository;
        this.travelProfileRepository = travelProfileRepository;
        this.authTokenRepository = authTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
    }

    @Override
    @Transactional
    public User register(RegisterRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Thông tin đăng ký không hợp lệ");
        }

        String email = request.getEmail() != null ? request.getEmail().trim().toLowerCase() : "";
        if (email.isEmpty()) {
            throw new IllegalArgumentException("Email không được để trống");
        }

        // BR-01: Kiểm tra email trùng
        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("Email đã được sử dụng");
        }

        // Kiểm tra xác nhận mật khẩu
        if (request.getPassword() == null || !request.getPassword().equals(request.getConfirmPassword())) {
            throw new IllegalArgumentException("Mật khẩu xác nhận không khớp");
        }

        // BR-02: Kiểm tra độ mạnh mật khẩu (tối thiểu 8 ký tự, có chữ hoa, chữ thường, số)
        if (!PASSWORD_PATTERN.matcher(request.getPassword()).matches()) {
            throw new IllegalArgumentException("Mật khẩu phải có tối thiểu 8 ký tự, bao gồm chữ hoa, chữ thường và số");
        }

        // Tạo username duy nhất từ email
        String username = generateUniqueUsername(email);

        // Tạo user (status = ACTIVE, email_verified = false theo quy chuẩn DB)
        User user = new User();
        user.setEmail(email);
        user.setUsername(username);
        user.setFullName(request.getFullName() != null ? request.getFullName().trim() : username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRole(UserRole.TRAVELER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(false);
        user.setVerified(false);
        user.setFailedLoginCount(0);

        User savedUser = userRepository.save(user);

        // Tạo bản ghi travel_profile rỗng trong cùng transaction
        TravelProfile profile = new TravelProfile(savedUser);
        travelProfileRepository.save(profile);

        // Sinh mã xác thực 6 chữ số qua SecureRandom và lưu hash trong auth_tokens
        createAndSendVerificationToken(savedUser);

        return savedUser;
    }

    @Override
    @Transactional
    public boolean verifyEmail(String email, String rawCode) {
        if (email == null || email.trim().isEmpty() || rawCode == null || rawCode.trim().isEmpty()) {
            throw new IllegalArgumentException("Mã không đúng hoặc đã hết hạn");
        }

        String normalizedEmail = email.trim().toLowerCase();
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new IllegalArgumentException("Mã không đúng hoặc đã hết hạn"));

        if (user.isEmailVerified()) {
            return true;
        }

        // Tìm token EMAIL_VERIFY mới nhất của người dùng
        List<AuthToken> tokens = authTokenRepository.findByUserAndType(user, TokenType.EMAIL_VERIFY);
        AuthToken token = tokens.stream()
                .filter(t -> t.getUsedAt() == null)
                .max(Comparator.comparing(AuthToken::getCreatedAt))
                .orElseThrow(() -> new IllegalArgumentException("Mã không đúng hoặc đã hết hạn"));

        // BR-04: Kiểm tra hạn 15 phút
        if (token.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("Mã không đúng hoặc đã hết hạn");
        }

        // Kiểm tra số lần nhập sai (tối đa 5 lần)
        if (token.getFailedAttempts() >= 5) {
            throw new IllegalArgumentException("Mã đã bị khóa do nhập sai quá 5 lần. Vui lòng gửi lại mã mới.");
        }

        // So khớp hash SHA-256
        String inputHash = TokenUtil.sha256Hex(rawCode.trim());
        if (!inputHash.equalsIgnoreCase(token.getTokenHash())) {
            token.setFailedAttempts(token.getFailedAttempts() + 1);
            authTokenRepository.save(token);
            throw new IllegalArgumentException("Mã không đúng hoặc đã hết hạn");
        }

        // Xác thực thành công: đánh dấu used_at và kích hoạt tài khoản
        token.setUsedAt(LocalDateTime.now());
        authTokenRepository.save(token);

        user.setEmailVerified(true);
        user.setStatus(UserStatus.ACTIVE);
        userRepository.save(user);

        return true;
    }

    @Override
    @Transactional
    public void resendVerificationCode(String email) {
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Email không hợp lệ");
        }

        String normalizedEmail = email.trim().toLowerCase();
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản với email này"));

        if (user.isEmailVerified()) {
            throw new IllegalStateException("Tài khoản này đã được xác thực");
        }

        // Giới hạn tần suất gửi lại: tối thiểu 60 giây giữa các lần gửi
        List<AuthToken> existingTokens = authTokenRepository.findByUserAndType(user, TokenType.EMAIL_VERIFY);
        existingTokens.stream()
                .max(Comparator.comparing(AuthToken::getCreatedAt))
                .ifPresent(lastToken -> {
                    long secondsSinceLast = Duration.between(lastToken.getCreatedAt(), LocalDateTime.now()).getSeconds();
                    if (secondsSinceLast < 60) {
                        throw new IllegalArgumentException("Vui lòng chờ " + (60 - secondsSinceLast) + " giây trước khi yêu cầu mã mới");
                    }
                });

        // BR-05: Làm mã cũ mất hiệu lực
        for (AuthToken t : existingTokens) {
            if (t.getUsedAt() == null) {
                t.setUsedAt(LocalDateTime.now());
            }
        }
        authTokenRepository.saveAll(existingTokens);

        // Sinh mã mới và gửi email
        createAndSendVerificationToken(user);
    }

    private void createAndSendVerificationToken(User user) {
        String otpCode = TokenUtil.generate6DigitOtp();
        String tokenHash = TokenUtil.sha256Hex(otpCode);

        AuthToken authToken = new AuthToken();
        authToken.setUser(user);
        authToken.setType(TokenType.EMAIL_VERIFY);
        authToken.setTokenHash(tokenHash);
        authToken.setExpiresAt(LocalDateTime.now().plusMinutes(15)); // Hạn 15 phút theo BR-04
        authToken.setFailedAttempts(0);
        authToken.setCreatedAt(LocalDateTime.now());
        authToken.setUpdatedAt(LocalDateTime.now());

        authTokenRepository.save(authToken);

        emailService.sendVerificationEmail(user.getEmail(), otpCode);
    }

    private String generateUniqueUsername(String email) {
        String base = email.split("@")[0].replaceAll("[^a-zA-Z0-9_]", "").toLowerCase();
        if (base.length() < 3) {
            base = "traveler" + base;
        }
        if (base.length() > 35) {
            base = base.substring(0, 35);
        }
        String candidate = base;
        int count = 1;
        while (userRepository.existsByUsername(candidate)) {
            candidate = base + count++;
        }
        return candidate;
    }
}
