-- Turf Club ERP / MySQL 8.0.34+ / hospitality
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `hospitality` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `hospitality`.`outlet` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `venue_id` BIGINT UNSIGNED NOT NULL,
  `code` VARCHAR(30) NOT NULL,
  `name` VARCHAR(160) NOT NULL,
  `outlet_type` ENUM('RESTAURANT','BAR','BANQUET','EVENT_SPACE') NOT NULL,
  `capacity` INT UNSIGNED NOT NULL,
  KEY `idx_outlet_venue_id` (`venue_id`),
  CONSTRAINT `fk_outlet_venue_id` FOREIGN KEY (`venue_id`) REFERENCES `enterprise_core`.`venue` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_outlet_1` (`venue_id`,`code`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `hospitality`.`dining_table` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `outlet_id` BIGINT UNSIGNED NOT NULL,
  `table_code` VARCHAR(30) NOT NULL,
  `seat_count` SMALLINT UNSIGNED NOT NULL,
  `active` BOOLEAN NOT NULL DEFAULT TRUE,
  KEY `idx_dining_table_outlet_id` (`outlet_id`),
  CONSTRAINT `fk_dining_table_outlet_id` FOREIGN KEY (`outlet_id`) REFERENCES `hospitality`.`outlet` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_dining_table_1` (`outlet_id`,`table_code`),
  CONSTRAINT `chk_dining_table_1` CHECK (`seat_count` > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `hospitality`.`reservation` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `outlet_id` BIGINT UNSIGNED NOT NULL,
  `table_id` BIGINT UNSIGNED,
  `member_id` BIGINT UNSIGNED,
  `guest_party_id` BIGINT UNSIGNED,
  `reservation_start` DATETIME(6) NOT NULL,
  `reservation_end` DATETIME(6) NOT NULL,
  `party_size` SMALLINT UNSIGNED NOT NULL,
  `status` ENUM('HELD','CONFIRMED','SEATED','COMPLETED','CANCELLED','NO_SHOW') NOT NULL DEFAULT 'HELD',
  KEY `idx_reservation_outlet_id` (`outlet_id`),
  CONSTRAINT `fk_reservation_outlet_id` FOREIGN KEY (`outlet_id`) REFERENCES `hospitality`.`outlet` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_reservation_table_id` (`table_id`),
  CONSTRAINT `fk_reservation_table_id` FOREIGN KEY (`table_id`) REFERENCES `hospitality`.`dining_table` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_reservation_member_id` (`member_id`),
  CONSTRAINT `fk_reservation_member_id` FOREIGN KEY (`member_id`) REFERENCES `membership`.`club_member` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_reservation_guest_party_id` (`guest_party_id`),
  CONSTRAINT `fk_reservation_guest_party_id` FOREIGN KEY (`guest_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_reservation_q1` (`outlet_id`,`reservation_start`,`reservation_end`),
  CONSTRAINT `chk_reservation_1` CHECK (`reservation_end` > `reservation_start`),
  CONSTRAINT `chk_reservation_2` CHECK (`party_size` > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `hospitality`.`menu_item` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `outlet_id` BIGINT UNSIGNED NOT NULL,
  `sku` VARCHAR(60) NOT NULL,
  `name` VARCHAR(160) NOT NULL,
  `price` DECIMAL(18,2) NOT NULL,
  `tax_code` VARCHAR(30),
  `active` BOOLEAN NOT NULL DEFAULT TRUE,
  KEY `idx_menu_item_outlet_id` (`outlet_id`),
  CONSTRAINT `fk_menu_item_outlet_id` FOREIGN KEY (`outlet_id`) REFERENCES `hospitality`.`outlet` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_menu_item_1` (`outlet_id`,`sku`),
  CONSTRAINT `chk_menu_item_1` CHECK (`price` >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `hospitality`.`pos_order` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `outlet_id` BIGINT UNSIGNED NOT NULL,
  `reservation_id` BIGINT UNSIGNED,
  `member_id` BIGINT UNSIGNED,
  `order_number` VARCHAR(70) NOT NULL,
  `ordered_at` DATETIME(6) NOT NULL,
  `status` ENUM('OPEN','SUBMITTED','PAID','VOID') NOT NULL DEFAULT 'OPEN',
  `currency` CHAR(3) NOT NULL,
  KEY `idx_pos_order_outlet_id` (`outlet_id`),
  CONSTRAINT `fk_pos_order_outlet_id` FOREIGN KEY (`outlet_id`) REFERENCES `hospitality`.`outlet` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_pos_order_reservation_id` (`reservation_id`),
  CONSTRAINT `fk_pos_order_reservation_id` FOREIGN KEY (`reservation_id`) REFERENCES `hospitality`.`reservation` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_pos_order_member_id` (`member_id`),
  CONSTRAINT `fk_pos_order_member_id` FOREIGN KEY (`member_id`) REFERENCES `membership`.`club_member` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_pos_order_1` (`order_number`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `hospitality`.`pos_order_line` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `order_id` BIGINT UNSIGNED NOT NULL,
  `menu_item_id` BIGINT UNSIGNED NOT NULL,
  `quantity` DECIMAL(12,3) NOT NULL,
  `unit_price` DECIMAL(18,2) NOT NULL,
  `tax_amount` DECIMAL(18,2) NOT NULL DEFAULT 0,
  `line_total` DECIMAL(18,2) NOT NULL,
  KEY `idx_pos_order_line_order_id` (`order_id`),
  CONSTRAINT `fk_pos_order_line_order_id` FOREIGN KEY (`order_id`) REFERENCES `hospitality`.`pos_order` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_pos_order_line_menu_item_id` (`menu_item_id`),
  CONSTRAINT `fk_pos_order_line_menu_item_id` FOREIGN KEY (`menu_item_id`) REFERENCES `hospitality`.`menu_item` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_pos_order_line_1` CHECK (`quantity` > 0),
  CONSTRAINT `chk_pos_order_line_2` CHECK (`unit_price` >= 0),
  CONSTRAINT `chk_pos_order_line_3` CHECK (`tax_amount` >= 0),
  CONSTRAINT `chk_pos_order_line_4` CHECK (`line_total` >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `hospitality`.`club_event` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `outlet_id` BIGINT UNSIGNED NOT NULL,
  `event_code` VARCHAR(50) NOT NULL,
  `title` VARCHAR(200) NOT NULL,
  `start_at` DATETIME(6) NOT NULL,
  `end_at` DATETIME(6) NOT NULL,
  `capacity` INT UNSIGNED NOT NULL,
  `status` VARCHAR(30) NOT NULL,
  KEY `idx_club_event_outlet_id` (`outlet_id`),
  CONSTRAINT `fk_club_event_outlet_id` FOREIGN KEY (`outlet_id`) REFERENCES `hospitality`.`outlet` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_club_event_1` (`event_code`),
  CONSTRAINT `chk_club_event_1` CHECK (`end_at` > `start_at`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `hospitality`.`event_booking` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `event_id` BIGINT UNSIGNED NOT NULL,
  `member_id` BIGINT UNSIGNED,
  `party_id` BIGINT UNSIGNED,
  `attendees` INT UNSIGNED NOT NULL,
  `status` VARCHAR(30) NOT NULL,
  KEY `idx_event_booking_event_id` (`event_id`),
  CONSTRAINT `fk_event_booking_event_id` FOREIGN KEY (`event_id`) REFERENCES `hospitality`.`club_event` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_event_booking_member_id` (`member_id`),
  CONSTRAINT `fk_event_booking_member_id` FOREIGN KEY (`member_id`) REFERENCES `membership`.`club_member` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_event_booking_party_id` (`party_id`),
  CONSTRAINT `fk_event_booking_party_id` FOREIGN KEY (`party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_event_booking_1` CHECK (`attendees` > 0)
) ENGINE=InnoDB;
