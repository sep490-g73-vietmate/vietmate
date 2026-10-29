package com.vietmate.account.job;

import com.vietmate.account.repository.AuthTokenRepository;
import com.vietmate.account.service.IdVerificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * JOB-05 Expired Data Cleanup, every night at 03:00 (Asia/Ho_Chi_Minh): deletes verification codes and reset links
 * expired for more than a day, and ID photos still on disk for requests that were already decided (GBR-17).
 * Expired invitations are added here when the invitations of iteration 2 exist.
 */
@Component
public class ExpiredDataCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(ExpiredDataCleanupJob.class);

    private final AuthTokenRepository authTokenRepository;
    private final IdVerificationService idVerificationService;
    private final Clock clock;

    @Autowired
    public ExpiredDataCleanupJob(AuthTokenRepository authTokenRepository, IdVerificationService idVerificationService) {
        this(authTokenRepository, idVerificationService, Clock.systemDefaultZone());
    }

    ExpiredDataCleanupJob(AuthTokenRepository authTokenRepository, IdVerificationService idVerificationService, Clock clock) {
        this.authTokenRepository = authTokenRepository;
        this.idVerificationService = idVerificationService;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void run() {
        long tokens = authTokenRepository.deleteByExpiresAtBefore(LocalDateTime.now(clock).minusDays(1));
        int photos = idVerificationService.cleanUpReviewedPhotos();
        log.info("JOB-05: deleted {} expired codes / reset links, cleaned the photos of {} reviewed ID requests", tokens, photos);
    }
}
