package com.vietmate.account.service;

import com.vietmate.account.dto.ProfileUpdateForm;
import com.vietmate.account.dto.ProfileViewDto;
import com.vietmate.account.dto.PublicProfileDto;
import com.vietmate.account.entity.*;
import com.vietmate.account.repository.IdVerificationRepository;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.history.repository.CompanionReviewRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;

@Service
public class ProfileService {

    private final UserRepository userRepository;
    private final TravelProfileRepository travelProfileRepository;
    private final CompanionReviewRepository companionReviewRepository;
    private final IdVerificationRepository idVerificationRepository;

    @Value("${vietmate.upload.avatar-dir:uploads/avatars}")
    private String avatarUploadDir;

    private static final long MAX_AVATAR_SIZE = 2 * 1024 * 1024; // 2MB
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".webp");
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp", "image/pjpeg"
    );
    private static final Pattern PHONE_PATTERN = Pattern.compile("^(0|\\+84)[0-9]{9}$");

    public ProfileService(UserRepository userRepository,
                          TravelProfileRepository travelProfileRepository,
                          CompanionReviewRepository companionReviewRepository,
                          IdVerificationRepository idVerificationRepository) {
        this.userRepository = userRepository;
        this.travelProfileRepository = travelProfileRepository;
        this.companionReviewRepository = companionReviewRepository;
        this.idVerificationRepository = idVerificationRepository;
    }

    @Transactional(readOnly = true)
    public ProfileViewDto getProfileView(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng với email: " + email));

        TravelProfile profile = travelProfileRepository.findByUser(user)
                .orElse(null);

        ProfileViewDto dto = new ProfileViewDto();
        dto.setId(user.getId());
        dto.setFullName(user.getFullName());
        dto.setUsername(user.getUsername());
        dto.setEmail(user.getEmail());
        dto.setEmailVerified(user.isEmailVerified());
        dto.setVerified(user.isVerified());
        dto.setPhoneNumber(user.getPhoneNumber());
        dto.setAvatarUrl(user.getAvatarUrl());

        // Huy hiệu xác minh danh tính: từ users.is_verified và id_verifications mới nhất
        Optional<IdVerification> latestVerification = idVerificationRepository.findFirstByUserIdOrderByCreatedAtDesc(user.getId());
        if (latestVerification.isPresent()) {
            dto.setIdVerificationStatus(latestVerification.get().getStatus());
        }

        if (profile != null) {
            dto.setDateOfBirth(profile.getDateOfBirth());
            dto.setAge(profile.getAge());
            dto.setGender(profile.getGender());
            dto.setBio(profile.getBio());
            dto.setSpecialNeeds(profile.getSpecialNeeds());
            dto.setBudgetLevel(profile.getBudgetLevel());
            dto.setBudget(profile.getBudget());
            dto.setTravelStyle(profile.getTravelStyle());
            dto.setInterests(parseInterestsJson(profile.getInterests()));
        }

        // Đánh giá đồng hành từ companion_reviews
        Double avgRating = companionReviewRepository.getAverageRatingForUser(user.getId());
        Long reviewCount = companionReviewRepository.countReviewsForUser(user.getId());
        dto.setReviewCount(reviewCount != null ? reviewCount : 0L);
        if (avgRating != null && reviewCount != null && reviewCount > 0) {
            double rounded = Math.round(avgRating * 10.0) / 10.0;
            dto.setAverageRating(rounded);
        } else {
            dto.setAverageRating(null);
        }

        return dto;
    }

    @Transactional(readOnly = true)
    public ProfileUpdateForm getProfileFormByEmail(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng với email: " + email));

        TravelProfile profile = travelProfileRepository.findByUser(user)
                .orElseGet(() -> new TravelProfile(user));

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName(user.getFullName());
        form.setPhoneNumber(user.getPhoneNumber());
        form.setCurrentAvatarUrl(user.getAvatarUrl());
        form.setUsername(user.getUsername());
        form.setEmail(user.getEmail());
        form.setEmailVerified(user.isEmailVerified());
        form.setVerified(user.isVerified());

        form.setDateOfBirth(profile.getDateOfBirth());
        form.setAge(profile.getAge());
        form.setGender(profile.getGender());
        form.setBio(profile.getBio());
        form.setSpecialNeeds(profile.getSpecialNeeds());
        form.setBudgetLevel(profile.getBudgetLevel());
        form.setBudget(profile.getBudget());
        form.setTravelStyle(profile.getTravelStyle());
        form.setInterests(parseInterestsJson(profile.getInterests()));

        return form;
    }

    @Transactional
    public void updateProfile(String email, ProfileUpdateForm form) throws IOException {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng với email: " + email));

        // 1. Cập nhật họ tên (bắt buộc, tối đa 100)
        if (!StringUtils.hasText(form.getFullName())) {
            throw new IllegalArgumentException("Họ và tên không được để trống.");
        }
        if (form.getFullName().trim().length() > 100) {
            throw new IllegalArgumentException("Họ và tên không được vượt quá 100 ký tự.");
        }
        user.setFullName(form.getFullName().trim());

        // 2. Chuẩn hóa & cập nhật số điện thoại (bắt đầu bằng 0 hoặc +84, tổng 10 số, không kiểm tra unique)
        if (StringUtils.hasText(form.getPhoneNumber())) {
            String rawPhone = form.getPhoneNumber().trim();
            if (!PHONE_PATTERN.matcher(rawPhone).matches()) {
                throw new IllegalArgumentException("Số điện thoại không hợp lệ (gồm 10 số, bắt đầu bằng 0 hoặc +84).");
            }
            String normalizedPhone = normalizePhoneNumber(rawPhone);
            user.setPhoneNumber(normalizedPhone);
        } else {
            user.setPhoneNumber(null);
        }

        // 3. Xử lý upload avatar (nếu có)
        MultipartFile avatarFile = form.getAvatarFile();
        if (avatarFile != null && !avatarFile.isEmpty()) {
            validateAvatarFile(avatarFile);
            String savedFilename = storeAvatarFile(avatarFile);
            user.setAvatarUrl("/uploads/avatars/" + savedFilename);
        }

        // 4. Cập nhật travel_profile
        TravelProfile profile = travelProfileRepository.findByUser(user)
                .orElseGet(() -> {
                    TravelProfile newProfile = new TravelProfile(user);
                    return travelProfileRepository.save(newProfile);
                });

        // Ngày sinh & tuổi: không được ở tương lai, tuổi tính ra tối đa 120
        if (form.getDateOfBirth() != null) {
            LocalDate dob = form.getDateOfBirth();
            LocalDate today = LocalDate.now();
            if (dob.isAfter(today)) {
                throw new IllegalArgumentException("Ngày sinh không được ở tương lai.");
            }
            int calculatedAge = Period.between(dob, today).getYears();
            if (calculatedAge > 120) {
                throw new IllegalArgumentException("Độ tuổi tính từ ngày sinh không được vượt quá 120.");
            }
            profile.setDateOfBirth(dob);
            profile.setAge((byte) calculatedAge);
        } else {
            profile.setDateOfBirth(null);
            profile.setAge(null);
        }

        // Giới tính
        profile.setGender(form.getGender());

        // Bio (tối đa 500 ký tự)
        if (StringUtils.hasText(form.getBio())) {
            if (form.getBio().trim().length() > 500) {
                throw new IllegalArgumentException("Giới thiệu bản thân không được vượt quá 500 ký tự.");
            }
            profile.setBio(form.getBio().trim());
        } else {
            profile.setBio(null);
        }

        // Special needs (tối đa 300 ký tự)
        if (StringUtils.hasText(form.getSpecialNeeds())) {
            if (form.getSpecialNeeds().trim().length() > 300) {
                throw new IllegalArgumentException("Nhu cầu đặc biệt không được vượt quá 300 ký tự.");
            }
            profile.setSpecialNeeds(form.getSpecialNeeds().trim());
        } else {
            profile.setSpecialNeeds(null);
        }

        // Ngân sách & mức ngân sách (DEF-75: tối đa 12 chữ số)
        if (form.getBudget() != null) {
            if (form.getBudget().compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Ngân sách dự kiến không được là số âm.");
            }
            if (form.getBudget().compareTo(new BigDecimal("999999999999")) > 0) {
                throw new IllegalArgumentException("Ngân sách dự kiến tối đa 12 chữ số.");
            }
            profile.setBudget(form.getBudget());
        } else {
            profile.setBudget(null);
        }
        profile.setBudgetLevel(form.getBudgetLevel());

        // Phong cách du lịch
        profile.setTravelStyle(form.getTravelStyle());

        // Sở thích: lưu JSON array
        String interestsJson = serializeInterestsJson(form.getInterests());
        profile.setInterests(interestsJson);

        userRepository.save(user);
        travelProfileRepository.save(profile);
    }

    public String normalizePhoneNumber(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("+84")) {
            return "0" + trimmed.substring(3);
        }
        return trimmed;
    }

    @Transactional(readOnly = true)
    public PublicProfileDto getPublicProfile(Long userId, String currentAuthEmail) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy người dùng với ID: " + userId));

        TravelProfile profile = travelProfileRepository.findByUser(user)
                .orElse(null);

        PublicProfileDto dto = new PublicProfileDto();
        dto.setId(user.getId());
        dto.setFullName(user.getFullName());
        dto.setUsername(user.getUsername());
        dto.setAvatarUrl(user.getAvatarUrl());
        dto.setVerified(user.isVerified());
        dto.setEmailVerified(user.isEmailVerified());
        dto.setCreatedAt(user.getCreatedAt());

        if (user.getCreatedAt() != null) {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("'Tháng' M, yyyy", Locale.forLanguageTag("vi-VN"));
            dto.setMemberSinceFormatted(user.getCreatedAt().format(formatter));
        } else {
            dto.setMemberSinceFormatted("Mới tham gia");
        }

        if (profile != null) {
            dto.setAge(profile.getAge());
            dto.setGender(profile.getGender());
            dto.setGenderFormatted(formatGender(profile.getGender()));
            dto.setBio(profile.getBio());
            dto.setBudgetLevel(profile.getBudgetLevel());
            dto.setBudgetLevelFormatted(formatBudgetLevel(profile.getBudgetLevel()));
            dto.setTravelStyle(profile.getTravelStyle());
            dto.setTravelStyleFormatted(formatTravelStyle(profile.getTravelStyle()));
            dto.setInterests(parseInterestsJson(profile.getInterests()));
        } else {
            dto.setGenderFormatted("Chưa thiết lập");
            dto.setBudgetLevelFormatted("Chưa thiết lập");
            dto.setTravelStyleFormatted("Chưa thiết lập");
        }

        Double avgRating = companionReviewRepository.getAverageRatingForUser(userId);
        Long reviewCount = companionReviewRepository.countReviewsForUser(userId);
        dto.setReviewCount(reviewCount != null ? reviewCount : 0L);

        if (avgRating == null || reviewCount == null || reviewCount == 0) {
            dto.setAverageRating(null);
            dto.setRatingFormatted("Chưa có đánh giá");
        } else {
            double rounded = Math.round(avgRating * 10.0) / 10.0;
            dto.setAverageRating(rounded);
            dto.setRatingFormatted(String.format(Locale.US, "%.1f", rounded));
        }

        boolean isOwn = currentAuthEmail != null && currentAuthEmail.equalsIgnoreCase(user.getEmail());
        dto.setOwnProfile(isOwn);

        return dto;
    }

    private void validateAvatarFile(MultipartFile file) {
        if (file.getSize() > MAX_AVATAR_SIZE) {
            throw new IllegalArgumentException("Dung lượng ảnh đại diện tối đa là 2MB.");
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null) {
            throw new IllegalArgumentException("Tên tệp không hợp lệ.");
        }

        String extension = getFileExtension(originalFilename).toLowerCase();
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("Chỉ chấp nhận các định dạng ảnh: JPG, PNG, WEBP.");
        }

        String contentType = file.getContentType();
        if (contentType != null && !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase())) {
            throw new IllegalArgumentException("Loại tệp không được hỗ trợ.");
        }

        // DEF-80: verify actual image magic bytes so renamed non-image files (e.g. a.txt -> a.jpg) are rejected
        byte[] head;
        try (java.io.InputStream in = file.getInputStream()) {
            head = in.readNBytes(12);
        } catch (IOException e) {
            throw new IllegalArgumentException("Không thể đọc nội dung tệp ảnh.");
        }
        if (!hasValidImageSignature(head)) {
            throw new IllegalArgumentException("Nội dung tệp không phải là ảnh hợp lệ (chỉ nhận JPG, PNG, WEBP).");
        }
    }

    private static boolean hasValidImageSignature(byte[] b) {
        if (b == null || b.length < 3) {
            return false;
        }
        // JPEG: FF D8 FF
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return true;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (b.length >= 8
                && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return true;
        }
        // WEBP: RIFF....WEBP
        return b.length >= 12
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    private String storeAvatarFile(MultipartFile file) throws IOException {
        Path uploadPath = Paths.get(avatarUploadDir).toAbsolutePath().normalize();
        if (!Files.exists(uploadPath)) {
            Files.createDirectories(uploadPath);
        }

        String extension = getFileExtension(file.getOriginalFilename()).toLowerCase();
        String randomFilename = "avatar_" + UUID.randomUUID().toString().replace("-", "") + extension;

        Path targetLocation = uploadPath.resolve(randomFilename);
        Files.copy(file.getInputStream(), targetLocation, StandardCopyOption.REPLACE_EXISTING);

        return randomFilename;
    }

    private String getFileExtension(String filename) {
        if (filename == null || !filename.contains(".")) {
            return "";
        }
        return filename.substring(filename.lastIndexOf("."));
    }

    public List<String> parseInterestsJson(String interestsJson) {
        if (!StringUtils.hasText(interestsJson)) {
            return new ArrayList<>();
        }
        String trimmed = interestsJson.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> result = new ArrayList<>();
        String[] parts = trimmed.split(",");
        for (String part : parts) {
            String token = part.trim();
            if (token.startsWith("\"") && token.endsWith("\"") && token.length() >= 2) {
                token = token.substring(1, token.length() - 1);
            } else if (token.startsWith("'") && token.endsWith("'") && token.length() >= 2) {
                token = token.substring(1, token.length() - 1);
            }
            token = token.replace("\\\"", "\"").replace("\\\\", "\\").trim();
            if (StringUtils.hasText(token)) {
                result.add(token);
            }
        }
        return result;
    }

    public String serializeInterestsJson(List<String> interests) {
        if (interests == null || interests.isEmpty()) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (String item : interests) {
            if (!StringUtils.hasText(item)) continue;
            if (!first) sb.append(",");
            sb.append("\"").append(escapeJson(item.trim())).append("\"");
            first = false;
        }
        sb.append("]");
        return sb.toString();
    }

    private String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public String formatGender(Gender gender) {
        if (gender == null) return "Chưa thiết lập";
        return switch (gender) {
            case MALE -> "Nam";
            case FEMALE -> "Nữ";
            case OTHER -> "Khác";
        };
    }

    public String formatTravelStyle(TravelStyle style) {
        if (style == null) return "Chưa thiết lập";
        return switch (style) {
            case RELAXED -> "Nghỉ dưỡng 🌴";
            case BALANCED -> "Cân bằng 🧭";
            case ADVENTUROUS -> "Khám phá / Phượt 🧗‍♂️";
        };
    }

    public String formatBudgetLevel(BudgetLevel level) {
        if (level == null) return "Chưa thiết lập";
        return switch (level) {
            case LOW -> "Tiết kiệm (Budget)";
            case MEDIUM -> "Trung bình (Mid-range)";
            case HIGH -> "Cao cấp (Luxury)";
        };
    }
}
