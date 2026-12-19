package com.vietmate.member.service;

import com.vietmate.member.dto.UserBrief;

import java.util.Optional;

/** Resolves the signed-in account (Spring Security name = email) to its user id for the trip modules. */
public interface CurrentUserService {

    Long requireUserId(String email);

    /** @throws java.util.NoSuchElementException when the account does not exist */
    UserBrief brief(Long userId);

    Optional<UserBrief> findByUsername(String username);

    Optional<UserBrief> findByEmail(String email);
}
