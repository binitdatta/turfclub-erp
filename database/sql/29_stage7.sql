-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 7 (Inventory Control + Purchasing)
--   1. Schema addition: procurement.purchase_requisition_line (a requisition had no lines) with audit + version triggers
--   2. Reference data: INVENTORY_GL_CLASS (FEED / FNB / STORES - which inventory and expense accounts an item uses)
--      and ITEM_CATEGORY_CLASS (category code -> GL class, kept by the inventory category screen)
--   3. Posting rules + ACCOUNTING_EVENT_CODE values. Event codes carry the GL class: FEED uses the plain code,
--      FNB / STORES add a suffix, e.g. GOODS_RECEIVED, GOODS_RECEIVED_FNB, GOODS_RECEIVED_STORES.
--        PROCUREMENT  GOODS_RECEIVED[_x]     Dr inventory (1300 / 1310 / 1320)   Cr 2110 goods received not invoiced
--                     GOODS_RETURNED[_x]     Dr 2110                              Cr inventory   (goods receipt reversed)
--        INVENTORY    STOCK_ISSUE[_x]        Dr 5300 / 5200 / 5500 expense        Cr inventory
--                     STOCK_ADJUSTMENT[_x]   Dr 5600 inventory adjustments        Cr inventory   (count loss)
--                     STOCK_GAIN[_x]         Dr inventory                         Cr 5600        (count gain, opening stock)
--                     STOCK_RETURN[_x]       Dr 2110                              Cr inventory   (returned to the supplier)
--   4. Guard triggers
--        stock_movement      a ledger: direction fits the type, lot of the item, active item, no negative stock at the
--                            source location (and lot); never updated or deleted
--        inventory_item / stock_lot   SKU / item / lot cost fixed once stock has moved
--        supplier            party fixed
--        purchase_requisition(_line)  lines only while DRAFT; DRAFT -> SUBMITTED -> APPROVED / REJECTED, APPROVED -> CLOSED
--        purchase_order(_line)        only to an ACTIVE supplier; lines only while DRAFT (received qty by receipts);
--                            DRAFT -> APPROVED -> SENT -> PART_RECEIVED -> RECEIVED, CANCELLED before any receipt
--        goods_receipt(_line)         only against a SENT / PART_RECEIVED order; lines of that order, only while DRAFT;
--                            DRAFT -> POSTED -> REVERSED
--   5. Demo: categories, locations at MAIN and TRAIN, 10 items with opening stock (some below the reorder point),
--      suppliers Prairie Feed / Lakeshore Beverage (ACTIVE) and Midwest Restaurant Supply (PENDING),
--      a SUBMITTED requisition and a SENT purchase order for feed
-- Re-runnable.
-- =============================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 1. purchase_requisition_line
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `procurement`.`purchase_requisition_line` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` varchar(128) NOT NULL DEFAULT 'system',
  `updated_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` varchar(128) NOT NULL DEFAULT 'system',
  `version_no` bigint unsigned NOT NULL DEFAULT '1',
  `requisition_id` bigint unsigned NOT NULL,
  `line_no` smallint unsigned NOT NULL,
  `item_id` bigint unsigned NOT NULL,
  `quantity` decimal(18,3) NOT NULL,
  `estimated_unit_cost` decimal(18,4) NOT NULL DEFAULT '0.0000',
  `needed_by` date DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_purchase_requisition_line_1` (`requisition_id`, `line_no`),
  KEY `idx_purchase_requisition_line_item_id` (`item_id`),
  CONSTRAINT `fk_purchase_requisition_line_requisition_id` FOREIGN KEY (`requisition_id`) REFERENCES `procurement`.`purchase_requisition` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_purchase_requisition_line_item_id` FOREIGN KEY (`item_id`) REFERENCES `inventory`.`inventory_item` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_purchase_requisition_line_1` CHECK ((`quantity` > 0)),
  CONSTRAINT `chk_purchase_requisition_line_2` CHECK ((`estimated_unit_cost` >= 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_requisition_line_insert_audit`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_requisition_line_update_audit`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_requisition_line_delete_audit`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_requisition_line_version`;

DELIMITER $$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_line_insert_audit` AFTER INSERT ON `procurement`.`purchase_requisition_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_requisition_line',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,
          JSON_OBJECT('id', NEW.`id`, 'requisition_id', NEW.`requisition_id`, 'line_no', NEW.`line_no`, 'item_id', NEW.`item_id`,
                      'quantity', NEW.`quantity`, 'estimated_unit_cost', NEW.`estimated_unit_cost`, 'needed_by', NEW.`needed_by`,
                      'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`,
                      'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_line_update_audit` AFTER UPDATE ON `procurement`.`purchase_requisition_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_requisition_line',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
          JSON_OBJECT('id', OLD.`id`, 'requisition_id', OLD.`requisition_id`, 'line_no', OLD.`line_no`, 'item_id', OLD.`item_id`,
                      'quantity', OLD.`quantity`, 'estimated_unit_cost', OLD.`estimated_unit_cost`, 'needed_by', OLD.`needed_by`,
                      'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`,
                      'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),
          JSON_OBJECT('id', NEW.`id`, 'requisition_id', NEW.`requisition_id`, 'line_no', NEW.`line_no`, 'item_id', NEW.`item_id`,
                      'quantity', NEW.`quantity`, 'estimated_unit_cost', NEW.`estimated_unit_cost`, 'needed_by', NEW.`needed_by`,
                      'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`,
                      'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_line_delete_audit` AFTER DELETE ON `procurement`.`purchase_requisition_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_requisition_line',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
          JSON_OBJECT('id', OLD.`id`, 'requisition_id', OLD.`requisition_id`, 'line_no', OLD.`line_no`, 'item_id', OLD.`item_id`,
                      'quantity', OLD.`quantity`, 'estimated_unit_cost', OLD.`estimated_unit_cost`, 'needed_by', OLD.`needed_by`,
                      'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`,
                      'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`), NULL);
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_line_version` BEFORE UPDATE ON `procurement`.`purchase_requisition_line` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

DELIMITER ;

-- ---------------------------------------------------------------------------
-- 2. Reference data
-- ---------------------------------------------------------------------------
INSERT INTO reference_data.ref_domain (module_code, domain_code, name, description, system_managed, created_by, updated_by)
SELECT d.m, d.c, d.n, d.d, d.s, 'seed-script', 'seed-script'
FROM (SELECT 'INVENTORY' AS m, 'INVENTORY_GL_CLASS' AS c, 'Inventory GL class' AS n,
             'Which inventory and expense accounts an item category posts to' AS d, TRUE AS s
      UNION ALL SELECT 'INVENTORY', 'ITEM_CATEGORY_CLASS', 'Item category GL class',
             'Category code -> GL class (kept by Inventory > Categories)', TRUE) d
WHERE NOT EXISTS (SELECT 1 FROM reference_data.ref_domain x WHERE x.domain_code = d.c);

INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, active, created_by, updated_by)
SELECT d.id, v.k, v.l, v.o, TRUE, 'seed-script', 'seed-script'
FROM reference_data.ref_domain d
JOIN (SELECT 'FEED' AS k, 'Feed & bedding (1300 / 5300)' AS l, 10 AS o
      UNION ALL SELECT 'FNB', 'Food & beverage (1310 / 5200)', 20
      UNION ALL SELECT 'STORES', 'Stores & supplies (1320 / 5500)', 30) v
WHERE d.domain_code = 'INVENTORY_GL_CLASS'
  AND NOT EXISTS (SELECT 1 FROM reference_data.ref_value y WHERE y.domain_id = d.id AND y.value_key = v.k);

-- ---------------------------------------------------------------------------
-- 3. Posting rules and event codes
-- ---------------------------------------------------------------------------
INSERT INTO financial_gl.posting_rule (entity_id, source_module, event_code, debit_account_id, credit_account_id, active, created_by, updated_by)
SELECT le.id, r.m, r.event_code, d.id, c.id, TRUE, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
JOIN (SELECT 'PROCUREMENT' AS m, 'GOODS_RECEIVED_FNB' AS event_code, '1310' AS dr, '2110' AS cr
      UNION ALL SELECT 'PROCUREMENT', 'GOODS_RECEIVED_STORES',   '1320', '2110'
      UNION ALL SELECT 'PROCUREMENT', 'GOODS_RETURNED',          '2110', '1300'
      UNION ALL SELECT 'PROCUREMENT', 'GOODS_RETURNED_FNB',      '2110', '1310'
      UNION ALL SELECT 'PROCUREMENT', 'GOODS_RETURNED_STORES',   '2110', '1320'
      UNION ALL SELECT 'INVENTORY',   'STOCK_ISSUE_FNB',         '5200', '1310'
      UNION ALL SELECT 'INVENTORY',   'STOCK_ISSUE_STORES',      '5500', '1320'
      UNION ALL SELECT 'INVENTORY',   'STOCK_ADJUSTMENT_FNB',    '5600', '1310'
      UNION ALL SELECT 'INVENTORY',   'STOCK_ADJUSTMENT_STORES', '5600', '1320'
      UNION ALL SELECT 'INVENTORY',   'STOCK_GAIN',              '1300', '5600'
      UNION ALL SELECT 'INVENTORY',   'STOCK_GAIN_FNB',          '1310', '5600'
      UNION ALL SELECT 'INVENTORY',   'STOCK_GAIN_STORES',       '1320', '5600'
      UNION ALL SELECT 'INVENTORY',   'STOCK_RETURN',            '2110', '1300'
      UNION ALL SELECT 'INVENTORY',   'STOCK_RETURN_FNB',        '2110', '1310'
      UNION ALL SELECT 'INVENTORY',   'STOCK_RETURN_STORES',     '2110', '1320') r
JOIN financial_gl.gl_account d ON d.entity_id = le.id AND d.account_code = r.dr
JOIN financial_gl.gl_account c ON c.entity_id = le.id AND c.account_code = r.cr
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM financial_gl.posting_rule p
                   WHERE p.entity_id = le.id AND p.source_module = r.m AND p.event_code = r.event_code);

INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, active, created_by, updated_by)
SELECT d.id, v.k, v.l, (SELECT COALESCE(MAX(x.sort_order), 0) FROM reference_data.ref_value x WHERE x.domain_id = d.id) + v.o,
       TRUE, 'seed-script', 'seed-script'
FROM reference_data.ref_domain d
JOIN (SELECT 'GOODS_RECEIVED_FNB' AS k, 'Goods received - food & beverage' AS l, 1 AS o
      UNION ALL SELECT 'GOODS_RECEIVED_STORES', 'Goods received - stores', 2
      UNION ALL SELECT 'GOODS_RETURNED', 'Goods receipt reversed - feed & bedding', 3
      UNION ALL SELECT 'GOODS_RETURNED_FNB', 'Goods receipt reversed - food & beverage', 4
      UNION ALL SELECT 'GOODS_RETURNED_STORES', 'Goods receipt reversed - stores', 5
      UNION ALL SELECT 'STOCK_ISSUE_FNB', 'Stock issued - food & beverage', 6
      UNION ALL SELECT 'STOCK_ISSUE_STORES', 'Stock issued - stores', 7
      UNION ALL SELECT 'STOCK_ADJUSTMENT_FNB', 'Stock count loss - food & beverage', 8
      UNION ALL SELECT 'STOCK_ADJUSTMENT_STORES', 'Stock count loss - stores', 9
      UNION ALL SELECT 'STOCK_GAIN', 'Stock count gain - feed & bedding', 10
      UNION ALL SELECT 'STOCK_GAIN_FNB', 'Stock count gain - food & beverage', 11
      UNION ALL SELECT 'STOCK_GAIN_STORES', 'Stock count gain - stores', 12
      UNION ALL SELECT 'STOCK_RETURN', 'Stock returned to supplier - feed & bedding', 13
      UNION ALL SELECT 'STOCK_RETURN_FNB', 'Stock returned to supplier - food & beverage', 14
      UNION ALL SELECT 'STOCK_RETURN_STORES', 'Stock returned to supplier - stores', 15) v
WHERE d.domain_code = 'ACCOUNTING_EVENT_CODE'
  AND NOT EXISTS (SELECT 1 FROM reference_data.ref_value y WHERE y.domain_id = d.id AND y.value_key = v.k);

-- ---------------------------------------------------------------------------
-- 4. Guard triggers
-- ---------------------------------------------------------------------------
DROP TRIGGER IF EXISTS `inventory`.`trg_stock_movement_guard_ins`;
DROP TRIGGER IF EXISTS `inventory`.`trg_stock_movement_guard_upd`;
DROP TRIGGER IF EXISTS `inventory`.`trg_stock_movement_guard_del`;
DROP TRIGGER IF EXISTS `inventory`.`trg_inventory_item_guard_upd`;
DROP TRIGGER IF EXISTS `inventory`.`trg_stock_lot_guard_upd`;
DROP TRIGGER IF EXISTS `procurement`.`trg_supplier_guard_upd`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_requisition_guard_upd`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_requisition_line_guard_ins`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_requisition_line_guard_upd`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_requisition_line_guard_del`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_order_guard_ins`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_order_guard_upd`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_order_line_guard_ins`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_order_line_guard_upd`;
DROP TRIGGER IF EXISTS `procurement`.`trg_purchase_order_line_guard_del`;
DROP TRIGGER IF EXISTS `procurement`.`trg_goods_receipt_guard_ins`;
DROP TRIGGER IF EXISTS `procurement`.`trg_goods_receipt_guard_upd`;
DROP TRIGGER IF EXISTS `procurement`.`trg_goods_receipt_line_guard_ins`;
DROP TRIGGER IF EXISTS `procurement`.`trg_goods_receipt_line_guard_upd`;
DROP TRIGGER IF EXISTS `procurement`.`trg_goods_receipt_line_guard_del`;

DELIMITER $$

CREATE TRIGGER `inventory`.`trg_stock_movement_guard_ins` BEFORE INSERT ON `inventory`.`stock_movement` FOR EACH ROW
BEGIN
  DECLARE v_on_hand DECIMAL(18,3);
  DECLARE v_active BOOLEAN;
  IF (NEW.movement_type = 'RECEIPT' AND (NEW.to_location_id IS NULL OR NEW.from_location_id IS NOT NULL))
     OR (NEW.movement_type IN ('ISSUE', 'RETURN') AND (NEW.from_location_id IS NULL OR NEW.to_location_id IS NOT NULL))
     OR (NEW.movement_type = 'TRANSFER' AND (NEW.from_location_id IS NULL OR NEW.to_location_id IS NULL))
     OR (NEW.movement_type = 'ADJUSTMENT' AND NOT ((NEW.from_location_id IS NULL) XOR (NEW.to_location_id IS NULL))) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Locations do not fit the movement type (receipt: to; issue / return: from; transfer: both; adjustment: one)';
  END IF;
  IF NEW.lot_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM `inventory`.`stock_lot` l WHERE l.id = NEW.lot_id AND l.item_id = NEW.item_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The lot belongs to another item';
  END IF;
  SELECT i.is_active INTO v_active FROM `inventory`.`inventory_item` i WHERE i.id = NEW.item_id;
  IF NEW.to_location_id IS NOT NULL AND NOT v_active THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'An inactive item cannot be taken into stock';
  END IF;
  IF NEW.from_location_id IS NOT NULL THEN
    SELECT COALESCE(SUM(CASE WHEN m.to_location_id = NEW.from_location_id THEN m.quantity ELSE -m.quantity END), 0) INTO v_on_hand
      FROM `inventory`.`stock_movement` m
     WHERE m.item_id = NEW.item_id
       AND (m.to_location_id = NEW.from_location_id OR m.from_location_id = NEW.from_location_id)
       AND (NEW.lot_id IS NULL OR m.lot_id = NEW.lot_id);
    IF v_on_hand < NEW.quantity THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Not enough stock at the location - stock cannot go negative';
    END IF;
  END IF;
END$$

CREATE TRIGGER `inventory`.`trg_stock_movement_guard_upd` BEFORE UPDATE ON `inventory`.`stock_movement` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Stock movements are a ledger - post a correcting movement instead';
END$$

CREATE TRIGGER `inventory`.`trg_stock_movement_guard_del` BEFORE DELETE ON `inventory`.`stock_movement` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Stock movements are a ledger - post a correcting movement instead';
END$$

CREATE TRIGGER `inventory`.`trg_inventory_item_guard_upd` BEFORE UPDATE ON `inventory`.`inventory_item` FOR EACH ROW
BEGIN
  IF (NEW.sku <> OLD.sku OR NEW.uom <> OLD.uom)
     AND EXISTS (SELECT 1 FROM `inventory`.`stock_movement` m WHERE m.item_id = OLD.id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'SKU and unit of an item with stock movements cannot be changed';
  END IF;
END$$

CREATE TRIGGER `inventory`.`trg_stock_lot_guard_upd` BEFORE UPDATE ON `inventory`.`stock_lot` FOR EACH ROW
BEGIN
  IF NEW.item_id <> OLD.item_id OR NEW.lot_number <> OLD.lot_number THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Item and number of a lot cannot be changed';
  END IF;
  IF NEW.unit_cost <> OLD.unit_cost AND EXISTS (SELECT 1 FROM `inventory`.`stock_movement` m WHERE m.lot_id = OLD.id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The cost of a lot with stock movements cannot be changed';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_supplier_guard_upd` BEFORE UPDATE ON `procurement`.`supplier` FOR EACH ROW
BEGIN
  IF NEW.party_id <> OLD.party_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The party of a supplier cannot be changed';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_guard_upd` BEFORE UPDATE ON `procurement`.`purchase_requisition` FOR EACH ROW
BEGIN
  IF NEW.requisition_no <> OLD.requisition_no OR NEW.entity_id <> OLD.entity_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Number and entity of a requisition cannot be changed';
  END IF;
  IF NEW.status <> OLD.status AND NOT ((OLD.status = 'DRAFT' AND NEW.status = 'SUBMITTED')
       OR (OLD.status = 'SUBMITTED' AND NEW.status IN ('APPROVED', 'REJECTED', 'DRAFT'))
       OR (OLD.status = 'APPROVED' AND NEW.status = 'CLOSED')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Requisitions move DRAFT -> SUBMITTED -> APPROVED / REJECTED, APPROVED -> CLOSED';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_line_guard_ins` BEFORE INSERT ON `procurement`.`purchase_requisition_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `procurement`.`purchase_requisition` r WHERE r.id = NEW.requisition_id AND r.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Lines can only be added to a DRAFT requisition';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_line_guard_upd` BEFORE UPDATE ON `procurement`.`purchase_requisition_line` FOR EACH ROW
BEGIN
  IF NEW.requisition_id <> OLD.requisition_id
     OR NOT EXISTS (SELECT 1 FROM `procurement`.`purchase_requisition` r WHERE r.id = OLD.requisition_id AND r.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Lines can only be changed while the requisition is DRAFT';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_line_guard_del` BEFORE DELETE ON `procurement`.`purchase_requisition_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `procurement`.`purchase_requisition` r WHERE r.id = OLD.requisition_id AND r.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Lines can only be removed while the requisition is DRAFT';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_guard_ins` BEFORE INSERT ON `procurement`.`purchase_order` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `procurement`.`supplier` s WHERE s.id = NEW.supplier_id AND s.status = 'ACTIVE') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Purchase orders can only be raised to an ACTIVE supplier';
  END IF;
  IF NEW.status <> 'DRAFT' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new purchase order must be DRAFT';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_guard_upd` BEFORE UPDATE ON `procurement`.`purchase_order` FOR EACH ROW
BEGIN
  IF NEW.po_number <> OLD.po_number OR NEW.entity_id <> OLD.entity_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Number and entity of a purchase order cannot be changed';
  END IF;
  IF OLD.status <> 'DRAFT' AND (NEW.supplier_id <> OLD.supplier_id OR NEW.currency <> OLD.currency) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Supplier and currency are fixed once the order is approved';
  END IF;
  IF NEW.status <> OLD.status AND NOT ((OLD.status = 'DRAFT' AND NEW.status IN ('APPROVED', 'CANCELLED'))
       OR (OLD.status = 'APPROVED' AND NEW.status IN ('SENT', 'CANCELLED', 'DRAFT'))
       OR (OLD.status = 'SENT' AND NEW.status IN ('PART_RECEIVED', 'RECEIVED', 'CANCELLED'))
       OR (OLD.status = 'PART_RECEIVED' AND NEW.status IN ('RECEIVED', 'SENT'))
       OR (OLD.status = 'RECEIVED' AND NEW.status = 'PART_RECEIVED')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Purchase orders move DRAFT -> APPROVED -> SENT -> PART_RECEIVED -> RECEIVED';
  END IF;
  IF NEW.status = 'CANCELLED' AND EXISTS (SELECT 1 FROM `procurement`.`goods_receipt` g WHERE g.po_id = OLD.id AND g.status = 'POSTED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'An order with posted goods receipts cannot be cancelled';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_line_guard_ins` BEFORE INSERT ON `procurement`.`purchase_order_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `procurement`.`purchase_order` o WHERE o.id = NEW.po_id AND o.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Lines can only be added to a DRAFT purchase order';
  END IF;
  IF NEW.received_qty <> 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new order line has nothing received';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_line_guard_upd` BEFORE UPDATE ON `procurement`.`purchase_order_line` FOR EACH ROW
BEGIN
  IF NEW.po_id <> OLD.po_id OR NEW.line_no <> OLD.line_no THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Order and line number cannot be changed';
  END IF;
  IF (NEW.item_id <> OLD.item_id OR NEW.ordered_qty <> OLD.ordered_qty OR NEW.unit_price <> OLD.unit_price)
     AND NOT EXISTS (SELECT 1 FROM `procurement`.`purchase_order` o WHERE o.id = OLD.po_id AND o.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Order lines can only be changed while the order is DRAFT';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_line_guard_del` BEFORE DELETE ON `procurement`.`purchase_order_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `procurement`.`purchase_order` o WHERE o.id = OLD.po_id AND o.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Order lines can only be removed while the order is DRAFT';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_guard_ins` BEFORE INSERT ON `procurement`.`goods_receipt` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `procurement`.`purchase_order` o WHERE o.id = NEW.po_id AND o.status IN ('SENT', 'PART_RECEIVED')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Goods can only be received against a SENT or PART_RECEIVED order';
  END IF;
  IF NEW.status <> 'DRAFT' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new goods receipt must be DRAFT';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_guard_upd` BEFORE UPDATE ON `procurement`.`goods_receipt` FOR EACH ROW
BEGIN
  IF NEW.po_id <> OLD.po_id OR NEW.receipt_number <> OLD.receipt_number THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Order and number of a goods receipt cannot be changed';
  END IF;
  IF NEW.status <> OLD.status AND NOT ((OLD.status = 'DRAFT' AND NEW.status = 'POSTED')
                                       OR (OLD.status = 'POSTED' AND NEW.status = 'REVERSED')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Goods receipts move DRAFT -> POSTED -> REVERSED';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_line_guard_ins` BEFORE INSERT ON `procurement`.`goods_receipt_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `procurement`.`goods_receipt` g WHERE g.id = NEW.receipt_id AND g.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Lines can only be added to a DRAFT goods receipt';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM `procurement`.`goods_receipt` g JOIN `procurement`.`purchase_order_line` l ON l.po_id = g.po_id
                  WHERE g.id = NEW.receipt_id AND l.id = NEW.po_line_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The order line belongs to another purchase order';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_line_guard_upd` BEFORE UPDATE ON `procurement`.`goods_receipt_line` FOR EACH ROW
BEGIN
  IF NEW.receipt_id <> OLD.receipt_id OR NEW.po_line_id <> OLD.po_line_id
     OR NOT EXISTS (SELECT 1 FROM `procurement`.`goods_receipt` g WHERE g.id = OLD.receipt_id AND g.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Receipt lines can only be changed while the receipt is DRAFT';
  END IF;
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_line_guard_del` BEFORE DELETE ON `procurement`.`goods_receipt_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `procurement`.`goods_receipt` g WHERE g.id = OLD.receipt_id AND g.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Receipt lines can only be removed while the receipt is DRAFT';
  END IF;
END$$

DELIMITER ;

-- ---------------------------------------------------------------------------
-- 5. Demo data (only what is missing)
-- ---------------------------------------------------------------------------
SET @entity = (SELECT id FROM enterprise_core.legal_entity WHERE code = 'RSTC');
SET @main = (SELECT id FROM enterprise_core.venue WHERE code = 'MAIN');
SET @train = (SELECT id FROM enterprise_core.venue WHERE code = 'TRAIN');

INSERT INTO inventory.item_category (code, name, created_by, updated_by)
SELECT c.c, c.n, 'seed-script', 'seed-script'
FROM (SELECT 'FEED' AS c, 'Horse feed' AS n UNION ALL SELECT 'BEDDING', 'Bedding'
      UNION ALL SELECT 'FNB_FOOD', 'Kitchen - food' UNION ALL SELECT 'FNB_BEV', 'Bar & cellar - beverages'
      UNION ALL SELECT 'STORES', 'Stores & maintenance') c
WHERE NOT EXISTS (SELECT 1 FROM inventory.item_category x WHERE x.code = c.c);

INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, active, created_by, updated_by)
SELECT d.id, v.k, v.l, v.o, TRUE, 'seed-script', 'seed-script'
FROM reference_data.ref_domain d
JOIN (SELECT 'FEED' AS k, 'FEED' AS l, 10 AS o UNION ALL SELECT 'BEDDING', 'FEED', 20
      UNION ALL SELECT 'FNB_FOOD', 'FNB', 30 UNION ALL SELECT 'FNB_BEV', 'FNB', 40
      UNION ALL SELECT 'STORES', 'STORES', 50) v
WHERE d.domain_code = 'ITEM_CATEGORY_CLASS'
  AND NOT EXISTS (SELECT 1 FROM reference_data.ref_value y WHERE y.domain_id = d.id AND y.value_key = v.k);

INSERT INTO inventory.stock_location (venue_id, code, name, created_by, updated_by)
SELECT l.v, l.c, l.n, 'seed-script', 'seed-script'
FROM (SELECT @main AS v, 'FEED-BARN' AS c, 'Feed barn' AS n
      UNION ALL SELECT @main, 'KITCHEN', 'Paddock Grill kitchen'
      UNION ALL SELECT @main, 'CELLAR', 'Beverage cellar'
      UNION ALL SELECT @main, 'STORES', 'Maintenance stores'
      UNION ALL SELECT @train, 'TC-BARN', 'Training centre barn') l
WHERE l.v IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM inventory.stock_location x WHERE x.venue_id = l.v AND x.code = l.c);

INSERT INTO inventory.inventory_item (category_id, sku, description, uom, standard_cost, reorder_point, is_active, created_by, updated_by)
SELECT c.id, i.s, i.d, i.u, i.cost, i.rp, TRUE, 'seed-script', 'seed-script'
FROM (SELECT 'FEED' AS cat, 'FEED-OATS-25' AS s, 'Rolled oats, 25 kg bag' AS d, 'BAG' AS u, 18.5000 AS cost, 40.000 AS rp
      UNION ALL SELECT 'FEED', 'FEED-HAY', 'Timothy hay, small bale', 'BALE', 9.7500, 100.000
      UNION ALL SELECT 'BEDDING', 'BED-SHAVINGS', 'Pine shavings, compressed bale', 'BALE', 7.2000, 60.000
      UNION ALL SELECT 'FNB_FOOD', 'FNB-RIBEYE', 'Ribeye, prime', 'KG', 24.0000, 15.000
      UNION ALL SELECT 'FNB_FOOD', 'FNB-SALMON', 'Salmon fillet', 'KG', 19.5000, 10.000
      UNION ALL SELECT 'FNB_BEV', 'BEV-RED-BTL', 'House red wine, 750 ml', 'BOTTLE', 8.4000, 48.000
      UNION ALL SELECT 'FNB_BEV', 'BEV-BEER-CASE', 'Craft beer, case of 24', 'CASE', 32.0000, 10.000
      UNION ALL SELECT 'FNB_BEV', 'BEV-BOURBON', 'Kentucky bourbon, 1 l', 'BOTTLE', 27.0000, 12.000
      UNION ALL SELECT 'STORES', 'STO-RAKE', 'Stable rake', 'EA', 14.0000, 5.000
      UNION ALL SELECT 'STORES', 'STO-BULB', 'LED bulb, 12 W', 'EA', 2.1000, 50.000) i
JOIN inventory.item_category c ON c.code = i.cat
WHERE NOT EXISTS (SELECT 1 FROM inventory.inventory_item x WHERE x.sku = i.s);

-- opening stock (count gains) only while the ledger is empty
SET @inv_seed = (SELECT COUNT(*) = 0 FROM inventory.stock_movement);
INSERT INTO inventory.stock_movement (item_id, lot_id, from_location_id, to_location_id, movement_type, quantity, reference_type,
                                      reference_id, moved_at, unit_cost, created_by, updated_by)
SELECT i.id, NULL, NULL, l.id, 'ADJUSTMENT', o.q, 'OPENING', NULL, TIMESTAMP(DATE_SUB(CURDATE(), INTERVAL 7 DAY), '08:00:00'),
       i.standard_cost, 'seed-script', 'seed-script'
FROM (SELECT 'FEED-OATS-25' AS s, 'FEED-BARN' AS loc, 30.000 AS q
      UNION ALL SELECT 'FEED-OATS-25', 'TC-BARN', 12.000
      UNION ALL SELECT 'FEED-HAY', 'FEED-BARN', 140.000
      UNION ALL SELECT 'BED-SHAVINGS', 'FEED-BARN', 45.000
      UNION ALL SELECT 'FNB-RIBEYE', 'KITCHEN', 8.000
      UNION ALL SELECT 'FNB-SALMON', 'KITCHEN', 12.500
      UNION ALL SELECT 'BEV-RED-BTL', 'CELLAR', 96.000
      UNION ALL SELECT 'BEV-BEER-CASE', 'CELLAR', 6.000
      UNION ALL SELECT 'BEV-BOURBON', 'CELLAR', 18.000
      UNION ALL SELECT 'STO-RAKE', 'STORES', 6.000
      UNION ALL SELECT 'STO-BULB', 'STORES', 120.000) o
JOIN inventory.inventory_item i ON i.sku = o.s
JOIN inventory.stock_location l ON l.code = o.loc
WHERE @inv_seed;

INSERT INTO enterprise_core.party (party_type, display_name, external_ref, email, phone, status, created_by, updated_by)
SELECT 'ORGANIZATION', 'Midwest Restaurant Supply', 'SUP-0003', 'orders@midwestrs.example', '+1-312-555-0603', 'ACTIVE', 'seed-script', 'seed-script'
WHERE NOT EXISTS (SELECT 1 FROM enterprise_core.party WHERE external_ref = 'SUP-0003');

INSERT INTO procurement.supplier (party_id, supplier_code, payment_terms_days, tax_identifier, status, created_by, updated_by)
SELECT p.id, s.code, s.terms, s.tax, s.st, 'seed-script', 'seed-script'
FROM (SELECT 'SUP-0001' AS ref, 'PRAIRIE' AS code, 30 AS terms, '36-1234567' AS tax, 'ACTIVE' AS st
      UNION ALL SELECT 'SUP-0002', 'LAKESHORE', 14, '36-7654321', 'ACTIVE'
      UNION ALL SELECT 'SUP-0003', 'MIDWEST', 30, NULL, 'PENDING') s
JOIN enterprise_core.party p ON p.external_ref = s.ref
WHERE NOT EXISTS (SELECT 1 FROM procurement.supplier x WHERE x.party_id = p.id);

-- a submitted requisition and a sent purchase order for feed (only while procurement is empty)
SET @proc_seed = (SELECT COUNT(*) = 0 FROM procurement.purchase_requisition) AND (SELECT COUNT(*) = 0 FROM procurement.purchase_order);
SET @requester = (SELECT id FROM enterprise_core.party WHERE external_ref = 'EMP-0003');

INSERT INTO procurement.purchase_requisition (entity_id, requester_party_id, requisition_no, requested_on, status, created_by, updated_by)
SELECT @entity, @requester, CONCAT('REQ-', YEAR(CURDATE()), '-000001'), CURDATE(), 'DRAFT', 'seed-script', 'seed-script'
WHERE @proc_seed AND @requester IS NOT NULL;
SET @req = (SELECT id FROM procurement.purchase_requisition WHERE requisition_no = CONCAT('REQ-', YEAR(CURDATE()), '-000001'));

INSERT INTO procurement.purchase_requisition_line (requisition_id, line_no, item_id, quantity, estimated_unit_cost, needed_by, created_by, updated_by)
SELECT @req, r.n, i.id, r.q, i.standard_cost, DATE_ADD(CURDATE(), INTERVAL 7 DAY), 'seed-script', 'seed-script'
FROM (SELECT 1 AS n, 'FNB-RIBEYE' AS s, 20.000 AS q UNION ALL SELECT 2, 'BEV-BEER-CASE', 12.000) r
JOIN inventory.inventory_item i ON i.sku = r.s
WHERE @proc_seed AND @req IS NOT NULL;
UPDATE procurement.purchase_requisition SET status = 'SUBMITTED' WHERE @proc_seed AND id = @req AND status = 'DRAFT';

INSERT INTO procurement.purchase_order (entity_id, supplier_id, requisition_id, po_number, ordered_on, currency, status, created_by, updated_by)
SELECT @entity, s.id, NULL, CONCAT('PO-', YEAR(CURDATE()), '-000001'), CURDATE(), 'USD', 'DRAFT', 'seed-script', 'seed-script'
FROM procurement.supplier s WHERE @proc_seed AND s.supplier_code = 'PRAIRIE';
SET @po = (SELECT id FROM procurement.purchase_order WHERE po_number = CONCAT('PO-', YEAR(CURDATE()), '-000001'));

INSERT INTO procurement.purchase_order_line (po_id, line_no, item_id, ordered_qty, unit_price, received_qty, created_by, updated_by)
SELECT @po, l.n, i.id, l.q, l.p, 0, 'seed-script', 'seed-script'
FROM (SELECT 1 AS n, 'FEED-OATS-25' AS s, 60.000 AS q, 18.2500 AS p
      UNION ALL SELECT 2, 'BED-SHAVINGS', 80.000, 7.1000) l
JOIN inventory.inventory_item i ON i.sku = l.s
WHERE @proc_seed AND @po IS NOT NULL;
UPDATE procurement.purchase_order SET status = 'APPROVED' WHERE @proc_seed AND id = @po AND status = 'DRAFT';
UPDATE procurement.purchase_order SET status = 'SENT' WHERE @proc_seed AND id = @po AND status = 'APPROVED';

INSERT INTO integration.document_sequence (entity_id, sequence_code, next_value, created_by, updated_by)
SELECT @entity, s.c, 2, 'seed-script', 'seed-script'
FROM (SELECT CONCAT('REQ-', YEAR(CURDATE())) AS c UNION ALL SELECT CONCAT('PO-', YEAR(CURDATE()))) s
WHERE @proc_seed AND @entity IS NOT NULL
ON DUPLICATE KEY UPDATE next_value = GREATEST(next_value, 2);

SELECT 'Stage 7 applied' AS result,
       (SELECT COUNT(*) FROM inventory.inventory_item) AS items,
       (SELECT COUNT(*) FROM inventory.stock_location) AS locations,
       (SELECT COUNT(*) FROM procurement.supplier) AS suppliers,
       (SELECT COUNT(*) FROM financial_gl.posting_rule WHERE source_module IN ('INVENTORY', 'PROCUREMENT')) AS stage7_rules,
       (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'procurement' AND table_type = 'BASE TABLE') AS procurement_tables;
