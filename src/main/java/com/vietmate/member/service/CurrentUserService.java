package com.vietmate.member.service;

/** Resolves the signed-in account (Spring Security name = email) to its user id for the trip modules. */
public interface CurrentUserService {

    /** @throws org.springframework.security.access.AccessDeniedException when no account has this email */
    Long requireUserId(String email);
}
