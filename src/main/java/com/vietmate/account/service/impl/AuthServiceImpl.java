package com.vietmate.account.service.impl;

import com.vietmate.account.dto.ChangePasswordForm;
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
import java.util.Optional;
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

    @Override
    @Transactional
    public void processForgotPassword(String email, String baseUrl) {
        if (email == null || email.trim().isEmpty()) {
            return;
        }

        String normalizedEmail = email.trim().toLowerCase();
        Optional<User> userOpt = userRepository.findByEmail(normalizedEmail);
        if (userOpt.isEmpty()) {
            return;
        }

        User user = userOpt.get();
        // Không gửi mail nếu tài khoản bị Admin khóa (LOCKED)
        if (user.getStatus() == UserStatus.LOCKED) {
            return;
        }

        // Giới hạn tần suất: tối đa 3 yêu cầu trong 1 giờ
        long recentCount = authTokenRepository.countByUserAndTypeAndCreatedAtAfter(
                user, TokenType.PASSWORD_RESET, LocalDateTime.now().minusHours(1));
        if (recentCount >= 3) {
            return;
        }

        // Vô hiệu hóa các token PASSWORD_RESET cũ chưa dùng
        List<AuthToken> oldTokens = authTokenRepository.findByUserAndTypeAndUsedAtIsNull(user, TokenType.PASSWORD_RESET);
        for (AuthToken t : oldTokens) {
            t.setUsedAt(LocalDateTime.now());
        }
        if (!oldTokens.isEmpty()) {
            authTokenRepository.saveAll(oldTokens);
        }

        // Sinh token ngẫu nhiên bằng SecureRandom
        String rawToken = TokenUtil.generateRandomToken();
        String tokenHash = TokenUtil.sha256Hex(rawToken);

        AuthToken resetToken = new AuthToken();
        resetToken.setUser(user);
        resetToken.setType(TokenType.PASSWORD_RESET);
        resetToken.setTokenHash(tokenHash);
        resetToken.setExpiresAt(LocalDateTime.now().plusMinutes(30)); // Hạn 30 phút
        resetToken.setFailedAttempts(0);
        resetToken.setCreatedAt(LocalDateTime.now());
        resetToken.setUpdatedAt(LocalDateTime.now());

        authTokenRepository.save(resetToken);

        String cleanBaseUrl = baseUrl != null && baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        String resetLink = (cleanBaseUrl != null ? cleanBaseUrl : "") + "/reset-password?token=" + rawToken;
        emailService.sendPasswordResetEmail(user.getEmail(), resetLink);
    }

    @Override
    public boolean isPasswordResetTokenValid(String rawToken) {
        if (rawToken == null || rawToken.trim().isEmpty()) {
            return false;
        }

        String tokenHash = TokenUtil.sha256Hex(rawToken.trim());
        Optional<AuthToken> tokenOpt = authTokenRepository.findByTokenHash(tokenHash);
        if (tokenOpt.isEmpty()) {
            return false;
        }

        AuthToken token = tokenOpt.get();
        if (token.getType() != TokenType.PASSWORD_RESET) {
            return false;
        }
        if (token.getUsedAt() != null) {
            return false;
        }
        if (token.getExpiresAt().isBefore(LocalDateTime.now())) {
            return false;
        }

        return true;
    }

    @Override
    @Transactional
    public void resetPassword(String rawToken, String newPassword, String confirmPassword) {
        if (newPassword == null || newPassword.length() < 8) {
            throw new IllegalArgumentException("Mật khẩu tối thiểu 8 ký tự, gồm ít nhất một chữ hoa, một chữ thường và một chữ số.");
        }

        if (!PASSWORD_PATTERN.matcher(newPassword).matches()) {
            throw new IllegalArgumentException("Mật khẩu phải chứa ít nhất một chữ hoa, một chữ thường và một chữ số.");
        }

        if (confirmPassword == null || !confirmPassword.equals(newPassword)) {
            throw new IllegalArgumentException("Mật khẩu xác nhận không khớp.");
        }

        if (!isPasswordResetTokenValid(rawToken)) {
            throw new IllegalArgumentException("Liên kết không còn hiệu lực hoặc đã hết hạn.");
        }

        String tokenHash = TokenUtil.sha256Hex(rawToken.trim());
        AuthToken token = authTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new IllegalArgumentException("Liên kết không còn hiệu lực hoặc đã hết hạn."));

        User user = token.getUser();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setFailedLoginCount(0);
        user.setLockUntil(null);

        token.setUsedAt(LocalDateTime.now());

        userRepository.save(user);
        authTokenRepository.save(token);
    }

    @Override
    @Transactional
    public void changePassword(String email, ChangePasswordForm form) {
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Email không hợp lệ.");
        }

        User user = userRepository.findByEmail(email.trim().toLowerCase())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng."));

        // Kiểm tra mật khẩu hiện tại
        if (!passwordEncoder.matches(form.getCurrentPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Mật khẩu hiện tại không đúng.");
        }

        // Mật khẩu mới phải khác mật khẩu hiện tại
        if (form.getNewPassword().equals(form.getCurrentPassword()) ||
                passwordEncoder.matches(form.getNewPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Mật khẩu mới phải khác mật khẩu hiện tại.");
        }

        // Kiểm tra độ mạnh mật khẩu mới
        if (form.getNewPassword() == null || form.getNewPassword().length() < 8 ||
                !PASSWORD_PATTERN.matcher(form.getNewPassword()).matches()) {
            throw new IllegalArgumentException("Mật khẩu tối thiểu 8 ký tự, gồm ít nhất một chữ hoa, một chữ thường và một chữ số.");
        }

        // Kiểm tra mật khẩu nhập lại
        if (!form.getNewPassword().equals(form.getConfirmPassword())) {
            throw new IllegalArgumentException("Mật khẩu nhập lại không khớp.");
        }

        // Lưu mật khẩu mới BCrypt (giữ nguyên failedLoginCount, không đăng xuất thiết bị khác)
        user.setPasswordHash(passwordEncoder.encode(form.getNewPassword()));
        userRepository.save(user);
    }

}
