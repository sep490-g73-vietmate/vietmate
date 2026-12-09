-- =====================================================================
-- VietMate - Migration Script: Week 13 Task 2.1 (Chia tiền theo đợt có chốt sổ)
-- Author: Tỉnh (module expense)
-- Date: 08/12/2026
-- UC165 – UC167, BR-42, BR-43, SCR-58
--   1. Tạo bảng expense_splits (mỗi dòng = một đợt đã chốt sổ)
--   2. Thêm cột expenses.split_id (NULL = đợt đang mở, còn sửa được)
-- Chạy một lần trên DB đã có dữ liệu (Railway / máy cá nhân). DB mới thì chỉ cần vietmate.sql.
-- =====================================================================

USE vietmate;

CREATE TABLE IF NOT EXISTS expense_splits (
  id            BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'One closed round of the expense book (UC165 - UC167, SCR-58)',
  trip_id       BIGINT        NOT NULL,
  round_no      INT           NOT NULL COMMENT '1, 2, 3 ... per trip, in closing order (BR-42)',
  note          VARCHAR(255)  NULL,
  total_amount  DECIMAL(14,0) NOT NULL COMMENT 'Sum of the expenses of the round, copied when it is closed',
  expense_count INT           NOT NULL,
  from_date     DATE          NULL COMMENT 'First and last expense_date of the round',
  to_date       DATE          NULL,
  closed_by     BIGINT        NULL COMMENT 'Trip Owner who closed the books (BR-42)',
  closed_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_expense_splits_trip_round (trip_id, round_no),
  CONSTRAINT fk_expense_splits_trips FOREIGN KEY (trip_id)   REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_expense_splits_users FOREIGN KEY (closed_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_expense_splits_round CHECK (round_no > 0),
  CONSTRAINT chk_expense_splits_total CHECK (total_amount >= 0 AND expense_count > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE expenses
  ADD COLUMN split_id BIGINT NULL COMMENT 'Closed round (UC165); NULL = open round. Set: cannot be edited or deleted (BR-43)' AFTER expense_date,
  ADD KEY idx_expenses_split (split_id),
  ADD CONSTRAINT fk_expenses_splits FOREIGN KEY (split_id) REFERENCES expense_splits (id) ON DELETE SET NULL;
