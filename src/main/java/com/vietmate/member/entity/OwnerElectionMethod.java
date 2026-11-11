package com.vietmate.member.entity;

/** owner_elections.method (GBR-11, DR-43): most votes, the former owner's pick on a tie, or the earliest member. */
public enum OwnerElectionMethod {
    VOTE, TIE_PICK, EARLIEST_MEMBER
}
