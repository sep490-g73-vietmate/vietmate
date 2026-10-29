package com.vietmate.itinerary.repository;

import com.vietmate.itinerary.entity.Trip;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TripRepository extends JpaRepository<Trip, Long> {

    List<Trip> findByIdInOrderByStartDateDesc(Collection<Long> ids);
}
