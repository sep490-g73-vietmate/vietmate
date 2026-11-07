package com.vietmate.member.service;

import com.vietmate.member.dto.MemberView;

import java.util.List;

/** UC063 View Trip Members. */
public interface TripMemberService {

    /** ACTIVE members, the Trip Owner first; only an ACTIVE member may see them (DR-13). */
    List<MemberView> list(Long tripId, Long userId);
}
