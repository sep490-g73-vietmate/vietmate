package com.vietmate.account.service.impl;

import com.vietmate.account.dto.ChangePasswordForm;
import com.vietmate.account.dto.RegisterRequest;
import com.vietmate.account.entity.*;
import com.vietmate.account.repository.AuthTokenRepository;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.repository.UserSettingsRepository;
import com.vietmate.account.service.AuthService;
import com.vietmate.common.mail.EmailService;
import com.vietmate.common.util.TokenUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class AuthServiceImpl implements AuthService {

    public static final String MSG10 = "Email này đã được đăng ký.";
    public static final String MSG11 = "Tên tài khoản này đã được sử dụng.";
    public static final String MSG12 = "Mật khẩu phải có ít nhất 8 ký tự, bao gồm chữ cái và chữ số.";
    public static final String MSG13 = "Mật khẩu xác nhận không khớp.";
    public static final String MSG15_FORMAT = "Mã xác thực không đúng. Bạn còn %d lần thử.";
    public static final String MSG16 = "Mã xác thực này không còn hiệu lực. Vui lòng yêu cầu gửi mã mới.";
    public static final String MSG26 = "Không thể gửi email xác thực. Vui lòng yêu cầu mã mới sau ít phút.";

    private static final Pattern PASSWORD_PATTERN = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d).{8,}$");
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._]{3,50}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final BigDecimal MAX_BUDGET = new BigDecimal("999999999999");

    private final UserRepository userRepository;
    private final TravelProfileRepository travelProfileRepository;
    private final UserSettingsRepository userSettingsRepository;
    private final AuthTokenRepository authTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;

    public AuthServiceImpl(UserRepository userRepository,
                           TravelProfileRepository travelProfileRepository,
                           AuthTokenRepository authTokenRepository,
                           PasswordEncoder passwordEncoder,
                           EmailService emailService) {
        this(userRepository, travelProfileRepository, null, authTokenRepository, passwordEncoder, emailService);
    }

    @Autowired
    public AuthServiceImpl(UserRepository userRepository,
                           TravelProfileRepository travelProfileRepository,
                           UserSettingsRepository userSettingsRepository,
                           AuthTokenRepository authTokenRepository,
                           PasswordEncoder passwordEncoder,
                           EmailService emailService) {
        this.userRepository = userRepository;
        this.travelProfileRepository = travelProfileRepository;
        this.userSettingsRepository = userSettingsRepository;
        this.authTokenRepository = authTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
    }

    /**
     * Handle made from the part of the e-mail before '@': letters, digits, dots and underscores only,
     * 3 – 40 characters, with a number added when it is already taken (an.nguyen, an.nguyen2 ...).
     */
    String handleFromEmail(String email) {
        String local = email.contains("@") ? email.substring(0, email.indexOf('@')) : email;
        String base = java.text.Normalizer.normalize(local, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").replace('đ', 'd').toLowerCase()
                .replaceAll("[^a-z0-9._]+", ".").replaceAll("\\.{2,}", ".").replaceAll("^[._]+|[._]+$", "");
        if (base.length() < 3) {
            base = (base + "user").substring(0, Math.max(3, base.length()));
            if (base.length() < 3) base = "user";
        }
        if (base.length() > 40) {
            base = base.substring(0, 40);
        }
        String candidate = base;
        for (int i = 2; userRepository.existsByUsername(candidate); i++) {
            candidate = base + i;
        }
        return candidate;
    }

    @Override
    @Transactional
    public User register(RegisterRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Thông tin đăng ký không hợp lệ.");
        }

        String email = request.getEmail() != null ? request.getEmail().trim().toLowerCase() : "";
        if (email.isEmpty()) {
            throw new IllegalArgumentException("Email không được để trống.");
        }
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            throw new IllegalArgumentException("Địa chỉ email không đúng định dạng.");
        }

        String username = request.getUsername() != null ? request.getUsername().trim().toLowerCase() : "";
        if (username.isEmpty()) {
            // Sign-in uses the e-mail; the handle used to invite a member is made from it (Bắc, 12/11/2026).
            username = handleFromEmail(email);
        }
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw new IllegalArgumentException("Tên tài khoản không hợp lệ (chỉ gồm chữ cái, chữ số, dấu chấm hoặc gạch dưới).");
        }

        // DR-01 / UC001 Step 5: Kiểm tra email và username trùng (MSG10, MSG11)
        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException(MSG10);
        }
        if (userRepository.existsByUsername(username)) {
            throw new IllegalArgumentException(MSG11);
        }

        // UC001 Step 4: Kiểm tra độ mạnh mật khẩu (MSG12), giới hạn 72 byte của BCrypt (DEF-78) và xác nhận mật khẩu (MSG13)
        if (request.getPassword() == null || !PASSWORD_PATTERN.matcher(request.getPassword()).matches()) {
            throw new IllegalArgumentException(MSG12);
        }
        if (request.getPassword().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Mật khẩu tối đa 72 ký tự.");
        }
        if (!request.getPassword().equals(request.getConfirmPassword())) {
            throw new IllegalArgumentException(MSG13);
        }

        // W9 – 3.2: Bắt buộc nhập hồ sơ du lịch (ngày sinh, giới tính, sở thích, phong cách, ngân sách)
        LocalDate dob = request.getDateOfBirth();
        if (dob == null) {
            throw new IllegalArgumentException("Vui lòng nhập ngày sinh.");
        }
        LocalDate today = LocalDate.now();
        if (dob.isAfter(today)) {
            throw new IllegalArgumentException("Ngày sinh không được ở tương lai.");
        }
        int calculatedAge = Period.between(dob, today).getYears();
        if (calculatedAge > 120) {
            throw new IllegalArgumentException("Độ tuổi tính từ ngày sinh không được vượt quá 120.");
        }

        if (request.getGender() == null) {
            throw new IllegalArgumentException("Vui lòng chọn giới tính.");
        }

        List<String> cleanedInterests = normalizeInterests(request.getInterests());
        if (cleanedInterests.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn ít nhất một sở thích du lịch.");
        }
        String interestsJson = serializeInterestsJson(cleanedInterests);
        if (interestsJson.length() > 500) {
            throw new IllegalArgumentException("Danh sách sở thích vượt quá độ dài cho phép (500 ký tự).");
        }

        if (request.getTravelStyle() == null) {
            throw new IllegalArgumentException("Vui lòng chọn phong cách du lịch.");
        }

        // The budget level (LOW / MEDIUM / HIGH) is no longer asked: only the amount is used (GBR-21).

        if (request.getBudget() == null) {
            throw new IllegalArgumentException("Vui lòng nhập ngân sách dự kiến.");
        }
        if (request.getBudget().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Ngân sách dự kiến không được là số âm.");
        }
        if (request.getBudget().compareTo(MAX_BUDGET) > 0) {
            throw new IllegalArgumentException("Ngân sách dự kiến tối đa 12 chữ số nguyên (VND).");
        }

        // UC001 Step 6: Tạo user (TRAVELER, ACTIVE, email_verified = false) kèm TRAVEL_PROFILE và USER_SETTING
        User user = new User();
        user.setEmail(email);
        user.setUsername(username);
        user.setFullName(request.getFullName() != null && !request.getFullName().trim().isEmpty()
                ? request.getFullName().trim() : username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRole(UserRole.TRAVELER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(false);
        user.setVerified(false);
        user.setFailedLoginCount(0);

        User savedUser = userRepository.save(user);

        TravelProfile profile = new TravelProfile(savedUser);
        profile.setDateOfBirth(dob);
        profile.setAge((byte) calculatedAge);
        profile.setGender(request.getGender());
        profile.setInterests(interestsJson);
        profile.setTravelStyle(request.getTravelStyle());
        profile.setBudgetLevel(request.getBudgetLevel());
        profile.setBudget(request.getBudget());
        travelProfileRepository.save(profile);

        if (userSettingsRepository != null && savedUser.getId() != null) {
            userSettingsRepository.save(new UserSettings(savedUser.getId()));
        }

        // UC001 Step 7: Sinh mã xác thực 6 chữ số qua SecureRandom (15 phút) và lưu hash SHA-256
        boolean sent = createAndSendVerificationToken(savedUser);
        savedUser.setVerificationEmailSent(sent);

        return savedUser;
    }

    private List<String> normalizeInterests(List<String> rawInterests) {
        List<String> cleaned = new ArrayList<>();
        if (rawInterests == null) {
            return cleaned;
        }
        for (String item : rawInterests) {
            if (StringUtils.hasText(item)) {
                cleaned.add(item.trim());
            }
        }
        return cleaned;
    }

    private String serializeInterestsJson(List<String> interests) {
        if (interests == null || interests.isEmpty()) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (String item : interests) {
            if (!StringUtils.hasText(item)) {
                continue;
            }
            if (!first) {
                sb.append(",");
            }
            String escaped = item.trim().replace("\\", "\\\\").replace("\"", "\\\"");
            sb.append("\"").append(escaped).append("\"");
            first = false;
        }
        sb.append("]");
        return sb.toString();
    }

    @Override
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public boolean verifyEmail(String email, String rawCode) {
        if (email == null || email.trim().isEmpty() || rawCode == null || rawCode.trim().isEmpty()) {
            throw new IllegalArgumentException(MSG16);
        }

        String normalizedEmail = email.trim().toLowerCase();
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new IllegalArgumentException(MSG16));

        if (user.isEmailVerified()) {
            return true;
        }

        // Tìm token EMAIL_VERIFY mới nhất chưa sử dụng của người dùng
        List<AuthToken> tokens = authTokenRepository.findByUserAndType(user, TokenType.EMAIL_VERIFY);
        AuthToken token = tokens.stream()
                .filter(t -> t.getUsedAt() == null)
                .max(Comparator.comparing(AuthToken::getCreatedAt))
                .orElseThrow(() -> new IllegalArgumentException(MSG16));

        // UC002 Step 3: Kiểm tra hạn 15 phút hoặc đã thử >= 5 lần -> MSG16
        if (token.getExpiresAt().isBefore(LocalDateTime.now()) || token.getFailedAttempts() >= 5) {
            throw new IllegalArgumentException(MSG16);
        }

        // So khớp hash SHA-256
        String inputHash = TokenUtil.sha256Hex(rawCode.trim());
        if (!inputHash.equalsIgnoreCase(token.getTokenHash())) {
            int failed = token.getFailedAttempts() + 1;
            token.setFailedAttempts(failed);
            authTokenRepository.save(token);

            int triesLeft = 5 - failed;
            if (triesLeft <= 0) {
                throw new IllegalArgumentException(MSG16);
            }
            throw new IllegalArgumentException(String.format(MSG15_FORMAT, triesLeft));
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

        // UC002 Step 2.1: Làm mã cũ mất hiệu lực
        for (AuthToken t : existingTokens) {
            if (t.getUsedAt() == null) {
                t.setUsedAt(LocalDateTime.now());
            }
        }
        authTokenRepository.saveAll(existingTokens);

        // Sinh mã mới và gửi email
        boolean sent = createAndSendVerificationToken(user);
        if (!sent) {
            throw new IllegalStateException(MSG26);
        }
    }

    private boolean createAndSendVerificationToken(User user) {
        String otpCode = TokenUtil.generate6DigitOtp();
        String tokenHash = TokenUtil.sha256Hex(otpCode);

        AuthToken authToken = new AuthToken();
        authToken.setUser(user);
        authToken.setType(TokenType.EMAIL_VERIFY);
        authToken.setTokenHash(tokenHash);
        authToken.setExpiresAt(LocalDateTime.now().plusMinutes(15));
        authToken.setFailedAttempts(0);
        authToken.setCreatedAt(LocalDateTime.now());
        authToken.setUpdatedAt(LocalDateTime.now());

        authTokenRepository.save(authToken);

        return emailService.sendVerificationEmail(user.getEmail(), otpCode);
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
        resetToken.setExpiresAt(LocalDateTime.now().plusMinutes(30));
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
        if (newPassword == null || !PASSWORD_PATTERN.matcher(newPassword).matches()) {
            throw new IllegalArgumentException(MSG12);
        }
        if (newPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Mật khẩu tối đa 72 ký tự.");
        }

        if (confirmPassword == null || !confirmPassword.equals(newPassword)) {
            throw new IllegalArgumentException(MSG13);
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

        // Kiểm tra mật khẩu hiện tại (MSG25)
        if (!passwordEncoder.matches(form.getCurrentPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Mật khẩu hiện tại không đúng.");
        }

        // Mật khẩu mới phải khác mật khẩu hiện tại
        if (form.getNewPassword() != null && (form.getNewPassword().equals(form.getCurrentPassword()) ||
                passwordEncoder.matches(form.getNewPassword(), user.getPasswordHash()))) {
            throw new IllegalArgumentException("Mật khẩu mới phải khác mật khẩu hiện tại.");
        }

        // Kiểm tra độ mạnh mật khẩu mới (MSG12) và giới hạn 72 byte của BCrypt (DEF-78)
        if (form.getNewPassword() == null || !PASSWORD_PATTERN.matcher(form.getNewPassword()).matches()) {
            throw new IllegalArgumentException(MSG12);
        }
        if (form.getNewPassword().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Mật khẩu tối đa 72 ký tự.");
        }

        // Kiểm tra mật khẩu nhập lại (MSG13)
        if (!form.getNewPassword().equals(form.getConfirmPassword())) {
            throw new IllegalArgumentException("Mật khẩu nhập lại không khớp.");
        }

        user.setPasswordHash(passwordEncoder.encode(form.getNewPassword()));
        userRepository.save(user);
    }
}
