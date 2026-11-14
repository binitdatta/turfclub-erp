-- Turf Club ERP / MySQL 8.0.34+ / procurement
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `procurement` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `procurement`.`supplier` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `party_id` BIGINT UNSIGNED NOT NULL,
  `supplier_code` VARCHAR(50) NOT NULL,
  `payment_terms_days` SMALLINT UNSIGNED NOT NULL DEFAULT 30,
  `tax_identifier` VARCHAR(80),
  `status` ENUM('PENDING','ACTIVE','BLOCKED') NOT NULL DEFAULT 'PENDING',
  KEY `idx_supplier_party_id` (`party_id`),
  CONSTRAINT `fk_supplier_party_id` FOREIGN KEY (`party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_supplier_1` (`supplier_code`),
  UNIQUE KEY `uq_supplier_2` (`party_id`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `procurement`.`purchase_requisition` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `requester_party_id` BIGINT UNSIGNED NOT NULL,
  `requisition_no` VARCHAR(60) NOT NULL,
  `requested_on` DATE NOT NULL,
  `status` ENUM('DRAFT','SUBMITTED','APPROVED','REJECTED','CLOSED') NOT NULL DEFAULT 'DRAFT',
  KEY `idx_purchase_requisition_entity_id` (`entity_id`),
  CONSTRAINT `fk_purchase_requisition_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_purchase_requisition_requester_party_id` (`requester_party_id`),
  CONSTRAINT `fk_purchase_requisition_requester_party_id` FOREIGN KEY (`requester_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_purchase_requisition_1` (`requisition_no`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `procurement`.`purchase_order` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `supplier_id` BIGINT UNSIGNED NOT NULL,
  `requisition_id` BIGINT UNSIGNED,
  `po_number` VARCHAR(60) NOT NULL,
  `ordered_on` DATE NOT NULL,
  `currency` CHAR(3) NOT NULL,
  `status` ENUM('DRAFT','APPROVED','SENT','PART_RECEIVED','RECEIVED','CANCELLED') NOT NULL DEFAULT 'DRAFT',
  KEY `idx_purchase_order_entity_id` (`entity_id`),
  CONSTRAINT `fk_purchase_order_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_purchase_order_supplier_id` (`supplier_id`),
  CONSTRAINT `fk_purchase_order_supplier_id` FOREIGN KEY (`supplier_id`) REFERENCES `procurement`.`supplier` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_purchase_order_requisition_id` (`requisition_id`),
  CONSTRAINT `fk_purchase_order_requisition_id` FOREIGN KEY (`requisition_id`) REFERENCES `procurement`.`purchase_requisition` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_purchase_order_1` (`po_number`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `procurement`.`purchase_order_line` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `po_id` BIGINT UNSIGNED NOT NULL,
  `line_no` SMALLINT UNSIGNED NOT NULL,
  `item_id` BIGINT UNSIGNED NOT NULL,
  `ordered_qty` DECIMAL(18,3) NOT NULL,
  `unit_price` DECIMAL(18,4) NOT NULL,
  `received_qty` DECIMAL(18,3) NOT NULL DEFAULT 0,
  KEY `idx_purchase_order_line_po_id` (`po_id`),
  CONSTRAINT `fk_purchase_order_line_po_id` FOREIGN KEY (`po_id`) REFERENCES `procurement`.`purchase_order` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_purchase_order_line_item_id` (`item_id`),
  CONSTRAINT `fk_purchase_order_line_item_id` FOREIGN KEY (`item_id`) REFERENCES `inventory`.`inventory_item` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_purchase_order_line_1` (`po_id`,`line_no`),
  CONSTRAINT `chk_purchase_order_line_1` CHECK (`ordered_qty` > 0),
  CONSTRAINT `chk_purchase_order_line_2` CHECK (`unit_price` >= 0),
  CONSTRAINT `chk_purchase_order_line_3` CHECK (`received_qty` >= 0 AND `received_qty` <= `ordered_qty`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `procurement`.`goods_receipt` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `po_id` BIGINT UNSIGNED NOT NULL,
  `receipt_number` VARCHAR(70) NOT NULL,
  `received_at` DATETIME(6) NOT NULL,
  `received_by_party_id` BIGINT UNSIGNED NOT NULL,
  `status` ENUM('DRAFT','POSTED','REVERSED') NOT NULL DEFAULT 'DRAFT',
  KEY `idx_goods_receipt_po_id` (`po_id`),
  CONSTRAINT `fk_goods_receipt_po_id` FOREIGN KEY (`po_id`) REFERENCES `procurement`.`purchase_order` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_goods_receipt_received_by_party_id` (`received_by_party_id`),
  CONSTRAINT `fk_goods_receipt_received_by_party_id` FOREIGN KEY (`received_by_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_goods_receipt_1` (`receipt_number`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `procurement`.`goods_receipt_line` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `receipt_id` BIGINT UNSIGNED NOT NULL,
  `po_line_id` BIGINT UNSIGNED NOT NULL,
  `stock_location_id` BIGINT UNSIGNED NOT NULL,
  `received_qty` DECIMAL(18,3) NOT NULL,
  `accepted_qty` DECIMAL(18,3) NOT NULL,
  KEY `idx_goods_receipt_line_receipt_id` (`receipt_id`),
  CONSTRAINT `fk_goods_receipt_line_receipt_id` FOREIGN KEY (`receipt_id`) REFERENCES `procurement`.`goods_receipt` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_goods_receipt_line_po_line_id` (`po_line_id`),
  CONSTRAINT `fk_goods_receipt_line_po_line_id` FOREIGN KEY (`po_line_id`) REFERENCES `procurement`.`purchase_order_line` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_goods_receipt_line_stock_location_id` (`stock_location_id`),
  CONSTRAINT `fk_goods_receipt_line_stock_location_id` FOREIGN KEY (`stock_location_id`) REFERENCES `inventory`.`stock_location` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_goods_receipt_line_1` CHECK (`received_qty` > 0),
  CONSTRAINT `chk_goods_receipt_line_2` CHECK (`accepted_qty` >= 0 AND `accepted_qty` <= `received_qty`)
) ENGINE=InnoDB;
