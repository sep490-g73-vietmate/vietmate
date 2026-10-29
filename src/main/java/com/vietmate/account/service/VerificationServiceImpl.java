package com.vietmate.account.service;

import com.vietmate.account.dto.IdVerificationRequest;
import com.vietmate.account.dto.IdVerificationViewDto;
import com.vietmate.account.entity.IdVerification;
import com.vietmate.account.entity.IdVerificationStatus;
import com.vietmate.account.entity.User;
import com.vietmate.account.repository.IdVerificationRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.storage.FileStorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

@Service
public class VerificationServiceImpl implements VerificationService {

    private final UserRepository userRepository;
    private final IdVerificationRepository idVerificationRepository;
    private final FileStorageService fileStorageService;

    public VerificationServiceImpl(UserRepository userRepository,
                                   IdVerificationRepository idVerificationRepository,
                                   FileStorageService fileStorageService) {
        this.userRepository = userRepository;
        this.idVerificationRepository = idVerificationRepository;
        this.fileStorageService = fileStorageService;
    }

    @Override
    @Transactional(readOnly = true)
    public IdVerificationViewDto getVerificationStatus(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Người dùng không tồn tại"));

        IdVerificationViewDto dto = new IdVerificationViewDto();

        if (user.isVerified()) {
            dto.setVerified(true);
            dto.setCanSubmit(false);
            dto.setStatusName("APPROVED");
            Optional<IdVerification> latestOpt = idVerificationRepository.findTopByUserIdOrderByCreatedAtDesc(user.getId());
            if (latestOpt.isPresent()) {
                dto.setReviewedAt(latestOpt.get().getReviewedAt());
                dto.setSubmittedAt(latestOpt.get().getCreatedAt());
            }
            return dto;
        }

        Optional<IdVerification> latestOpt = idVerificationRepository.findTopByUserIdOrderByCreatedAtDesc(user.getId());
        if (latestOpt.isEmpty()) {
            dto.setUnsubmitted(true);
            dto.setCanSubmit(true);
            dto.setStatusName("UNSUBMITTED");
            return dto;
        }

        IdVerification latest = latestOpt.get();
        dto.setSubmittedAt(latest.getCreatedAt());
        dto.setReviewedAt(latest.getReviewedAt());
        dto.setRejectReason(latest.getRejectReason());

        if (latest.getStatus() == IdVerificationStatus.APPROVED) {
            dto.setVerified(true);
            dto.setCanSubmit(false);
            dto.setStatusName("APPROVED");
        } else if (latest.getStatus() == IdVerificationStatus.PENDING) {
            dto.setPending(true);
            dto.setCanSubmit(false);
            dto.setStatusName("PENDING");
        } else if (latest.getStatus() == IdVerificationStatus.REJECTED) {
            dto.setRejected(true);
            dto.setCanSubmit(true);
            dto.setStatusName("REJECTED");
        }

        return dto;
    }

    @Override
    @Transactional
    public void submitVerification(String email, IdVerificationRequest request) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Người dùng không tồn tại"));

        if (user.isVerified()) {
            throw new IllegalStateException("Tài khoản của bạn đã được xác minh trước đó.");
        }

        if (idVerificationRepository.existsByUserIdAndStatus(user.getId(), IdVerificationStatus.PENDING)) {
            throw new IllegalStateException("Bạn đang có một yêu cầu xác minh đang chờ quản trị viên duyệt.");
        }

        MultipartFile idCardImage = request.getIdCardImage();
        MultipartFile portraitImage = request.getPortraitImage();

        if (idCardImage == null || idCardImage.isEmpty() || portraitImage == null || portraitImage.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng tải lên đầy đủ cả ảnh CCCD và ảnh chân dung.");
        }

        validateImageFile(idCardImage, "ảnh CCCD");
        validateImageFile(portraitImage, "ảnh chân dung");

        try {
            String idCardPath = fileStorageService.storePrivateIdFile(idCardImage);
            String portraitPath = fileStorageService.storePrivateIdFile(portraitImage);

            IdVerification verification = new IdVerification();
            verification.setUser(user);
            verification.setIdCardImagePath(idCardPath);
            verification.setPortraitImagePath(portraitPath);
            verification.setStatus(IdVerificationStatus.PENDING);

            idVerificationRepository.save(verification);
        } catch (IOException e) {
            throw new RuntimeException("Không thể lưu trữ tệp tin xác minh. Vui lòng thử lại sau.", e);
        }
    }

    private void validateImageFile(MultipartFile file, String label) {
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.contains(".")) {
            throw new IllegalArgumentException("Tên tệp " + label + " không hợp lệ.");
        }

        String ext = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (!Arrays.asList("jpg", "jpeg", "png", "webp").contains(ext)) {
            throw new IllegalArgumentException("Định dạng " + label + " không hợp lệ. Chỉ chấp nhận tệp JPG, PNG hoặc WEBP.");
        }

        String contentType = file.getContentType();
        if (contentType == null || (!contentType.equalsIgnoreCase("image/jpeg")
                && !contentType.equalsIgnoreCase("image/jpg")
                && !contentType.equalsIgnoreCase("image/png")
                && !contentType.equalsIgnoreCase("image/webp"))) {
            throw new IllegalArgumentException("Loại nội dung của " + label + " không hợp lệ. Chỉ chấp nhận ảnh JPG, PNG hoặc WEBP.");
        }

        try (InputStream is = file.getInputStream()) {
            byte[] header = new byte[12];
            int read = is.read(header);
            if (read < 12 || !isSupportedImageSignature(header)) {
                throw new IllegalArgumentException("Nội dung tệp " + label + " không phải là hình ảnh hợp lệ (JPG, PNG, WEBP).");
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Không thể đọc tệp " + label + ".");
        }
    }

    private boolean isSupportedImageSignature(byte[] header) {
        // JPEG: FF D8 FF
        if ((header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF) {
            return true;
        }

        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((header[0] & 0xFF) == 0x89 && header[1] == 0x50 && header[2] == 0x4E && header[3] == 0x47
                && header[4] == 0x0D && header[5] == 0x0A && header[6] == 0x1A && header[7] == 0x0A) {
            return true;
        }

        // WEBP: RIFF....WEBP (header[0..3] == "RIFF" && header[8..11] == "WEBP")
        if (header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P') {
            return true;
        }

        return false;
    }
}

