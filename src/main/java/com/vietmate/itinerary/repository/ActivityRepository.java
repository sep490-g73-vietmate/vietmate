package com.vietmate.itinerary.repository;

import com.vietmate.itinerary.entity.Activity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityRepository extends JpaRepository<Activity, Long> {
}
