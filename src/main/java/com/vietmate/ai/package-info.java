/**
 * Module <b>ai</b> – keeper: Tùng.
 * <p>AI itinerary generation, regeneration and fix suggestions with the fine-tuned model and the place database (Qdrant). No tables of its own: results are saved through the itinerary services.</p>
 * <ul>
 *   <li>Use cases: FE-02, FE-03; UC041, UC042, UC044, UC045, UC043 with Tỉnh (iteration 2); API-01</li>
 *   <li>Tables (database/vietmate.sql): none</li>
 *   <li>Templates: templates/ai/ – messages: messages/ai.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/  client/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.ai;