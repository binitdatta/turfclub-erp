-- Turf Club ERP / MySQL 8.0.34+ / prizes_settlement
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `prizes_settlement` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `prizes_settlement`.`prize_schedule` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `race_id` BIGINT UNSIGNED NOT NULL,
  `finish_position` SMALLINT UNSIGNED NOT NULL,
  `prize_amount` DECIMAL(18,2) NOT NULL,
  `currency` CHAR(3) NOT NULL,
  KEY `idx_prize_schedule_race_id` (`race_id`),
  CONSTRAINT `fk_prize_schedule_race_id` FOREIGN KEY (`race_id`) REFERENCES `racing_operations`.`race` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_prize_schedule_1` (`race_id`,`finish_position`),
  CONSTRAINT `chk_prize_schedule_1` CHECK (`prize_amount` >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `prizes_settlement`.`prize_award` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `result_id` BIGINT UNSIGNED NOT NULL,
  `beneficiary_party_id` BIGINT UNSIGNED NOT NULL,
  `award_type` ENUM('OWNER','JOCKEY','TRAINER','OTHER') NOT NULL,
  `gross_amount` DECIMAL(18,2) NOT NULL,
  `withholding_amount` DECIMAL(18,2) NOT NULL DEFAULT 0,
  `net_amount` DECIMAL(18,2) NOT NULL,
  `currency` CHAR(3) NOT NULL,
  `status` ENUM('CALCULATED','APPROVED','PAID','REVERSED') NOT NULL DEFAULT 'CALCULATED',
  KEY `idx_prize_award_result_id` (`result_id`),
  CONSTRAINT `fk_prize_award_result_id` FOREIGN KEY (`result_id`) REFERENCES `racing_operations`.`race_result` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_prize_award_beneficiary_party_id` (`beneficiary_party_id`),
  CONSTRAINT `fk_prize_award_beneficiary_party_id` FOREIGN KEY (`beneficiary_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_prize_award_1` CHECK (`gross_amount` >= 0),
  CONSTRAINT `chk_prize_award_2` CHECK (`withholding_amount` >= 0),
  CONSTRAINT `chk_prize_award_3` CHECK (`net_amount` = `gross_amount` - `withholding_amount`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `prizes_settlement`.`ticket_payout` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `ticket_id` BIGINT UNSIGNED NOT NULL,
  `beneficiary_party_id` BIGINT UNSIGNED,
  `gross_amount` DECIMAL(18,2) NOT NULL,
  `tax_withheld` DECIMAL(18,2) NOT NULL DEFAULT 0,
  `paid_amount` DECIMAL(18,2) NOT NULL,
  `paid_at` DATETIME(6),
  `payment_reference` VARCHAR(100),
  `status` ENUM('PENDING','APPROVED','PAID','CANCELLED') NOT NULL DEFAULT 'PENDING',
  KEY `idx_ticket_payout_ticket_id` (`ticket_id`),
  CONSTRAINT `fk_ticket_payout_ticket_id` FOREIGN KEY (`ticket_id`) REFERENCES `wagering`.`wager_ticket` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_ticket_payout_beneficiary_party_id` (`beneficiary_party_id`),
  CONSTRAINT `fk_ticket_payout_beneficiary_party_id` FOREIGN KEY (`beneficiary_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_ticket_payout_1` (`ticket_id`),
  UNIQUE KEY `uq_ticket_payout_2` (`payment_reference`),
  CONSTRAINT `chk_ticket_payout_1` CHECK (`gross_amount` >= 0),
  CONSTRAINT `chk_ticket_payout_2` CHECK (`tax_withheld` >= 0),
  CONSTRAINT `chk_ticket_payout_3` CHECK (`paid_amount` = `gross_amount` - `tax_withheld`)
) ENGINE=InnoDB;
