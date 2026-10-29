/**
 * Module <b>expense</b> – keeper: Tỉnh.
 * <p>Shared expenses, member debts and settlements.</p>
 * <ul>
 *   <li>Use cases: FE-06; UC097 – UC100, UC114 – UC116 (iteration 3)</li>
 *   <li>Tables (database/vietmate.sql, section "expense"): expenses, expense_shares, settlements</li>
 *   <li>Templates: templates/expense/ – messages: messages/expense.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.expense;