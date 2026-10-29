package com.vietmate.discovery.repository;

import com.vietmate.discovery.entity.MatchProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MatchProfileRepository extends JpaRepository<MatchProfile, Long> {

    Optional<MatchProfile> findByUserId(Long userId);

    List<MatchProfile> findByUserIdIn(Collection<Long> userIds);
}
