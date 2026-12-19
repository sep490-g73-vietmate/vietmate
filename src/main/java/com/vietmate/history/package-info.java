/**
 * Module <b>history</b> – keeper: Bắc; coder in iteration 3: Long (decided 11/11/2026).
 * <p>Trip history, companion ratings, recommended trips.</p>
 * <ul>
 *   <li>Use cases: FE-07; UC055, UC056, UC067, UC117, UC118 (iteration 3)</li>
 *   <li>Tables (database/vietmate.sql, section "history"): companion_reviews, recommended_trips</li>
 *   <li>Templates: templates/history/ – messages: messages/history.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.history;