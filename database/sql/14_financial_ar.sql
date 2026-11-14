-- Turf Club ERP / MySQL 8.0.34+ / financial_ar
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `financial_ar` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `financial_ar`.`ar_invoice` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `customer_party_id` BIGINT UNSIGNED NOT NULL,
  `invoice_number` VARCHAR(80) NOT NULL,
  `invoice_date` DATE NOT NULL,
  `due_date` DATE NOT NULL,
  `currency` CHAR(3) NOT NULL,
  `gross_amount` DECIMAL(18,2) NOT NULL,
  `source_module` VARCHAR(50) NOT NULL,
  `status` ENUM('DRAFT','POSTED','PART_PAID','PAID','VOID') NOT NULL DEFAULT 'DRAFT',
  `journal_id` BIGINT UNSIGNED,
  KEY `idx_ar_invoice_entity_id` (`entity_id`),
  CONSTRAINT `fk_ar_invoice_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_ar_invoice_customer_party_id` (`customer_party_id`),
  CONSTRAINT `fk_ar_invoice_customer_party_id` FOREIGN KEY (`customer_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_ar_invoice_journal_id` (`journal_id`),
  CONSTRAINT `fk_ar_invoice_journal_id` FOREIGN KEY (`journal_id`) REFERENCES `financial_gl`.`journal` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_ar_invoice_1` (`entity_id`,`invoice_number`),
  CONSTRAINT `chk_ar_invoice_1` CHECK (`gross_amount` >= 0),
  CONSTRAINT `chk_ar_invoice_2` CHECK (`due_date` >= `invoice_date`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `financial_ar`.`ar_invoice_line` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `invoice_id` BIGINT UNSIGNED NOT NULL,
  `line_no` SMALLINT UNSIGNED NOT NULL,
  `revenue_account_id` BIGINT UNSIGNED NOT NULL,
  `description` VARCHAR(255) NOT NULL,
  `amount` DECIMAL(18,2) NOT NULL,
  `tax_amount` DECIMAL(18,2) NOT NULL DEFAULT 0,
  KEY `idx_ar_invoice_line_invoice_id` (`invoice_id`),
  CONSTRAINT `fk_ar_invoice_line_invoice_id` FOREIGN KEY (`invoice_id`) REFERENCES `financial_ar`.`ar_invoice` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_ar_invoice_line_revenue_account_id` (`revenue_account_id`),
  CONSTRAINT `fk_ar_invoice_line_revenue_account_id` FOREIGN KEY (`revenue_account_id`) REFERENCES `financial_gl`.`gl_account` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_ar_invoice_line_1` (`invoice_id`,`line_no`),
  CONSTRAINT `chk_ar_invoice_line_1` CHECK (`amount` >= 0),
  CONSTRAINT `chk_ar_invoice_line_2` CHECK (`tax_amount` >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `financial_ar`.`ar_receipt` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `invoice_id` BIGINT UNSIGNED NOT NULL,
  `receipt_reference` VARCHAR(100) NOT NULL,
  `received_on` DATE NOT NULL,
  `amount` DECIMAL(18,2) NOT NULL,
  `status` ENUM('PENDING','CLEARED','REVERSED') NOT NULL DEFAULT 'PENDING',
  `journal_id` BIGINT UNSIGNED,
  KEY `idx_ar_receipt_invoice_id` (`invoice_id`),
  CONSTRAINT `fk_ar_receipt_invoice_id` FOREIGN KEY (`invoice_id`) REFERENCES `financial_ar`.`ar_invoice` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_ar_receipt_journal_id` (`journal_id`),
  CONSTRAINT `fk_ar_receipt_journal_id` FOREIGN KEY (`journal_id`) REFERENCES `financial_gl`.`journal` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_ar_receipt_1` (`receipt_reference`),
  CONSTRAINT `chk_ar_receipt_1` CHECK (`amount` > 0)
) ENGINE=InnoDB;
