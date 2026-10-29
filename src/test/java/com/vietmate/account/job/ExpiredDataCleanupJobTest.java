package com.vietmate.account.job;

import com.vietmate.account.repository.AuthTokenRepository;
import com.vietmate.account.service.IdVerificationService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.mockito.Mockito.*;

class ExpiredDataCleanupJobTest {

    @Test
    void deletesTokensExpiredForADayAndCleansReviewedPhotos() {
        AuthTokenRepository tokens = mock(AuthTokenRepository.class);
        IdVerificationService verifications = mock(IdVerificationService.class);
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        Clock clock = Clock.fixed(Instant.parse("2026-10-28T20:00:00Z"), zone);

        new ExpiredDataCleanupJob(tokens, verifications, clock).run();

        verify(tokens).deleteByExpiresAtBefore(LocalDateTime.of(2026, 10, 28, 3, 0));
        verify(verifications).cleanUpReviewedPhotos();
    }
}
