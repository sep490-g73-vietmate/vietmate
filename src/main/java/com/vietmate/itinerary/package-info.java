/**
 * Module <b>itinerary</b> – owner: Bắc.
 * <p>Trips and their itinerary: blank itinerary, saved itineraries, trip details, budget, booking files, calendar export, reminders, editing / reordering / locking activities, custom places, transit details. Owns the Trip entity; other modules read trips through ItineraryService.</p>
 * <ul>
 *   <li>Features / use cases: FE-02, FE-03; UC14, UC18 – UC23, UC25, UC26, UC30 – UC32</li>
 *   <li>Tables (database/vietmate.sql, section "itinerary"): trips, itinerary_days, activities, budget_items, booking_files, reminders</li>
 *   <li>Templates: templates/itinerary/ – messages: messages/itinerary.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.itinerary;