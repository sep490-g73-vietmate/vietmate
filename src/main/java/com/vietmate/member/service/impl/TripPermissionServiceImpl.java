package com.vietmate.member.service.impl;

import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.TripPermissionService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class TripPermissionServiceImpl implements TripPermissionService {

    private final TripMemberRepository memberRepository;

    public TripPermissionServiceImpl(TripMemberRepository memberRepository) {
        this.memberRepository = memberRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isActiveMember(Long tripId, Long userId) {
        if (tripId == null || userId == null) {
            return false;
        }
        return memberRepository.findByTripIdAndUserId(tripId, userId)
                .map(m -> m.getStatus() == MemberStatus.ACTIVE)
                .orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isOwner(Long tripId, Long userId) {
        if (tripId == null || userId == null) {
            return false;
        }
        return memberRepository.findByTripIdAndUserId(tripId, userId)
                .map(m -> m.getStatus() == MemberStatus.ACTIVE && m.getRole() == TripRole.OWNER)
                .orElse(false);
    }

    @Override
    public void requireMember(Long tripId, Long userId) {
        if (!isActiveMember(tripId, userId)) {
            throw new AccessDeniedException("Not a member of trip " + tripId);
        }
    }

    @Override
    public void requireOwner(Long tripId, Long userId) {
        if (!isOwner(tripId, userId)) {
            throw new AccessDeniedException("Only the Trip Owner can change trip " + tripId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> activeTripIds(Long userId) {
        return memberRepository.findTripIds(userId, MemberStatus.ACTIVE);
    }

    @Override
    @Transactional(readOnly = true)
    public long activeMemberCount(Long tripId) {
        return memberRepository.countByTripIdAndStatus(tripId, MemberStatus.ACTIVE);
    }

    @Override
    @Transactional
    public void addOwner(Long tripId, Long userId) {
        if (memberRepository.findByTripIdAndUserId(tripId, userId).isPresent()) {
            throw new IllegalStateException("User " + userId + " is already in trip " + tripId);
        }
        memberRepository.save(new TripMember(tripId, userId, TripRole.OWNER));
    }

    @Override
    @Transactional
    public void addMember(Long tripId, Long userId) {
        TripMember member = memberRepository.findByTripIdAndUserId(tripId, userId)
                .orElseGet(() -> new TripMember(tripId, userId, TripRole.MEMBER));
        member.setStatus(MemberStatus.ACTIVE);
        member.setLeftAt(null);
        memberRepository.save(member);
    }
}
