/**
 * Module <b>notification</b> – owner: Ánh.
 * <p>In-app notification center; NotificationService is called by other modules to create notifications.</p>
 * <ul>
 *   <li>Features / use cases: FE-08; UC76</li>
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