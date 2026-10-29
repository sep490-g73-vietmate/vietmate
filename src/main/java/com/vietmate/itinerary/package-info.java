/**
 * Module <b>itinerary</b> – keeper: Bắc.
 * <p>Itineraries and trips: my itineraries, basic information, days, activities (add, edit, reorder, lock, custom places), transport details with vehicle photo and booking receipt, publishing. Owns the Trip entity; other modules read trips through ItineraryService.</p>
 * <ul>
 *   <li>Use cases: FE-02, FE-03; UC026 – UC040 (iteration 1), UC046 – UC050 (iteration 2); UC041 – UC045 with the ai module</li>
 *   <li>Tables (database/vietmate.sql, section "itinerary"): trips, itinerary_days, activities, budget_items, transports, feasibility_checks</li>
 *   <li>Templates: templates/itinerary/ – messages: messages/itinerary.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.itinerary;