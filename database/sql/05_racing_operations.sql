-- Turf Club ERP / MySQL 8.0.34+ / racing_operations
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `racing_operations` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `racing_operations`.`race_meeting` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `venue_id` BIGINT UNSIGNED NOT NULL,
  `meeting_code` VARCHAR(40) NOT NULL,
  `meeting_date` DATE NOT NULL,
  `status` ENUM('PLANNED','OPEN','COMPLETED','CANCELLED') NOT NULL DEFAULT 'PLANNED',
  KEY `idx_race_meeting_venue_id` (`venue_id`),
  CONSTRAINT `fk_race_meeting_venue_id` FOREIGN KEY (`venue_id`) REFERENCES `enterprise_core`.`venue` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_race_meeting_1` (`venue_id`,`meeting_code`),
  KEY `idx_race_meeting_q1` (`meeting_date`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `racing_operations`.`race` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `meeting_id` BIGINT UNSIGNED NOT NULL,
  `race_no` SMALLINT UNSIGNED NOT NULL,
  `race_name` VARCHAR(200) NOT NULL,
  `scheduled_start` DATETIME(6) NOT NULL,
  `distance_m` INT UNSIGNED NOT NULL,
  `surface` ENUM('TURF','DIRT','SYNTHETIC') NOT NULL,
  `purse_amount` DECIMAL(18,2) NOT NULL DEFAULT 0,
  `status` ENUM('SCHEDULED','DECLARED','RUNNING','OFFICIAL','CANCELLED') NOT NULL DEFAULT 'SCHEDULED',
  KEY `idx_race_meeting_id` (`meeting_id`),
  CONSTRAINT `fk_race_meeting_id` FOREIGN KEY (`meeting_id`) REFERENCES `racing_operations`.`race_meeting` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_race_1` (`meeting_id`,`race_no`),
  CONSTRAINT `chk_race_1` CHECK (`distance_m` > 0),
  CONSTRAINT `chk_race_2` CHECK (`purse_amount` >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `racing_operations`.`race_entry` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `race_id` BIGINT UNSIGNED NOT NULL,
  `horse_id` BIGINT UNSIGNED NOT NULL,
  `jockey_party_id` BIGINT UNSIGNED,
  `trainer_party_id` BIGINT UNSIGNED,
  `saddlecloth_no` SMALLINT UNSIGNED,
  `draw_no` SMALLINT UNSIGNED,
  `carried_weight_kg` DECIMAL(5,2),
  `status` ENUM('ENTERED','DECLARED','SCRATCHED','STARTED','FINISHED','DISQUALIFIED') NOT NULL DEFAULT 'ENTERED',
  KEY `idx_race_entry_race_id` (`race_id`),
  CONSTRAINT `fk_race_entry_race_id` FOREIGN KEY (`race_id`) REFERENCES `racing_operations`.`race` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_race_entry_horse_id` (`horse_id`),
  CONSTRAINT `fk_race_entry_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horse_registry`.`horse` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_race_entry_jockey_party_id` (`jockey_party_id`),
  CONSTRAINT `fk_race_entry_jockey_party_id` FOREIGN KEY (`jockey_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_race_entry_trainer_party_id` (`trainer_party_id`),
  CONSTRAINT `fk_race_entry_trainer_party_id` FOREIGN KEY (`trainer_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_race_entry_1` (`race_id`,`horse_id`),
  UNIQUE KEY `uq_race_entry_2` (`race_id`,`saddlecloth_no`),
  CONSTRAINT `chk_race_entry_1` CHECK (`carried_weight_kg` IS NULL OR `carried_weight_kg` > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `racing_operations`.`race_result` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `entry_id` BIGINT UNSIGNED NOT NULL,
  `finish_position` SMALLINT UNSIGNED,
  `finish_time_ms` INT UNSIGNED,
  `official_at` DATETIME(6),
  `disqualified` BOOLEAN NOT NULL DEFAULT FALSE,
  `steward_notes` TEXT,
  KEY `idx_race_result_entry_id` (`entry_id`),
  CONSTRAINT `fk_race_result_entry_id` FOREIGN KEY (`entry_id`) REFERENCES `racing_operations`.`race_entry` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_race_result_1` (`entry_id`),
  CONSTRAINT `chk_race_result_1` CHECK (`finish_position` IS NULL OR `finish_position` > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `racing_operations`.`race_official` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `race_id` BIGINT UNSIGNED NOT NULL,
  `official_party_id` BIGINT UNSIGNED NOT NULL,
  `role_code` VARCHAR(50) NOT NULL,
  KEY `idx_race_official_race_id` (`race_id`),
  CONSTRAINT `fk_race_official_race_id` FOREIGN KEY (`race_id`) REFERENCES `racing_operations`.`race` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_race_official_official_party_id` (`official_party_id`),
  CONSTRAINT `fk_race_official_official_party_id` FOREIGN KEY (`official_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_race_official_1` (`race_id`,`official_party_id`,`role_code`)
) ENGINE=InnoDB;
