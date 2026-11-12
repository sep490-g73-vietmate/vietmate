/**
 * Module <b>admin</b> – keeper: Tỉnh.
 * Bắc 12/11: Admin layout with the left menu (fragments/admin :: tabs, W10-3.18).
 * <p>Violation reports and categories, user accounts lock / unlock (Tỉnh); overview and analytics, ID verification review (Bắc).</p>
 * <ul>
 *   <li>Use cases: FE-08; UC025, UC120 – UC122, UC126 – UC132 (Tỉnh), UC119, UC123 – UC125 (Bắc)</li>
 *   <li>Tables (database/vietmate.sql, section "admin"): report_categories, violation_reports</li>
 *   <li>Templates: templates/admin/ – messages: messages/admin.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.admin;