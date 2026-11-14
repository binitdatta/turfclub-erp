-- Turf Club ERP / MySQL 8.0.34+ / treasury
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `treasury` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `treasury`.`bank_account` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `bank_name` VARCHAR(160) NOT NULL,
  `account_mask` VARCHAR(32) NOT NULL,
  `currency` CHAR(3) NOT NULL,
  `gl_account_id` BIGINT UNSIGNED NOT NULL,
  `status` VARCHAR(24) NOT NULL,
  KEY `idx_bank_account_entity_id` (`entity_id`),
  CONSTRAINT `fk_bank_account_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_bank_account_gl_account_id` (`gl_account_id`),
  CONSTRAINT `fk_bank_account_gl_account_id` FOREIGN KEY (`gl_account_id`) REFERENCES `financial_gl`.`gl_account` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `treasury`.`bank_transaction` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `bank_account_id` BIGINT UNSIGNED NOT NULL,
  `bank_reference` VARCHAR(120) NOT NULL,
  `value_date` DATE NOT NULL,
  `amount` DECIMAL(18,2) NOT NULL,
  `description` VARCHAR(250),
  `status` ENUM('IMPORTED','MATCHED','RECONCILED') NOT NULL DEFAULT 'IMPORTED',
  KEY `idx_bank_transaction_bank_account_id` (`bank_account_id`),
  CONSTRAINT `fk_bank_transaction_bank_account_id` FOREIGN KEY (`bank_account_id`) REFERENCES `treasury`.`bank_account` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_bank_transaction_1` (`bank_account_id`,`bank_reference`),
  CONSTRAINT `chk_bank_transaction_1` CHECK (`amount` <> 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `treasury`.`bank_reconciliation` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `bank_account_id` BIGINT UNSIGNED NOT NULL,
  `statement_date` DATE NOT NULL,
  `opening_balance` DECIMAL(19,2) NOT NULL,
  `closing_balance` DECIMAL(19,2) NOT NULL,
  `status` ENUM('OPEN','COMPLETED') NOT NULL DEFAULT 'OPEN',
  KEY `idx_bank_reconciliation_bank_account_id` (`bank_account_id`),
  CONSTRAINT `fk_bank_reconciliation_bank_account_id` FOREIGN KEY (`bank_account_id`) REFERENCES `treasury`.`bank_account` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_bank_reconciliation_1` (`bank_account_id`,`statement_date`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `treasury`.`bank_reconciliation_line` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `reconciliation_id` BIGINT UNSIGNED NOT NULL,
  `bank_transaction_id` BIGINT UNSIGNED NOT NULL,
  `journal_line_id` BIGINT UNSIGNED,
  `matched_amount` DECIMAL(18,2) NOT NULL,
  KEY `idx_bank_reconciliation_line_reconciliation_id` (`reconciliation_id`),
  CONSTRAINT `fk_bank_reconciliation_line_reconciliation_id` FOREIGN KEY (`reconciliation_id`) REFERENCES `treasury`.`bank_reconciliation` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_bank_reconciliation_line_bank_transaction_id` (`bank_transaction_id`),
  CONSTRAINT `fk_bank_reconciliation_line_bank_transaction_id` FOREIGN KEY (`bank_transaction_id`) REFERENCES `treasury`.`bank_transaction` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_bank_reconciliation_line_journal_line_id` (`journal_line_id`),
  CONSTRAINT `fk_bank_reconciliation_line_journal_line_id` FOREIGN KEY (`journal_line_id`) REFERENCES `financial_gl`.`journal_line` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_bank_reconciliation_line_1` (`reconciliation_id`,`bank_transaction_id`),
  CONSTRAINT `chk_bank_reconciliation_line_1` CHECK (`matched_amount` <> 0)
) ENGINE=InnoDB;
