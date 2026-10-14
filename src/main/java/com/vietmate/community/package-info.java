/**
 * Module <b>community</b> – owner: Long.
 * <p>Travel group feed: posts with photos, comments, group chat (WebSocket, GBR-07 – GBR-09).</p>
 * <ul>
 *   <li>Features / use cases: FE-06; UC51 – UC53</li>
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