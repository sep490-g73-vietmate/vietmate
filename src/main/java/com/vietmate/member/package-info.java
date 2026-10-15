/**
 * Module <b>member</b> – owner: Bắc.
 * <p>Group and permission management: invitations (friend, email, link), invitee suggestions, members and roles, leaving, new-owner vote, publishing / unpublishing with companion criteria. Owns TripPermissionService checks used by every trip module.</p>
 * <ul>
 *   <li>Features / use cases: FE-04; UC33 – UC41, UC82</li>
 *   <li>Tables (database/vietmate.sql, section "member"): trip_members, invitations, invite_suggestions, owner_transfers, owner_transfer_votes, trip_criteria</li>
 *   <li>Templates: templates/member/ – messages: messages/member.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.member;