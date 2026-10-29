/**
 * Module <b>groupplan</b> – keeper: Long.
 * <p>Group planning tools: activity suggestions, polls, checklist, group notes. The new-owner vote belongs to the member module.</p>
 * <ul>
 *   <li>Use cases: FE-06; part of UC068 – UC096 (iterations 2 – 3)</li>
 *   <li>Tables (database/vietmate.sql, section "groupplan"): activity_suggestions, polls, poll_options, poll_votes, checklist_items, group_notes</li>
 *   <li>Templates: templates/groupplan/ – messages: messages/groupplan.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.groupplan;