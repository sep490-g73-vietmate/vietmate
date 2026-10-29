package com.vietmate.expense.repository;

import com.vietmate.member.entity.TripMember;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Read-only list of the people of a trip, ACTIVE or not (a member who left keeps their balance).
 * TODO(Bắc): replace with a TripPermissionService / member service method that lists the members of a trip.
 */
public interface TripMemberLookup extends Repository<TripMember, Long> {

    @Query("select m from TripMember m where m.tripId = :tripId order by m.joinedAt")
    List<TripMember> findAllOfTrip(@Param("tripId") Long tripId);
}
