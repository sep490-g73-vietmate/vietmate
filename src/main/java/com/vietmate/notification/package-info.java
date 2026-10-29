/**
 * Module <b>notification</b> – keeper: Long (Tỉnh codes NotificationService, Ánh the notification page).
 * <p>In-app notification center; NotificationService is called by other modules to create notifications.</p>
 * <ul>
 *   <li>Use cases: FE-01; UC018</li>
 *   <li>Tables (database/vietmate.sql, section "notification"): notifications</li>
 *   <li>Templates: templates/notification/ – messages: messages/notification.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.notification;