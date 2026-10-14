/**
 * Module <b>account</b> – owner: Long.
 * <p>Registration, email verification, sign-in, passwords, travel profile, privacy and notification settings, public profile, friends, account verification request.</p>
 * <ul>
 *   <li>Features / use cases: FE-01; UC01 – UC13, UC83</li>
 *   <li>Tables (database/vietmate.sql, section "account"): users, travel_profiles, auth_tokens, user_settings, friendships, account_verifications</li>
 *   <li>Templates: templates/account/ – messages: messages/account.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.account;