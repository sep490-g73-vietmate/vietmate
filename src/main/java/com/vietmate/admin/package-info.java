/**
 * Module <b>admin</b> – owner: Tỉnh.
 * <p>Violation reports (user form and Admin handling), report categories, Admin dashboard, user accounts (lock / unlock, account verification review), recommended trip moderation.</p>
 * <ul>
 *   <li>Features / use cases: FE-08; UC75, UC77 – UC81, UC84</li>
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