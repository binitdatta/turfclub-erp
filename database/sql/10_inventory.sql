-- Turf Club ERP / MySQL 8.0.34+ / inventory
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `inventory` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `inventory`.`item_category` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `code` VARCHAR(40) NOT NULL,
  `name` VARCHAR(120) NOT NULL,
  UNIQUE KEY `uq_item_category_1` (`code`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `inventory`.`inventory_item` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `category_id` BIGINT UNSIGNED NOT NULL,
  `sku` VARCHAR(70) NOT NULL,
  `description` VARCHAR(250) NOT NULL,
  `uom` VARCHAR(20) NOT NULL,
  `standard_cost` DECIMAL(18,4) NOT NULL DEFAULT 0,
  `reorder_point` DECIMAL(18,3) NOT NULL DEFAULT 0,
  `is_active` BOOLEAN NOT NULL DEFAULT TRUE,
  KEY `idx_inventory_item_category_id` (`category_id`),
  CONSTRAINT `fk_inventory_item_category_id` FOREIGN KEY (`category_id`) REFERENCES `inventory`.`item_category` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_inventory_item_1` (`sku`),
  CONSTRAINT `chk_inventory_item_1` CHECK (`standard_cost` >= 0),
  CONSTRAINT `chk_inventory_item_2` CHECK (`reorder_point` >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `inventory`.`stock_location` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `venue_id` BIGINT UNSIGNED NOT NULL,
  `code` VARCHAR(40) NOT NULL,
  `name` VARCHAR(120) NOT NULL,
  KEY `idx_stock_location_venue_id` (`venue_id`),
  CONSTRAINT `fk_stock_location_venue_id` FOREIGN KEY (`venue_id`) REFERENCES `enterprise_core`.`venue` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_stock_location_1` (`venue_id`,`code`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `inventory`.`stock_lot` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `item_id` BIGINT UNSIGNED NOT NULL,
  `lot_number` VARCHAR(80) NOT NULL,
  `expires_on` DATE,
  `unit_cost` DECIMAL(18,4) NOT NULL,
  KEY `idx_stock_lot_item_id` (`item_id`),
  CONSTRAINT `fk_stock_lot_item_id` FOREIGN KEY (`item_id`) REFERENCES `inventory`.`inventory_item` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_stock_lot_1` (`item_id`,`lot_number`),
  CONSTRAINT `chk_stock_lot_1` CHECK (`unit_cost` >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `inventory`.`stock_movement` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `item_id` BIGINT UNSIGNED NOT NULL,
  `lot_id` BIGINT UNSIGNED,
  `from_location_id` BIGINT UNSIGNED,
  `to_location_id` BIGINT UNSIGNED,
  `movement_type` ENUM('RECEIPT','ISSUE','TRANSFER','ADJUSTMENT','RETURN') NOT NULL,
  `quantity` DECIMAL(18,3) NOT NULL,
  `reference_type` VARCHAR(50),
  `reference_id` BIGINT UNSIGNED,
  `moved_at` DATETIME(6) NOT NULL,
  `unit_cost` DECIMAL(18,4) NOT NULL,
  KEY `idx_stock_movement_item_id` (`item_id`),
  CONSTRAINT `fk_stock_movement_item_id` FOREIGN KEY (`item_id`) REFERENCES `inventory`.`inventory_item` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_stock_movement_lot_id` (`lot_id`),
  CONSTRAINT `fk_stock_movement_lot_id` FOREIGN KEY (`lot_id`) REFERENCES `inventory`.`stock_lot` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_stock_movement_from_location_id` (`from_location_id`),
  CONSTRAINT `fk_stock_movement_from_location_id` FOREIGN KEY (`from_location_id`) REFERENCES `inventory`.`stock_location` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_stock_movement_to_location_id` (`to_location_id`),
  CONSTRAINT `fk_stock_movement_to_location_id` FOREIGN KEY (`to_location_id`) REFERENCES `inventory`.`stock_location` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_stock_movement_q1` (`item_id`,`moved_at`),
  CONSTRAINT `chk_stock_movement_1` CHECK (`quantity` > 0),
  CONSTRAINT `chk_stock_movement_2` CHECK (`unit_cost` >= 0),
  CONSTRAINT `chk_stock_movement_3` CHECK (`from_location_id` IS NOT NULL OR `to_location_id` IS NOT NULL),
  CONSTRAINT `chk_stock_movement_4` CHECK (`from_location_id` IS NULL OR `to_location_id` IS NULL OR `from_location_id` <> `to_location_id`)
) ENGINE=InnoDB;
