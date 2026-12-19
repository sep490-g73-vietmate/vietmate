package com.vietmate.account.service.impl;

import com.vietmate.account.dto.IdPhoto;
import com.vietmate.account.dto.IdVerificationItem;
import com.vietmate.account.dto.IdVerificationStatus;
import com.vietmate.account.entity.IdPhotoKind;
import com.vietmate.account.entity.IdVerification;
import com.vietmate.account.entity.User;
import com.vietmate.account.entity.VerificationStatus;
import com.vietmate.account.repository.IdVerificationRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.IdPhotoStore;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.account.service.IdVerificationNotifier;
import com.vietmate.account.service.IdVerificationService;
import com.vietmate.account.service.VerificationRuleException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
public class IdVerificationServiceImpl implements IdVerificationService {

    private static final Logger log = LoggerFactory.getLogger(IdVerificationServiceImpl.class);

    public static final long MAX_PHOTO_BYTES = 5L * 1024 * 1024;
    static final int MAX_REASON_LENGTH = 500;

    static final String MSG37 = "Vui lòng tải lên ảnh JPG hoặc PNG cho mặt trước, mặt sau CCCD và ảnh chân dung.";
    static final String MSG38 = "Tài khoản của bạn đã được xác minh hoặc yêu cầu đang được xem xét.";

    private static final Map<String, String> PHOTO_TYPES = Map.of(
            ".jpg", "image/jpeg", ".jpeg", "image/jpeg", ".png", "image/png");

    private final IdVerificationRepository verificationRepository;
    private final UserRepository userRepository;
    private final IdPhotoStore photoStore;
    private final IdVerificationNotifier notifier;

    public IdVerificationServiceImpl(IdVerificationRepository verificationRepository, UserRepository userRepository,
                                     IdPhotoStore photoStore, IdVerificationNotifier notifier) {
        this.verificationRepository = verificationRepository;
        this.userRepository = userRepository;
        this.photoStore = photoStore;
        this.notifier = notifier;
    }

    @Override
    @Transactional(readOnly = true)
    public IdVerificationStatus status(Long userId) {
        User user = user(userId);
        return verificationRepository.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .map(v -> new IdVerificationStatus(user.isVerified(), v.getStatus(), v.getCreatedAt(), v.getRejectReason()))
                .orElse(new IdVerificationStatus(user.isVerified(), null, null, null));
    }

    @Override
    @Transactional
    public void submit(Long userId, MultipartFile idCard, MultipartFile idCardBack, MultipartFile portrait) {
        User user = user(userId);
        if (user.isVerified() || verificationRepository.existsByUserIdAndStatus(userId, VerificationStatus.PENDING)) {
            throw new VerificationRuleException(MSG38);
        }
        checkPhoto(idCard);
        checkPhoto(idCardBack);
        checkPhoto(portrait);
        IdVerification v = new IdVerification();
        v.setUserId(userId);
        v.setIdCardImagePath(photoStore.save(idCard));
        v.setIdCardBackImagePath(photoStore.save(idCardBack));
        v.setPortraitImagePath(photoStore.save(portrait));
        verificationRepository.save(v);
    }

    @Override
    @Transactional(readOnly = true)
    public List<IdVerificationItem> pending() {
        return verificationRepository.findByStatusOrderByCreatedAtAsc(VerificationStatus.PENDING).stream()
                .map(this::item)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public IdVerificationItem detail(Long verificationId) {
        return item(load(verificationId));
    }

    @Override
    @Transactional(readOnly = true)
    public IdPhoto photo(Long verificationId, IdPhotoKind kind) {
        IdVerification v = load(verificationId);
        String path = switch (kind) {
            case ID_CARD -> v.getIdCardImagePath();
            case ID_CARD_BACK -> v.getIdCardBackImagePath();
            case PORTRAIT -> v.getPortraitImagePath();
        };
        if (path == null) {
            throw new NoSuchElementException("The " + kind + " photo of request " + verificationId + " was deleted");
        }
        return new IdPhoto(photoStore.load(path), PHOTO_TYPES.getOrDefault(extensionOf(path), "application/octet-stream"));
    }

    @Override
    @Transactional
    public void approve(Long verificationId, Long adminId) {
        IdVerification v = pendingRequest(verificationId);
        decide(v, adminId, VerificationStatus.APPROVED, null);
        User user = user(v.getUserId());
        user.setVerified(true);
        notifier.approved(user);
    }

    @Override
    @Transactional
    public void reject(Long verificationId, Long adminId, String reason) {
        String r = reason == null ? "" : reason.trim();
        if (r.isEmpty()) {
            throw new VerificationRuleException("Hãy nhập lý do từ chối.");
        }
        if (r.length() > MAX_REASON_LENGTH) {
            throw new VerificationRuleException("Lý do tối đa " + MAX_REASON_LENGTH + " ký tự.");
        }
        IdVerification v = pendingRequest(verificationId);
        decide(v, adminId, VerificationStatus.REJECTED, r);
        notifier.rejected(user(v.getUserId()), r);
    }

    @Override
    @Transactional
    public int cleanUpReviewedPhotos() {
        List<IdVerification> left = verificationRepository.findDecidedWithPhotos();
        left.forEach(this::deletePhotos);
        return left.size();
    }

    // ---- helpers ----

    private void decide(IdVerification v, Long adminId, VerificationStatus status, String reason) {
        v.setStatus(status);
        v.setReviewedBy(adminId);
        v.setReviewedAt(LocalDateTime.now());
        v.setRejectReason(reason);
        deletePhotos(v);
    }

    /** GBR-17: photos are deleted after the decision; a failed delete keeps the path so that JOB-05 tries again. */
    private void deletePhotos(IdVerification v) {
        try {
            photoStore.delete(v.getIdCardImagePath());
            v.setIdCardImagePath(null);
            photoStore.delete(v.getIdCardBackImagePath());
            v.setIdCardBackImagePath(null);
            photoStore.delete(v.getPortraitImagePath());
            v.setPortraitImagePath(null);
        } catch (UncheckedIOException | FileStorageException e) {
            log.warn("Could not delete the photos of ID verification {}: {}", v.getId(), e.getMessage());
        }
    }

    private IdVerification pendingRequest(Long verificationId) {
        IdVerification v = load(verificationId);
        if (v.getStatus() != VerificationStatus.PENDING) {
            throw new VerificationRuleException("Yêu cầu này đã được xử lý.");
        }
        return v;
    }

    private IdVerification load(Long verificationId) {
        return verificationRepository.findById(verificationId)
                .orElseThrow(() -> new NoSuchElementException("ID verification " + verificationId + " not found"));
    }

    private User user(Long userId) {
        return userRepository.findById(userId).orElseThrow(() -> new NoSuchElementException("User " + userId + " not found"));
    }

    private IdVerificationItem item(IdVerification v) {
        User u = user(v.getUserId());
        boolean hasPhotos = v.getIdCardImagePath() != null && v.getIdCardBackImagePath() != null
                && v.getPortraitImagePath() != null;
        return new IdVerificationItem(v.getId(), u.getId(), u.getFullName(), u.getUsername(), u.getEmail(),
                v.getCreatedAt(), v.getStatus(), hasPhotos, v.getRejectReason());
    }

    /** MSG37: JPG or PNG, extension and declared type both match, at most 5 MB. */
    private static void checkPhoto(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new VerificationRuleException(MSG37);
        }
        String ext = extensionOf(file.getOriginalFilename());
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!PHOTO_TYPES.containsKey(ext) || !PHOTO_TYPES.get(ext).equals(type)) {
            throw new VerificationRuleException(MSG37);
        }
        if (file.getSize() > MAX_PHOTO_BYTES) {
            throw new VerificationRuleException("Mỗi ảnh tối đa 5 MB.");
        }
    }

    private static String extensionOf(String name) {
        if (name == null || name.lastIndexOf('.') < 0) {
            return "";
        }
        return name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
    }
}
