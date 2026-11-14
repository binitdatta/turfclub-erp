-- Turf Club ERP / MySQL 8.0.34+ / wagering
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `wagering` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `wagering`.`betting_pool` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `race_id` BIGINT UNSIGNED NOT NULL,
  `bet_type` ENUM('WIN','PLACE','SHOW','EXACTA','TRIFECTA','QUINELLA') NOT NULL,
  `currency` CHAR(3) NOT NULL,
  `takeout_pct` DECIMAL(6,3) NOT NULL,
  `status` ENUM('OPEN','SUSPENDED','CLOSED','SETTLED','VOID') NOT NULL DEFAULT 'OPEN',
  `opened_at` DATETIME(6),
  `closed_at` DATETIME(6),
  KEY `idx_betting_pool_race_id` (`race_id`),
  CONSTRAINT `fk_betting_pool_race_id` FOREIGN KEY (`race_id`) REFERENCES `racing_operations`.`race` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_betting_pool_1` (`race_id`,`bet_type`),
  CONSTRAINT `chk_betting_pool_1` CHECK (`takeout_pct` >= 0 AND `takeout_pct` <= 100)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `wagering`.`wager_ticket` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `pool_id` BIGINT UNSIGNED NOT NULL,
  `ticket_number` VARCHAR(80) NOT NULL,
  `purchaser_party_id` BIGINT UNSIGNED,
  `sold_at` DATETIME(6) NOT NULL,
  `stake_amount` DECIMAL(18,2) NOT NULL,
  `currency` CHAR(3) NOT NULL,
  `status` ENUM('ISSUED','WON','LOST','PAID','REFUNDED','VOID') NOT NULL DEFAULT 'ISSUED',
  `channel` VARCHAR(30) NOT NULL,
  `idempotency_key` VARCHAR(100) NOT NULL,
  KEY `idx_wager_ticket_pool_id` (`pool_id`),
  CONSTRAINT `fk_wager_ticket_pool_id` FOREIGN KEY (`pool_id`) REFERENCES `wagering`.`betting_pool` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_wager_ticket_purchaser_party_id` (`purchaser_party_id`),
  CONSTRAINT `fk_wager_ticket_purchaser_party_id` FOREIGN KEY (`purchaser_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_wager_ticket_1` (`ticket_number`),
  UNIQUE KEY `uq_wager_ticket_2` (`idempotency_key`),
  KEY `idx_wager_ticket_q1` (`pool_id`,`status`),
  CONSTRAINT `chk_wager_ticket_1` CHECK (`stake_amount` > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `wagering`.`ticket_selection` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `ticket_id` BIGINT UNSIGNED NOT NULL,
  `leg_no` SMALLINT UNSIGNED NOT NULL,
  `selection_order` SMALLINT UNSIGNED NOT NULL,
  `entry_id` BIGINT UNSIGNED NOT NULL,
  KEY `idx_ticket_selection_ticket_id` (`ticket_id`),
  CONSTRAINT `fk_ticket_selection_ticket_id` FOREIGN KEY (`ticket_id`) REFERENCES `wagering`.`wager_ticket` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_ticket_selection_entry_id` (`entry_id`),
  CONSTRAINT `fk_ticket_selection_entry_id` FOREIGN KEY (`entry_id`) REFERENCES `racing_operations`.`race_entry` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_ticket_selection_1` (`ticket_id`,`leg_no`,`selection_order`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `wagering`.`pool_settlement` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `pool_id` BIGINT UNSIGNED NOT NULL,
  `gross_handle` DECIMAL(18,2) NOT NULL,
  `takeout_amount` DECIMAL(18,2) NOT NULL,
  `net_pool` DECIMAL(18,2) NOT NULL,
  `settled_at` DATETIME(6) NOT NULL,
  `settlement_ref` VARCHAR(80) NOT NULL,
  KEY `idx_pool_settlement_pool_id` (`pool_id`),
  CONSTRAINT `fk_pool_settlement_pool_id` FOREIGN KEY (`pool_id`) REFERENCES `wagering`.`betting_pool` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_pool_settlement_1` (`pool_id`),
  UNIQUE KEY `uq_pool_settlement_2` (`settlement_ref`),
  CONSTRAINT `chk_pool_settlement_1` CHECK (`gross_handle` >= 0),
  CONSTRAINT `chk_pool_settlement_2` CHECK (`takeout_amount` >= 0),
  CONSTRAINT `chk_pool_settlement_3` CHECK (`net_pool` >= 0),
  CONSTRAINT `chk_pool_settlement_4` CHECK (`gross_handle` = `takeout_amount` + `net_pool`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `wagering`.`winning_dividend` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `pool_settlement_id` BIGINT UNSIGNED NOT NULL,
  `winning_combination` VARCHAR(200) NOT NULL,
  `unit_stake` DECIMAL(18,2) NOT NULL,
  `dividend_amount` DECIMAL(18,2) NOT NULL,
  KEY `idx_winning_dividend_pool_settlement_id` (`pool_settlement_id`),
  CONSTRAINT `fk_winning_dividend_pool_settlement_id` FOREIGN KEY (`pool_settlement_id`) REFERENCES `wagering`.`pool_settlement` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_winning_dividend_1` CHECK (`unit_stake` > 0),
  CONSTRAINT `chk_winning_dividend_2` CHECK (`dividend_amount` >= 0)
) ENGINE=InnoDB;
