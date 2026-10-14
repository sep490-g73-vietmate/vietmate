/**
 * Module <b>place</b> – owner: Tỉnh.
 * <p>Google Maps Platform (API-02 – API-05): place search and details, route and travel time, group route map, daily route sharing, live location (WebSocket).</p>
 * <ul>
 *   <li>Features / use cases: FE-02, FE-03, FE-06; UC16, UC17, UC28, UC58 – UC60</li>
 *   <li>Tables (database/vietmate.sql, section "place"): location_shares</li>
 *   <li>Templates: templates/place/ – messages: messages/place.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/  client/  websocket/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.place;