package com.vietmate.member.service.impl;

import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.member.dto.MemberView;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.TripMemberService;
import com.vietmate.member.service.TripPermissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
public class TripMemberServiceImpl implements TripMemberService {

    private final TripMemberRepository memberRepository;
    private final TripPermissionService permissionService;
    private final CurrentUserService currentUserService;
    private final CompanionReviewRepository reviewRepository;

    public TripMemberServiceImpl(TripMemberRepository memberRepository, TripPermissionService permissionService,
                                 CurrentUserService currentUserService, CompanionReviewRepository reviewRepository) {
        this.memberRepository = memberRepository;
        this.permissionService = permissionService;
        this.currentUserService = currentUserService;
        this.reviewRepository = reviewRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<MemberView> list(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        return memberRepository.findByTripIdAndStatus(tripId, MemberStatus.ACTIVE).stream()
                .sorted(Comparator.comparing((TripMember m) -> m.getRole() != TripRole.OWNER)
                        .thenComparing(TripMember::getJoinedAt))
                .map(m -> {
                    UserBrief u = currentUserService.brief(m.getUserId());
                    return new MemberView(u.id(), u.fullName(), u.username(), u.avatarUrl(), m.getRole(), m.getJoinedAt(),
                            reviewRepository.getAverageRatingForUser(u.id()));
                })
                .toList();
    }
}
