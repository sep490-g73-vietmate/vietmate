package com.vietmate.account.service.impl;

import com.vietmate.account.dto.ProfilePrivacyView;
import com.vietmate.account.dto.ProfilePrivacyView.Access;
import com.vietmate.account.entity.UserSettings;
import com.vietmate.account.repository.ProfileFactsQuery;
import com.vietmate.account.repository.ProfileFactsQuery.Facts;
import com.vietmate.account.service.ProfilePrivacyService;
import com.vietmate.account.service.UserSettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.Optional;

@Service
public class ProfilePrivacyServiceImpl implements ProfilePrivacyService {

    private final ProfileFactsQuery factsQuery;
    private final UserSettingsService settingsService;
    private final Clock clock;

    public ProfilePrivacyServiceImpl(ProfileFactsQuery factsQuery, UserSettingsService settingsService,
                                     Optional<Clock> clock) {
        this.factsQuery = factsQuery;
        this.settingsService = settingsService;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    @Override
    @Transactional
    public ProfilePrivacyView view(Long profileUserId, Long viewerId, boolean viewerIsAdmin) {
        Optional<Facts> found = factsQuery.facts(profileUserId);
        if (found.isEmpty()) {
            return ProfilePrivacyView.unavailable();   // MSG27, the same as a locked account (DR-54)
        }
        Facts f = found.get();
        boolean self = profileUserId.equals(viewerId);
        if (self || viewerIsAdmin) {
            return new ProfilePrivacyView(Access.FULL, null, f.getPhoneNumber(), f.getDateOfBirth(), age(f),
                    factsQuery.pastTrips(profileUserId));
        }
        if ("DEACTIVATED".equals(f.getStatus()) || "LOCKED".equals(f.getStatus())) {
            return ProfilePrivacyView.unavailable();   // MSG27 without name or avatar (UC019, DR-54)
        }
        UserSettings s = settingsService.settingsOf(profileUserId);
        String refusal = switch (s.getProfileVisibility()) {
            case PUBLIC -> null;
            case TRIP_MEMBERS -> viewerId != null && factsQuery.sharedTrips(profileUserId, viewerId) > 0 ? null
                    : "Người dùng chỉ chia sẻ hồ sơ với những người đi cùng chuyến.";
            case PRIVATE -> "Người dùng đã đặt hồ sơ ở chế độ riêng tư.";
        };
        if (refusal != null) {
            return new ProfilePrivacyView(Access.RESTRICTED, refusal, null, null, null, null);
        }
        return new ProfilePrivacyView(Access.FULL, null,
                s.isShowPhoneNumber() ? f.getPhoneNumber() : null,
                s.isShowDateOfBirth() ? f.getDateOfBirth() : null,
                age(f),
                s.isShowPastTrips() ? factsQuery.pastTrips(profileUserId) : null);
    }

    /** Age from the date of birth; the deprecated age column only when there is no date of birth. */
    private Integer age(Facts f) {
        LocalDate today = LocalDate.now(clock);
        if (f.getDateOfBirth() != null && !f.getDateOfBirth().isAfter(today)) {
            return Period.between(f.getDateOfBirth(), today).getYears();
        }
        return f.getAge();
    }
}
