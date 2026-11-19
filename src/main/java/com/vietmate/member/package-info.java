/**
 * Module <b>member</b> – keeper: Bắc.
 * <p>Group and permission management: invitations, members, leaving, new-owner election, group itinerary review. Owns TripPermissionService checks used by every trip module.</p>
 * <ul>
 *   <li>Use cases: FE-04; UC020 – UC022, UC057, UC059, UC060, UC063 – UC065, UC101 – UC107, UC111 (iteration 2), UC066 new-owner vote + JOB-07 OwnerVoteCloseJob (iteration 3, BR-11); TripPermissionService for every trip module</li>
 *   <li>Tables (database/vietmate.sql, section "member"): trip_members, invitations, owner_elections, owner_election_votes, trip_criteria, itinerary_reviews, review_votes</li>
 *   <li>Templates: templates/member/ – messages: messages/member.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/  job/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.member;