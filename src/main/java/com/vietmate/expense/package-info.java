/**
 * Module <b>expense</b> – owner: Tỉnh.
 * <p>Shared expenses, balances and settled payments.</p>
 * <ul>
 *   <li>Features / use cases: FE-06; UC61 – UC64</li>
 *   <li>Tables (database/vietmate.sql, section "expense"): expenses, expense_shares</li>
 *   <li>Templates: templates/expense/ – messages: messages/expense.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.expense;