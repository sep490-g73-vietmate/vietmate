package com.vietmate.account.service;

import com.vietmate.account.dto.PublicUserProfileDto;

public interface UserProfileService {

    PublicUserProfileDto getPublicProfile(String targetUsername, String viewerEmail, boolean isViewerAdmin);

    boolean doUsersShareActiveTrip(Long user1Id, Long user2Id);
}

