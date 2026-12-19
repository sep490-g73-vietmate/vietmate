/**
 * Module <b>common</b> – keeper: Tỉnh (config, security, exception, mail, storage, job, util) + Long (web: layout, CSS). SCR-01 landing page coded by Bắc (29/10, redone 12/11 W10-3.16); smooth navigation static/js/nav.js by Bắc (W10-3.19).
 * <p>Shared infrastructure used by every module. Sub-packages: config, security, exception, mail (Gmail SMTP sender, API-06), util, web (landing page, dev index).</p>
 * <ul>
 *   <li>Features / use cases: Shared; –</li>
 *   <li>Tables (database/vietmate.sql, section "common"): none</li>
 *   <li>Templates: templates/common/ – messages: messages/common.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   config/ security/ exception/ mail/ util/ web/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.common;