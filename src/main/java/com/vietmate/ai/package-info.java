/**
 * Module <b>ai</b> – owner: Tùng.
 * <p>Google Gemini integration (API-01): AI itinerary generation, AI feasibility check, regenerate a section, alternative places, meal suggestions. No tables of its own: results are saved through the itinerary services.</p>
 * <ul>
 *   <li>Features / use cases: FE-02, FE-03; UC15, UC24, UC27, UC29 (+ meal suggestions)</li>
 *   <li>Tables (database/vietmate.sql, section "ai"): none</li>
 *   <li>Templates: templates/ai/ – messages: messages/ai.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/  client/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.ai;