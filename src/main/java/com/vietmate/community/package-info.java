/**
 * Module <b>community</b> – keeper: Long.
 * <p>Travel group: chat, posts with photos, comments, album.</p>
 * <ul>
 *   <li>Use cases: FE-06; UC068 – UC070, UC112, UC113, posts, comments and album of UC071 – UC096 (iteration 2)</li>
 *   <li>Tables (database/vietmate.sql, section "community"): posts, photos, comments, messages</li>
 *   <li>Templates: templates/community/ – messages: messages/community.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/  websocket/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.community;