package com.vietmate.member.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.service.CurrentUserService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * Read-only lookup in the account module.
 * TODO(Long): replace with an account service method (e.g. findIdByEmail) when one exists.
 */
@Service
public class CurrentUserServiceImpl implements CurrentUserService {

    private final UserRepository userRepository;

    public CurrentUserServiceImpl(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Long requireUserId(String email) {
        if (email == null) {
            throw new AccessDeniedException("Not signed in");
        }
        return userRepository.findByEmail(email.trim().toLowerCase())
                .map(User::getId)
                .orElseThrow(() -> new AccessDeniedException("Unknown account"));
    }

    @Override
    @Transactional(readOnly = true)
    public UserBrief brief(Long userId) {
        return userRepository.findById(userId).map(CurrentUserServiceImpl::toBrief)
                .orElseThrow(() -> new NoSuchElementException("User " + userId));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserBrief> findByUsername(String username) {
        return userRepository.findByUsername(username.trim()).map(CurrentUserServiceImpl::toBrief);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserBrief> findByEmail(String email) {
        return userRepository.findByEmail(email.trim().toLowerCase()).map(CurrentUserServiceImpl::toBrief);
    }

    private static UserBrief toBrief(User u) {
        return new UserBrief(u.getId(), u.getUsername(), u.getFullName(), u.getEmail(), u.getAvatarUrl(), u.isVerified());
    }
}
