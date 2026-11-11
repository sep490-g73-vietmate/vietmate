/**
 * Module <b>place</b> – keeper: Tỉnh (Tùng reviews place search and route).
 * Bắc 12/11: map tiles through the server (MapTileController, DEF-17), category search (DEF-16), PlaceStatsService for the home page.
 * <p>Google Maps Platform (API-02 – API-05): place search and details, trip route and travel time, live location (WebSocket).</p>
 * <ul>
 *   <li>Use cases: FE-02, FE-03, FE-06; UC031, UC058 (iteration 1), UC061, UC062 (iteration 2)</li>
 *   <li>Tables (database/vietmate.sql, section "place"): places, location_shares</li>
 *   <li>Templates: templates/place/ – messages: messages/place.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/  client/  websocket/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.place;