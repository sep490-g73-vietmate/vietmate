package com.vietmate.member.service;

import java.time.LocalDateTime;

/** Owner elections (UC066, GBR-11). Only the closing step (JOB-07) exists so far; starting a vote and voting are UC066 (iteration 3). */
public interface OwnerElectionService {

    /**
     * JOB-07: closes the OPEN elections that are due at {@code now} (48 hours passed, or every member voted):
     * <ul>
     *   <li>one member with the most votes becomes Trip Owner (VOTE);</li>
     *   <li>a tie gives the former owner 24 hours to pick; after that the earliest-joined of the tied members wins (EARLIEST_MEMBER);</li>
     *   <li>no votes: the earliest-joined member wins (EARLIEST_MEMBER);</li>
     *   <li>no other ACTIVE member: the owner cannot leave, the election is CANCELLED.</li>
     * </ul>
     * The former owner becomes a LEFT member and the whole group is told. One transaction per election: a failure keeps
     * the former owner and is retried on the next run.
     *
     * @return how many elections were closed (COMPLETED or CANCELLED)
     */
    int closeDue(LocalDateTime now);
}
