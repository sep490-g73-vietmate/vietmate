/**
 * Module <b>discovery</b> – owner: Tỉnh (moved from Tùng with the 53 use case list).
 * <p>Public trip search and filters, public trip details, match score, comparison, favourites, join requests and their review.</p>
 * <ul>
 *   <li>Features / use cases: FE-05; UC42 – UC50</li>
 *   <li>Tables (database/vietmate.sql, section "discovery"): join_requests, favorite_trips</li>
 *   <li>Templates: templates/discovery/ – messages: messages/discovery.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.discovery;