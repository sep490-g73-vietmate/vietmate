-- =====================================================================
-- VietMate - Migration Script: Week 12 Task 2.1 (Album nhóm chia thư mục)
-- Author: Long (Keeper of Community Module)
-- Date: 23/11/2026
-- Description:
--   1. Tạo bảng album_folders để quản lý thư mục album cho mỗi chuyến đi
--   2. Thêm cột folder_id vào bảng photos để phân loại ảnh theo thư mục
--   3. Tạo thư mục mặc định "Chung" (is_default = TRUE) cho các chuyến đi hiện có
--   4. Gán folder_id của các ảnh hiện có về thư mục "Chung" tương ứng
-- =====================================================================

USE vietmate;

-- 1. Tạo bảng album_folders
CREATE TABLE IF NOT EXISTS album_folders (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id     BIGINT       NOT NULL COMMENT 'The trip this folder belongs to (UC157)',
  name        VARCHAR(100) NOT NULL COMMENT 'Folder name, e.g. Chung, Ngày 1, v.v.',
  created_by  BIGINT       NOT NULL COMMENT 'The user who created this folder',
  is_default  BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'TRUE for default folder Chung, cannot be renamed or deleted',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_album_folders_trip_name (trip_id, name),
  KEY idx_album_folders_trip (trip_id),
  CONSTRAINT fk_album_folders_trips FOREIGN KEY (trip_id)     REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_album_folders_users FOREIGN KEY (created_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 2. Thêm cột folder_id vào bảng photos
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'photos' AND COLUMN_NAME = 'folder_id');
SET @sql = IF(@col_exists = 0, 'ALTER TABLE photos ADD COLUMN folder_id BIGINT NULL AFTER post_id, ADD KEY idx_photos_folder (folder_id), ADD CONSTRAINT fk_photos_folders FOREIGN KEY (folder_id) REFERENCES album_folders (id) ON DELETE SET NULL', 'SELECT "folder_id already exists"');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3. Tạo thư mục mặc định "Chung" cho tất cả các chuyến đi hiện có (nếu chưa có)
INSERT INTO album_folders (trip_id, name, created_by, is_default, created_at, updated_at)
SELECT t.id, 'Chung', t.owner_id, TRUE, NOW(), NOW()
FROM trips t
WHERE NOT EXISTS (
  SELECT 1 FROM album_folders af WHERE af.trip_id = t.id AND af.is_default = TRUE
);

-- 4. Cập nhật các ảnh cũ chưa có folder_id về thư mục mặc định "Chung" của chuyến đi đó
UPDATE photos p
JOIN album_folders af ON af.trip_id = p.trip_id AND af.is_default = TRUE
SET p.folder_id = af.id
WHERE p.folder_id IS NULL;
