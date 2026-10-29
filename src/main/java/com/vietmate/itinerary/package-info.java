/**
 * Module <b>itinerary</b> – owner: Bắc.
 * <p>Trips and their itinerary: blank itinerary, saved itineraries, trip details, budget, booking files, calendar export, reminders, editing / reordering / locking activities, custom places, transit details. Owns the Trip entity; other modules read trips through ItineraryService.</p>
 * <ul>
 *   <li>Features / use cases (53-UC list): FE-02, FE-03; UC12 Manage My Itineraries, UC13 Manage Transport Details, UC18 – UC20, UC23, UC41 (UC14 – UC17 with the ai module)</li>
 *   <li>Tables (database/vietmate.sql, section "itinerary"): trips, itinerary_days, activities, transports, budget_items, reminders</li>
 *   <li>Templates: templates/itinerary/ – messages: messages/itinerary.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.itinerary;