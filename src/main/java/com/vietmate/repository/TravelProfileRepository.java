package com.vietmate.repository;

import com.vietmate.entity.TravelProfile;
import com.vietmate.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TravelProfileRepository extends JpaRepository<TravelProfile, Long> {
    Optional<TravelProfile> findByUser(User user);
    Optional<TravelProfile> findByUserId(Long userId);
}
