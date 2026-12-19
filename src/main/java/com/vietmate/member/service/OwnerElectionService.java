package com.vietmate.member.service;

import com.vietmate.member.dto.ElectionView;

import java.util.Optional;

/** New-owner vote when the Trip Owner wants to leave (UC065, UC066, BR-11, JOB-07). Owner: Bắc. */
public interface OwnerElectionService {

    /** UC065: the Trip Owner wants to leave; a 48-hour vote opens for the other ACTIVE members (BR-11, DR-41). */
    Long start(Long tripId, Long ownerId);

    /** The Trip Owner decides to stay; the open vote is cancelled. */
    void cancel(Long tripId, Long ownerId);

    /** UC066: an ACTIVE member votes (or changes the vote) for another ACTIVE member; one vote each (DR-42). */
    void vote(Long tripId, Long userId, Long candidateUserId);

    /** BR-11: on a tie the former owner picks one of the tied members within 24 hours. */
    void pickOnTie(Long tripId, Long ownerId, Long candidateUserId);

    /** The open vote of a trip for the members page, if there is one. */
    Optional<ElectionView> current(Long tripId, Long userId);

    /** JOB-07: closes the votes whose time is over and hands the trip to the new owner; returns how many were closed. */
    int closeDue();
}
