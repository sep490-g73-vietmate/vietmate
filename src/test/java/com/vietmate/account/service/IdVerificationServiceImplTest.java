package com.vietmate.account.service;

import com.vietmate.account.dto.IdPhoto;
import com.vietmate.account.dto.IdVerificationStatus;
import com.vietmate.account.entity.IdPhotoKind;
import com.vietmate.account.entity.IdVerification;
import com.vietmate.account.entity.User;
import com.vietmate.account.entity.VerificationStatus;
import com.vietmate.account.repository.IdVerificationRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.impl.IdVerificationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.web.MockMultipartFile;

import java.io.UncheckedIOException;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IdVerificationServiceImplTest {

    private static final Long USER = 5L;
    private static final Long ADMIN = 1L;

    @Mock IdVerificationRepository verificationRepository;
    @Mock UserRepository userRepository;
    @Mock IdPhotoStore photoStore;
    @Mock IdVerificationNotifier notifier;

    private IdVerificationServiceImpl service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new IdVerificationServiceImpl(verificationRepository, userRepository, photoStore, notifier);
        user = new User("an.nguyen@gmail.com", "an", "Nguyễn An", "hash");
        user.setId(USER);
    }

    private static MockMultipartFile jpg(String name) {
        return new MockMultipartFile(name, name + ".jpg", "image/jpeg", new byte[]{1, 2});
    }

    private IdVerification pendingRequest() {
        IdVerification v = new IdVerification();
        v.setId(9L);
        v.setUserId(USER);
        v.setIdCardImagePath("card.jpg");
        v.setIdCardBackImagePath("back.jpg");
        v.setPortraitImagePath("face.png");
        when(verificationRepository.findById(9L)).thenReturn(Optional.of(v));
        return v;
    }

    @Test
    void submitStoresTheThreePhotosAsAPendingRequest() {
        when(userRepository.findById(USER)).thenReturn(Optional.of(user));
        when(photoStore.save(any())).thenReturn("card.jpg", "back.jpg", "face.jpg");

        service.submit(USER, jpg("idCard"), jpg("idCardBack"), jpg("portrait"));

        ArgumentCaptor<IdVerification> saved = ArgumentCaptor.forClass(IdVerification.class);
        verify(verificationRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(VerificationStatus.PENDING);
        assertThat(saved.getValue().getUserId()).isEqualTo(USER);
        assertThat(saved.getValue().getIdCardImagePath()).isEqualTo("card.jpg");
        assertThat(saved.getValue().getIdCardBackImagePath()).isEqualTo("back.jpg");
        assertThat(saved.getValue().getPortraitImagePath()).isEqualTo("face.jpg");
    }

    @Test
    void submitIsRefusedWhenVerifiedOrAlreadyWaiting() {
        when(userRepository.findById(USER)).thenReturn(Optional.of(user));
        user.setVerified(true);
        assertThatThrownBy(() -> service.submit(USER, jpg("a"), jpg("a2"), jpg("b"))).isInstanceOf(VerificationRuleException.class);

        user.setVerified(false);
        when(verificationRepository.existsByUserIdAndStatus(USER, VerificationStatus.PENDING)).thenReturn(true);
        assertThatThrownBy(() -> service.submit(USER, jpg("a"), jpg("a2"), jpg("b"))).isInstanceOf(VerificationRuleException.class);
        verifyNoInteractions(photoStore);
    }

    @Test
    void submitNeedsThreeJpgOrPngPhotosOfAtMostFiveMegabytes() {
        when(userRepository.findById(USER)).thenReturn(Optional.of(user));
        MockMultipartFile pdf = new MockMultipartFile("idCard", "cccd.pdf", "application/pdf", new byte[]{1});
        MockMultipartFile big = new MockMultipartFile("portrait", "face.png", "image/png",
                new byte[(int) IdVerificationServiceImpl.MAX_PHOTO_BYTES + 1]);
        MockMultipartFile empty = new MockMultipartFile("portrait", "", "image/png", new byte[0]);

        assertThatThrownBy(() -> service.submit(USER, pdf, jpg("b"), jpg("p"))).isInstanceOf(VerificationRuleException.class);
        assertThatThrownBy(() -> service.submit(USER, jpg("c"), jpg("b"), big)).isInstanceOf(VerificationRuleException.class);
        assertThatThrownBy(() -> service.submit(USER, jpg("c"), empty, jpg("p"))).isInstanceOf(VerificationRuleException.class);
        assertThatThrownBy(() -> service.submit(USER, jpg("c"), null, jpg("p"))).isInstanceOf(VerificationRuleException.class);
        verify(verificationRepository, never()).save(any());
    }

    @Test
    void statusShowsTheLatestRequest() {
        when(userRepository.findById(USER)).thenReturn(Optional.of(user));
        IdVerification v = new IdVerification();
        v.setStatus(VerificationStatus.REJECTED);
        v.setRejectReason("Ảnh mờ");
        when(verificationRepository.findFirstByUserIdOrderByCreatedAtDesc(USER)).thenReturn(Optional.of(v));

        IdVerificationStatus s = service.status(USER);

        assertThat(s.latestStatus()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(s.rejectReason()).isEqualTo("Ảnh mờ");
        assertThat(s.canSubmit()).isTrue();
    }

    @Test
    void approveVerifiesTheAccountDeletesThePhotosAndTellsTheUser() {
        IdVerification v = pendingRequest();
        when(userRepository.findById(USER)).thenReturn(Optional.of(user));

        service.approve(9L, ADMIN);

        assertThat(v.getStatus()).isEqualTo(VerificationStatus.APPROVED);
        assertThat(v.getReviewedBy()).isEqualTo(ADMIN);
        assertThat(v.getReviewedAt()).isNotNull();
        assertThat(v.getIdCardImagePath()).isNull();
        assertThat(v.getPortraitImagePath()).isNull();
        assertThat(user.isVerified()).isTrue();
        verify(photoStore).delete("card.jpg");
        verify(photoStore).delete("back.jpg");
        verify(photoStore).delete("face.png");
        verify(notifier).approved(user);
    }

    @Test
    void rejectNeedsAReasonAndKeepsTheAccountUnverified() {
        IdVerification v = pendingRequest();
        assertThatThrownBy(() -> service.reject(9L, ADMIN, "  ")).isInstanceOf(VerificationRuleException.class);
        assertThatThrownBy(() -> service.reject(9L, ADMIN, "x".repeat(501))).isInstanceOf(VerificationRuleException.class);

        when(userRepository.findById(USER)).thenReturn(Optional.of(user));
        service.reject(9L, ADMIN, " Ảnh CCCD bị mờ ");

        assertThat(v.getStatus()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(v.getRejectReason()).isEqualTo("Ảnh CCCD bị mờ");
        assertThat(v.getIdCardImagePath()).isNull();
        assertThat(user.isVerified()).isFalse();
        verify(notifier).rejected(user, "Ảnh CCCD bị mờ");
    }

    @Test
    void aDecidedRequestCannotBeDecidedAgain() {
        IdVerification v = pendingRequest();
        v.setStatus(VerificationStatus.APPROVED);

        assertThatThrownBy(() -> service.approve(9L, ADMIN)).isInstanceOf(VerificationRuleException.class);
        assertThatThrownBy(() -> service.reject(9L, ADMIN, "lý do")).isInstanceOf(VerificationRuleException.class);
        verifyNoInteractions(notifier);
    }

    @Test
    void photoOfAPendingRequestIsServedAndADeletedOneIsNotFound() {
        IdVerification v = pendingRequest();
        ByteArrayResource body = new ByteArrayResource(new byte[]{1});
        when(photoStore.load("face.png")).thenReturn(body);

        IdPhoto p = service.photo(9L, IdPhotoKind.PORTRAIT);
        assertThat(p.resource()).isSameAs(body);
        assertThat(p.contentType()).isEqualTo("image/png");

        v.setIdCardImagePath(null);
        assertThatThrownBy(() -> service.photo(9L, IdPhotoKind.ID_CARD)).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void failedPhotoDeleteKeepsThePathForTheNightlyJob() {
        IdVerification v = pendingRequest();
        when(userRepository.findById(USER)).thenReturn(Optional.of(user));
        doThrow(new UncheckedIOException(new IOException("locked"))).when(photoStore).delete("card.jpg");

        service.approve(9L, ADMIN);

        assertThat(v.getStatus()).isEqualTo(VerificationStatus.APPROVED);
        assertThat(v.getIdCardImagePath()).isEqualTo("card.jpg");
    }

    @Test
    void cleanUpDeletesPhotosLeftByDecidedRequests() {
        IdVerification v = new IdVerification();
        v.setStatus(VerificationStatus.REJECTED);
        v.setIdCardImagePath("old.jpg");
        v.setReviewedAt(LocalDateTime.now().minusDays(2));
        when(verificationRepository.findDecidedWithPhotos()).thenReturn(List.of(v));

        assertThat(service.cleanUpReviewedPhotos()).isEqualTo(1);
        assertThat(v.getIdCardImagePath()).isNull();
        verify(photoStore).delete("old.jpg");
    }
}
