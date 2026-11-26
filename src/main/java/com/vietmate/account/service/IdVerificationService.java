package com.vietmate.account.service;

import com.vietmate.account.dto.IdPhoto;
import com.vietmate.account.dto.IdVerificationItem;
import com.vietmate.account.dto.IdVerificationStatus;
import com.vietmate.account.entity.IdPhotoKind;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * UC017 Submit ID Verification and UC123 – UC125 (Admin reviews the requests). GBR-17: verification is manual,
 * the photos are seen only by the Admin and deleted after the decision; only verified accounts publish trips.
 */
public interface IdVerificationService {

    IdVerificationStatus status(Long userId);

    /**
     * Sends the front and back of the ID card and the portrait photo (JPG or PNG, at most 5 MB each).
     * @throws VerificationRuleException MSG38 when already verified or a request is waiting, MSG37 for a bad photo
     */
    void submit(Long userId, MultipartFile idCard, MultipartFile idCardBack, MultipartFile portrait);

    /** UC123: pending requests, oldest first. */
    List<IdVerificationItem> pending();

    IdVerificationItem detail(Long verificationId);

    /** The Admin opens a photo of a pending request. */
    IdPhoto photo(Long verificationId, IdPhotoKind kind);

    /** UC124: the account becomes verified, the photos are deleted and the user is told. */
    void approve(Long verificationId, Long adminId);

    /** UC125: a reason is required; the photos are deleted and the user may send a new request. */
    void reject(Long verificationId, Long adminId, String reason);

    /** JOB-05: deletes photos left on disk for requests that were already decided; returns how many requests were cleaned. */
    int cleanUpReviewedPhotos();
}
