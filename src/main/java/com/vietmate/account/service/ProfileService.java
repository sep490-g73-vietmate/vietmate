package com.vietmate.account.service;

import com.vietmate.account.dto.ProfileUpdateForm;
import com.vietmate.account.dto.PublicProfileDto;
import com.vietmate.account.entity.*;
import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class ProfileService {

    private final UserRepository userRepository;
    private final TravelProfileRepository travelProfileRepository;
    private final CompanionReviewRepository companionReviewRepository;

    @Value("${vietmate.upload.avatar-dir:uploads/avatars}")
    private String avatarUploadDir;

    private static final long MAX_AVATAR_SIZE = 2 * 1024 * 1024; // 2MB
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".webp");
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp", "image/pjpeg"
    );

    public ProfileService(UserRepository userRepository,
                          TravelProfileRepository travelProfileRepository,
                          CompanionReviewRepository companionReviewRepository) {
        this.userRepository = userRepository;
        this.travelProfileRepository = travelProfileRepository;
        this.companionReviewRepository = companionReviewRepository;
    }

    @Transactional(readOnly = true)
    public ProfileUpdateForm getProfileFormByEmail(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng với email: " + email));

        TravelProfile profile = travelProfileRepository.findByUser(user)
                .orElseGet(() -> new TravelProfile(user));

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName(user.getFullName());
        form.setCurrentAvatarUrl(user.getAvatarUrl());
        form.setAge(profile.getAge());
        form.setGender(profile.getGender());
        form.setBio(profile.getBio());
        form.setBudgetLevel(profile.getBudgetLevel());
        form.setTravelStyle(profile.getTravelStyle());
        form.setInterests(parseInterestsJson(profile.getInterests()));

        return form;
    }

    @Transactional
    public void updateProfile(String email, ProfileUpdateForm form) throws IOException {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng với email: " + email));

        // 1. Cập nhật họ tên
        if (StringUtils.hasText(form.getFullName())) {
            user.setFullName(form.getFullName().trim());
        }

        // 2. Xử lý upload avatar (nếu có)
        MultipartFile avatarFile = form.getAvatarFile();
        if (avatarFile != null && !avatarFile.isEmpty()) {
            validateAvatarFile(avatarFile);
            String savedFilename = storeAvatarFile(avatarFile);
            user.setAvatarUrl("/uploads/avatars/" + savedFilename);
        }

        // 3. Cập nhật travel_profile
        TravelProfile profile = travelProfileRepository.findByUser(user)
                .orElseGet(() -> {
                    TravelProfile newProfile = new TravelProfile(user);
                    return travelProfileRepository.save(newProfile);
                });

        profile.setAge(form.getAge());
        profile.setGender(form.getGender());
        profile.setBio(form.getBio() != null ? form.getBio().trim() : null);
        profile.setBudgetLevel(form.getBudgetLevel());
        profile.setTravelStyle(form.getTravelStyle());

        // interests lưu JSON array
        String interestsJson = serializeInterestsJson(form.getInterests());
        profile.setInterests(interestsJson);

        userRepository.save(user);
        travelProfileRepository.save(profile);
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

        // BR-13: Điểm = trung bình companion_review.rating, chưa có dữ liệu thì hiện "Chưa có đánh giá"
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
