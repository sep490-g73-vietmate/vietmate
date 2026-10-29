package com.vietmate.account.service;

import com.vietmate.account.dto.IdVerificationRequest;
import com.vietmate.account.dto.IdVerificationViewDto;
import com.vietmate.account.entity.IdVerification;
import com.vietmate.account.entity.IdVerificationStatus;
import com.vietmate.account.entity.User;
import com.vietmate.account.repository.IdVerificationRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.storage.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VerificationServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private IdVerificationRepository idVerificationRepository;

    @Mock
    private FileStorageService fileStorageService;

    @InjectMocks
    private VerificationServiceImpl verificationService;

    private User traveler;
    private static final byte[] VALID_JPEG_BYTES = new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 74, 70, 73, 70, 0, 1 };
    private static final byte[] VALID_PNG_BYTES = new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13 };
    private static final byte[] INVALID_BYTES = new byte[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12 };

    @BeforeEach
    void setUp() {
        traveler = new User();
        traveler.setId(10L);
        traveler.setEmail("traveler@vietmate.vn");
        traveler.setVerified(false);
    }

    @Test
    void shouldReturnUnsubmittedWhenUserHasNoRecord() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(traveler));
        when(idVerificationRepository.findTopByUserIdOrderByCreatedAtDesc(10L)).thenReturn(Optional.empty());

        IdVerificationViewDto dto = verificationService.getVerificationStatus("traveler@vietmate.vn");

        assertTrue(dto.isUnsubmitted());
        assertTrue(dto.isCanSubmit());
        assertFalse(dto.isVerified());
        assertFalse(dto.isPending());
        assertFalse(dto.isRejected());
    }

    @Test
    void shouldReturnPendingWhenUserHasPendingRecord() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(traveler));
        IdVerification pending = new IdVerification();
        pending.setStatus(IdVerificationStatus.PENDING);
        pending.setCreatedAt(LocalDateTime.now().minusHours(2));
        when(idVerificationRepository.findTopByUserIdOrderByCreatedAtDesc(10L)).thenReturn(Optional.of(pending));

        IdVerificationViewDto dto = verificationService.getVerificationStatus("traveler@vietmate.vn");

        assertTrue(dto.isPending());
        assertFalse(dto.isCanSubmit());
        assertFalse(dto.isVerified());
        assertNotNull(dto.getSubmittedAt());
    }

    @Test
    void shouldReturnRejectedWhenUserHasRejectedRecord() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(traveler));
        IdVerification rejected = new IdVerification();
        rejected.setStatus(IdVerificationStatus.REJECTED);
        rejected.setRejectReason("Ảnh CCCD bị mờ");
        rejected.setReviewedAt(LocalDateTime.now().minusDays(1));
        when(idVerificationRepository.findTopByUserIdOrderByCreatedAtDesc(10L)).thenReturn(Optional.of(rejected));

        IdVerificationViewDto dto = verificationService.getVerificationStatus("traveler@vietmate.vn");

        assertTrue(dto.isRejected());
        assertTrue(dto.isCanSubmit());
        assertEquals("Ảnh CCCD bị mờ", dto.getRejectReason());
        assertNotNull(dto.getReviewedAt());
    }

    @Test
    void shouldReturnApprovedWhenUserIsVerified() {
        traveler.setVerified(true);
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(traveler));
        IdVerification approved = new IdVerification();
        approved.setStatus(IdVerificationStatus.APPROVED);
        approved.setReviewedAt(LocalDateTime.now().minusMonths(1));
        when(idVerificationRepository.findTopByUserIdOrderByCreatedAtDesc(10L)).thenReturn(Optional.of(approved));

        IdVerificationViewDto dto = verificationService.getVerificationStatus("traveler@vietmate.vn");

        assertTrue(dto.isVerified());
        assertFalse(dto.isCanSubmit());
        assertEquals("APPROVED", dto.getStatusName());
    }

    @Test
    void shouldRejectSubmitWhenUserAlreadyVerified() {
        traveler.setVerified(true);
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(traveler));

        IdVerificationRequest request = new IdVerificationRequest();
        assertThrows(IllegalStateException.class, () ->
                verificationService.submitVerification("traveler@vietmate.vn", request));
    }

    @Test
    void shouldRejectSubmitWhenUserAlreadyHasPendingRequest() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(traveler));
        when(idVerificationRepository.existsByUserIdAndStatus(10L, IdVerificationStatus.PENDING)).thenReturn(true);

        IdVerificationRequest request = new IdVerificationRequest();
        assertThrows(IllegalStateException.class, () ->
                verificationService.submitVerification("traveler@vietmate.vn", request));
    }

    @Test
    void shouldRejectSubmitWhenMissingImage() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(traveler));
        when(idVerificationRepository.existsByUserIdAndStatus(10L, IdVerificationStatus.PENDING)).thenReturn(false);

        IdVerificationRequest request = new IdVerificationRequest();
        request.setIdCardImage(new MockMultipartFile("idCardImage", "cccd.jpg", "image/jpeg", VALID_JPEG_BYTES));
        request.setPortraitImage(null);

        assertThrows(IllegalArgumentException.class, () ->
                verificationService.submitVerification("traveler@vietmate.vn", request));
    }

    @Test
    void shouldRejectSubmitWhenFileHasInvalidExtension() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(traveler));
        when(idVerificationRepository.existsByUserIdAndStatus(10L, IdVerificationStatus.PENDING)).thenReturn(false);

        IdVerificationRequest request = new IdVerificationRequest();
        request.setIdCardImage(new MockMultipartFile("idCardImage", "cccd.pdf", "image/jpeg", VALID_JPEG_BYTES));
        request.setPortraitImage(new MockMultipartFile("portraitImage", "face.jpg", "image/jpeg", VALID_JPEG_BYTES));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                verificationService.submitVerification("traveler@vietmate.vn", request));
        assertTrue(ex.getMessage().contains("không hợp lệ"));
    }

    @Test
    void shouldRejectSubmitWhenFileHasInvalidMagicBytes() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(traveler));
        when(idVerificationRepository.existsByUserIdAndStatus(10L, IdVerificationStatus.PENDING)).thenReturn(false);

        IdVerificationRequest request = new IdVerificationRequest();
        // Disguised file: named .jpg and content-type image/jpeg, but fake content
        request.setIdCardImage(new MockMultipartFile("idCardImage", "fake.jpg", "image/jpeg", INVALID_BYTES));
        request.setPortraitImage(new MockMultipartFile("portraitImage", "face.jpg", "image/jpeg", VALID_JPEG_BYTES));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                verificationService.submitVerification("traveler@vietmate.vn", request));
        assertTrue(ex.getMessage().contains("không phải là hình ảnh hợp lệ"));
    }

    @Test
    void shouldAllowResubmitWhenPreviousWasRejectedAndSaveNewPendingRecord() throws IOException {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(traveler));
        when(idVerificationRepository.existsByUserIdAndStatus(10L, IdVerificationStatus.PENDING)).thenReturn(false);
        when(fileStorageService.storePrivateIdFile(any())).thenReturn("private/id-cards/rand1.jpg", "private/id-cards/rand2.png");

        IdVerificationRequest request = new IdVerificationRequest();
        request.setIdCardImage(new MockMultipartFile("idCardImage", "cccd.jpg", "image/jpeg", VALID_JPEG_BYTES));
        request.setPortraitImage(new MockMultipartFile("portraitImage", "face.png", "image/png", VALID_PNG_BYTES));

        assertDoesNotThrow(() -> verificationService.submitVerification("traveler@vietmate.vn", request));

        ArgumentCaptor<IdVerification> captor = ArgumentCaptor.forClass(IdVerification.class);
        verify(idVerificationRepository).save(captor.capture());
        IdVerification saved = captor.getValue();
        assertEquals(IdVerificationStatus.PENDING, saved.getStatus());
        assertEquals("private/id-cards/rand1.jpg", saved.getIdCardImagePath());
        assertEquals("private/id-cards/rand2.png", saved.getPortraitImagePath());
        assertEquals(traveler, saved.getUser());
    }
}

