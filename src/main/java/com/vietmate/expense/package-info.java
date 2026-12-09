/**
 * Module <b>expense</b> – keeper: Tỉnh.
 * Bắc 12/11: page layout of SCR-31 (W10-3.17); the logic stays with Tỉnh.
 * <p>Shared expenses, member debts and settlements.</p>
 * <ul>
 *   <li>Use cases: FE-06; UC097 – UC100, UC114 – UC116 (iteration 2); UC165 – UC167 split rounds (W13-2.1)</li>
 *   <li>Tables (database/vietmate.sql, section "expense"): expense_splits, expenses, expense_shares, settlements</li>
 *   <li>Templates: templates/expense/ – messages: messages/expense.properties</li>
 * </ul>
 * Layout:
 * <pre>
 *   controller/  service/  repository/  entity/  dto/
 * </pre>
 * Only the owner changes this module; other modules call its services, never its repositories.
 */
package com.vietmate.expense;