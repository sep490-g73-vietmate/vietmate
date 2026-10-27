/**
 * Module <b>member</b> – owner: Bắc.
 * <p>Group and permission management: invitations (friend, email, link), invitee suggestions, members and roles, leaving, new-owner vote, publishing / unpublishing with companion criteria. Owns TripPermissionService checks used by every trip module.</p>
 * <ul>
 *   <li>Features / use cases (53-UC list): FE-04; UC09, UC25, UC27 – UC30, UC42, UC43, UC45; TripPermissionService for every trip module</li>
 *   <li>Tables (database/vietmate.sql, section "member"): trip_members, invitations, owner_transfers, owner_transfer_votes, trip_criteria</li>
 *   <li>Templates: templates/member/ – messages: messages/member.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.member;