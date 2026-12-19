package com.vietmate.account.job;

import com.vietmate.account.repository.AuthTokenRepository;
import com.vietmate.account.service.IdVerificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.*;

class ExpiredDataCleanupJobTest {

    @Test
    @DisplayName("JOB-05: Deletes auth tokens expired for over 24h and cleans reviewed ID verification photos")
    void deletesTokensExpiredForADayAndCleansReviewedPhotos() {
        AuthTokenRepository tokens = mock(AuthTokenRepository.class);
        IdVerificationService verifications = mock(IdVerificationService.class);
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        Clock clock = Clock.fixed(Instant.parse("2026-10-28T20:00:00Z"), zone);

        new ExpiredDataCleanupJob(tokens, verifications, clock).run();

        verify(tokens).deleteByExpiresAtBefore(LocalDateTime.of(2026, 10, 28, 3, 0));
        verify(verifications).cleanUpReviewedPhotos();
    }

    @Test
    @DisplayName("JOB-05 Boundary: Completes cleanly when zero expired tokens and zero reviewed photos exist")
    void handlesZeroExpiredTokensAndExactOneDayCutoffBoundary() {
        AuthTokenRepository tokens = mock(AuthTokenRepository.class);
        IdVerificationService verifications = mock(IdVerificationService.class);
        when(tokens.deleteByExpiresAtBefore(any(LocalDateTime.class))).thenReturn(0L);
        when(verifications.cleanUpReviewedPhotos()).thenReturn(0);

        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        Clock clock = Clock.fixed(Instant.parse("2026-11-01T19:59:59Z"), zone);

        ExpiredDataCleanupJob job = new ExpiredDataCleanupJob(tokens, verifications, clock);
        assertDoesNotThrow(job::run);

        verify(tokens).deleteByExpiresAtBefore(LocalDateTime.of(2026, 11, 1, 2, 59, 59));
        verify(verifications).cleanUpReviewedPhotos();
    }
}
