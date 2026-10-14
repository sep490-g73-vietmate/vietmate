/**
 * Module <b>history</b> – owner: Ánh.
 * <p>Trip history, past trip details, companion reviews, recommended trips (publish, browse, clone, rate), duplicate a past trip, PDF export, view-only link.</p>
 * <ul>
 *   <li>Features / use cases: FE-07; UC65 – UC74</li>
 *   <li>Tables (database/vietmate.sql, section "history"): companion_reviews, recommended_trips, recommended_feedbacks</li>
 *   <li>Templates: templates/history/ – messages: messages/history.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.history;