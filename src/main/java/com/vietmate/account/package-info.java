/**
 * Module <b>account</b> – keeper: Long (Long, Tỉnh and Bắc code parts of it – see docs/MODULES.md).
 * <p>Registration, email verification, sign-in, passwords, travel profile, deactivation (Long); privacy and notification settings, profile by privacy (Tỉnh); ID verification request (Bắc).</p>
 * <ul>
 *   <li>Use cases: FE-01; UC001 – UC005, UC010 – UC016 (Long, Tỉnh), UC017 (Bắc), UC019 (Tỉnh)</li>
 *   <li>Tables (database/vietmate.sql, section "account"): users, travel_profiles, auth_tokens, user_settings, id_verifications</li>
 *   <li>Templates: templates/account/ – messages: messages/account.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.account;