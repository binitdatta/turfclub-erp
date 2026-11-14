-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 8 (Accounts Payable, Accounts Receivable, Treasury)
--   1. Schema additions (idempotent)
--        integration.accounting_event_outbox  + debit_account_code / credit_account_code: an event may name the GL
--                                              account that replaces its posting rule's account on that side (an AP
--                                              line to its expense account, an AR line to its revenue account, a
--                                              payment to the bank's GL account)
--        financial_ap.ap_payment              + bank_account_id (which bank account pays)
--        financial_ar.ar_invoice              + source_reference, receivable_account_id, accounted_by_source
--                                              (invoices built from other modules' events - their revenue is already
--                                              in the GL; unique per entity / module / reference)
--        financial_ar.ar_receipt              + bank_account_id, accounted_by_source
--        financial_ar.ar_import (new)         one row per outbox event AR has taken over (idempotency + exceptions)
--      Audit triggers of the changed tables are recreated with the new columns. 79 tables.
--   2. Reference data: AR_IMPORT_EVENT (which module events become AR invoices, tax lines, settlements, credits)
--   3. GL accounts 4700 Interest income, 4800 Stabling & sundry income, 5610 Purchase price variance,
--      5620 Bank charges, 5650 Purchase tax (non-recoverable)
--   4. Posting rules + ACCOUNTING_EVENT_CODE values
--        AP        AP_INVOICE_POSTED   Dr 2110 GRNI (PO-matched lines)   Cr 2100 AP        (seeded in Stage 2)
--                  AP_INVOICE_EXPENSE  Dr expense (line's account)        Cr 2100
--                  AP_PRICE_VARIANCE   Dr 5610                            Cr 2100           (invoiced above received value)
--                  AP_INVOICE_TAX      Dr 5650                            Cr 2100
--                  AP_PAYMENT          Dr 2100                            Cr bank (1100)    (seeded in Stage 2)
--                  AP_PAYMENT_REVERSAL Dr bank                            Cr 2100
--        AR        AR_INVOICE_POSTED   Dr 1210                            Cr revenue (line's account) (Stage 2)
--                  AR_INVOICE_TAX      Dr 1210                            Cr 2500 sales tax
--                  AR_RECEIPT          Dr bank                            Cr receivable (invoice's account) (Stage 2)
--                  AR_RECEIPT_REVERSAL Dr receivable                      Cr bank
--        TREASURY  BANK_CHARGE         Dr 5620                            Cr bank
--                  BANK_INTEREST       Dr bank                            Cr 4700
--   5. Settings (fee_schedule): AP MATCH_TOLERANCE_PCT, AR TERMS_DAYS, TREASURY MATCH_WINDOW_DAYS
--   6. Guard triggers: invoices (status flow, lines sum to gross, fixed once approved / posted), invoice lines (only
--      while DRAFT, PO line of the invoice's order), payments / receipts (never above the open balance, status flow,
--      never deleted), bank accounts, bank transactions (immutable amounts, status flow), reconciliations (one OPEN
--      per account, statement dates move forward, COMPLETED final), reconciliation lines (same bank account, journal
--      line on the bank's GL account and posted, each transaction / journal line matched once)
--   7. Demo: operating bank account (1100) with two statement lines, a DRAFT supplier invoice, a DRAFT AR invoice
-- Re-runnable.
-- =============================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 0. helpers for idempotent DDL (dropped at the end)
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS integration.tc8_exec;
DROP PROCEDURE IF EXISTS integration.tc8_add_column;
DROP PROCEDURE IF EXISTS integration.tc8_add_constraint;
DELIMITER $$
CREATE PROCEDURE integration.tc8_exec(IN p_sql TEXT)
BEGIN
  SET @tc8_sql = p_sql;
  PREPARE tc8_stmt FROM @tc8_sql;
  EXECUTE tc8_stmt;
  DEALLOCATE PREPARE tc8_stmt;
END$$
CREATE PROCEDURE integration.tc8_add_column(IN p_schema VARCHAR(64), IN p_table VARCHAR(64), IN p_column VARCHAR(64), IN p_ddl TEXT)
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                  WHERE table_schema = p_schema AND table_name = p_table AND column_name = p_column) THEN
    CALL integration.tc8_exec(CONCAT('ALTER TABLE `', p_schema, '`.`', p_table, '` ADD COLUMN ', p_ddl));
  END IF;
END$$
CREATE PROCEDURE integration.tc8_add_constraint(IN p_schema VARCHAR(64), IN p_table VARCHAR(64), IN p_name VARCHAR(64), IN p_ddl TEXT)
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.table_constraints
                  WHERE table_schema = p_schema AND table_name = p_table AND constraint_name = p_name) THEN
    CALL integration.tc8_exec(CONCAT('ALTER TABLE `', p_schema, '`.`', p_table, '` ADD ', p_ddl));
  END IF;
END$$
DELIMITER ;

-- ---------------------------------------------------------------------------
-- 1. Schema additions
-- ---------------------------------------------------------------------------
CALL integration.tc8_add_column('integration', 'accounting_event_outbox', 'debit_account_code', '`debit_account_code` VARCHAR(40) NULL AFTER `description`');
CALL integration.tc8_add_column('integration', 'accounting_event_outbox', 'credit_account_code', '`credit_account_code` VARCHAR(40) NULL AFTER `debit_account_code`');

CALL integration.tc8_add_column('financial_ap', 'ap_payment', 'bank_account_id', '`bank_account_id` BIGINT UNSIGNED NULL AFTER `journal_id`');
CALL integration.tc8_add_constraint('financial_ap', 'ap_payment', 'fk_ap_payment_bank_account_id',
  'CONSTRAINT `fk_ap_payment_bank_account_id` FOREIGN KEY (`bank_account_id`) REFERENCES `treasury`.`bank_account` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT');

CALL integration.tc8_add_column('financial_ar', 'ar_invoice', 'source_reference', '`source_reference` VARCHAR(100) NULL AFTER `source_module`');
CALL integration.tc8_add_column('financial_ar', 'ar_invoice', 'receivable_account_id', '`receivable_account_id` BIGINT UNSIGNED NULL AFTER `source_reference`');
CALL integration.tc8_add_column('financial_ar', 'ar_invoice', 'accounted_by_source', '`accounted_by_source` BOOLEAN NOT NULL DEFAULT FALSE AFTER `receivable_account_id`');
CALL integration.tc8_add_constraint('financial_ar', 'ar_invoice', 'fk_ar_invoice_receivable_account_id',
  'CONSTRAINT `fk_ar_invoice_receivable_account_id` FOREIGN KEY (`receivable_account_id`) REFERENCES `financial_gl`.`gl_account` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT');
CALL integration.tc8_add_constraint('financial_ar', 'ar_invoice', 'uq_ar_invoice_2',
  'CONSTRAINT `uq_ar_invoice_2` UNIQUE (`entity_id`, `source_module`, `source_reference`)');

CALL integration.tc8_add_column('financial_ar', 'ar_receipt', 'bank_account_id', '`bank_account_id` BIGINT UNSIGNED NULL AFTER `journal_id`');
CALL integration.tc8_add_column('financial_ar', 'ar_receipt', 'accounted_by_source', '`accounted_by_source` BOOLEAN NOT NULL DEFAULT FALSE AFTER `bank_account_id`');
CALL integration.tc8_add_constraint('financial_ar', 'ar_receipt', 'fk_ar_receipt_bank_account_id',
  'CONSTRAINT `fk_ar_receipt_bank_account_id` FOREIGN KEY (`bank_account_id`) REFERENCES `treasury`.`bank_account` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT');

CREATE TABLE IF NOT EXISTS `financial_ar`.`ar_import` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` varchar(128) NOT NULL DEFAULT 'system',
  `updated_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` varchar(128) NOT NULL DEFAULT 'system',
  `version_no` bigint unsigned NOT NULL DEFAULT '1',
  `outbox_event_id` bigint unsigned NOT NULL,
  `source_module` varchar(50) NOT NULL,
  `event_code` varchar(80) NOT NULL,
  `source_reference` varchar(100) NOT NULL,
  `invoice_id` bigint unsigned DEFAULT NULL,
  `result` enum('INVOICED','ADDED','SETTLED','CREDITED','SKIPPED') NOT NULL,
  `message` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_ar_import_1` (`outbox_event_id`),
  KEY `idx_ar_import_invoice_id` (`invoice_id`),
  KEY `idx_ar_import_result` (`result`),
  CONSTRAINT `fk_ar_import_outbox_event_id` FOREIGN KEY (`outbox_event_id`) REFERENCES `integration`.`accounting_event_outbox` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_ar_import_invoice_id` FOREIGN KEY (`invoice_id`) REFERENCES `financial_ar`.`ar_invoice` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- audit + version triggers of the new / changed tables (with the new columns)
DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_payment_insert_audit`;

DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_payment_update_audit`;

DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_payment_delete_audit`;

DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_payment_version`;

DELIMITER $$

CREATE TRIGGER `financial_ap`.`trg_ap_payment_insert_audit` AFTER INSERT ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_payment',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,
          JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'payment_reference', NEW.`payment_reference`, 'paid_on', NEW.`paid_on`, 'amount', NEW.`amount`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'bank_account_id', NEW.`bank_account_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_payment_update_audit` AFTER UPDATE ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_payment',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
          JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'payment_reference', OLD.`payment_reference`, 'paid_on', OLD.`paid_on`, 'amount', OLD.`amount`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'bank_account_id', OLD.`bank_account_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),
          JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'payment_reference', NEW.`payment_reference`, 'paid_on', NEW.`paid_on`, 'amount', NEW.`amount`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'bank_account_id', NEW.`bank_account_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_payment_delete_audit` AFTER DELETE ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_payment',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
          JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'payment_reference', OLD.`payment_reference`, 'paid_on', OLD.`paid_on`, 'amount', OLD.`amount`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'bank_account_id', OLD.`bank_account_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`), NULL);
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_payment_version` BEFORE UPDATE ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

DELIMITER ;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_invoice_insert_audit`;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_invoice_update_audit`;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_invoice_delete_audit`;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_invoice_version`;

DELIMITER $$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_insert_audit` AFTER INSERT ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_invoice',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,
          JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'customer_party_id', NEW.`customer_party_id`, 'invoice_number', NEW.`invoice_number`, 'invoice_date', NEW.`invoice_date`, 'due_date', NEW.`due_date`, 'currency', NEW.`currency`, 'gross_amount', NEW.`gross_amount`, 'source_module', NEW.`source_module`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'source_reference', NEW.`source_reference`, 'receivable_account_id', NEW.`receivable_account_id`, 'accounted_by_source', NEW.`accounted_by_source`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_update_audit` AFTER UPDATE ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_invoice',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
          JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'customer_party_id', OLD.`customer_party_id`, 'invoice_number', OLD.`invoice_number`, 'invoice_date', OLD.`invoice_date`, 'due_date', OLD.`due_date`, 'currency', OLD.`currency`, 'gross_amount', OLD.`gross_amount`, 'source_module', OLD.`source_module`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'source_reference', OLD.`source_reference`, 'receivable_account_id', OLD.`receivable_account_id`, 'accounted_by_source', OLD.`accounted_by_source`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),
          JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'customer_party_id', NEW.`customer_party_id`, 'invoice_number', NEW.`invoice_number`, 'invoice_date', NEW.`invoice_date`, 'due_date', NEW.`due_date`, 'currency', NEW.`currency`, 'gross_amount', NEW.`gross_amount`, 'source_module', NEW.`source_module`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'source_reference', NEW.`source_reference`, 'receivable_account_id', NEW.`receivable_account_id`, 'accounted_by_source', NEW.`accounted_by_source`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_delete_audit` AFTER DELETE ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_invoice',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
          JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'customer_party_id', OLD.`customer_party_id`, 'invoice_number', OLD.`invoice_number`, 'invoice_date', OLD.`invoice_date`, 'due_date', OLD.`due_date`, 'currency', OLD.`currency`, 'gross_amount', OLD.`gross_amount`, 'source_module', OLD.`source_module`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'source_reference', OLD.`source_reference`, 'receivable_account_id', OLD.`receivable_account_id`, 'accounted_by_source', OLD.`accounted_by_source`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`), NULL);
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_version` BEFORE UPDATE ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

DELIMITER ;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_receipt_insert_audit`;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_receipt_update_audit`;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_receipt_delete_audit`;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_receipt_version`;

DELIMITER $$

CREATE TRIGGER `financial_ar`.`trg_ar_receipt_insert_audit` AFTER INSERT ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_receipt',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,
          JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'receipt_reference', NEW.`receipt_reference`, 'received_on', NEW.`received_on`, 'amount', NEW.`amount`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'bank_account_id', NEW.`bank_account_id`, 'accounted_by_source', NEW.`accounted_by_source`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_receipt_update_audit` AFTER UPDATE ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_receipt',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
          JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'receipt_reference', OLD.`receipt_reference`, 'received_on', OLD.`received_on`, 'amount', OLD.`amount`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'bank_account_id', OLD.`bank_account_id`, 'accounted_by_source', OLD.`accounted_by_source`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),
          JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'receipt_reference', NEW.`receipt_reference`, 'received_on', NEW.`received_on`, 'amount', NEW.`amount`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'bank_account_id', NEW.`bank_account_id`, 'accounted_by_source', NEW.`accounted_by_source`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_receipt_delete_audit` AFTER DELETE ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_receipt',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
          JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'receipt_reference', OLD.`receipt_reference`, 'received_on', OLD.`received_on`, 'amount', OLD.`amount`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'bank_account_id', OLD.`bank_account_id`, 'accounted_by_source', OLD.`accounted_by_source`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`), NULL);
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_receipt_version` BEFORE UPDATE ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

DELIMITER ;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_import_insert_audit`;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_import_update_audit`;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_import_delete_audit`;

DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_import_version`;

DELIMITER $$

CREATE TRIGGER `financial_ar`.`trg_ar_import_insert_audit` AFTER INSERT ON `financial_ar`.`ar_import` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_import',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,
          JSON_OBJECT('id', NEW.`id`, 'outbox_event_id', NEW.`outbox_event_id`, 'source_module', NEW.`source_module`, 'event_code', NEW.`event_code`, 'source_reference', NEW.`source_reference`, 'invoice_id', NEW.`invoice_id`, 'result', NEW.`result`, 'message', NEW.`message`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_import_update_audit` AFTER UPDATE ON `financial_ar`.`ar_import` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_import',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
          JSON_OBJECT('id', OLD.`id`, 'outbox_event_id', OLD.`outbox_event_id`, 'source_module', OLD.`source_module`, 'event_code', OLD.`event_code`, 'source_reference', OLD.`source_reference`, 'invoice_id', OLD.`invoice_id`, 'result', OLD.`result`, 'message', OLD.`message`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),
          JSON_OBJECT('id', NEW.`id`, 'outbox_event_id', NEW.`outbox_event_id`, 'source_module', NEW.`source_module`, 'event_code', NEW.`event_code`, 'source_reference', NEW.`source_reference`, 'invoice_id', NEW.`invoice_id`, 'result', NEW.`result`, 'message', NEW.`message`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_import_delete_audit` AFTER DELETE ON `financial_ar`.`ar_import` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_import',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
          JSON_OBJECT('id', OLD.`id`, 'outbox_event_id', OLD.`outbox_event_id`, 'source_module', OLD.`source_module`, 'event_code', OLD.`event_code`, 'source_reference', OLD.`source_reference`, 'invoice_id', OLD.`invoice_id`, 'result', OLD.`result`, 'message', OLD.`message`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`), NULL);
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_import_version` BEFORE UPDATE ON `financial_ar`.`ar_import` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

DELIMITER ;

-- ---------------------------------------------------------------------------
-- 2. Reference data: which events of other modules become AR documents
--    key MODULE:EVENT_CODE -> INVOICE (new invoice, receivable = the rule's debit account, revenue = its credit account)
--                             ADD:<suffix>    (adds a line to the invoice of the reference without the suffix)
--                             SETTLE:<suffix> (paid in the source module - receipt, no GL from AR)
--                             CREDIT:<suffix> (cancelled in the source module - credit, no GL from AR)
-- ---------------------------------------------------------------------------
INSERT INTO reference_data.ref_domain (module_code, domain_code, name, description, system_managed, created_by, updated_by)
SELECT 'AR', 'AR_IMPORT_EVENT', 'AR import of module events',
       'MODULE:EVENT_CODE -> INVOICE | ADD:-suffix | SETTLE:-suffix | CREDIT:-suffix (Accounts Receivable > Import)', FALSE,
       'seed-script', 'seed-script'
WHERE NOT EXISTS (SELECT 1 FROM reference_data.ref_domain x WHERE x.domain_code = 'AR_IMPORT_EVENT');

INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, active, created_by, updated_by)
SELECT d.id, v.k, v.l, v.o, TRUE, 'seed-script', 'seed-script'
FROM reference_data.ref_domain d
JOIN (SELECT 'MEMBERSHIP:MEMBERSHIP_FEE' AS k, 'INVOICE' AS l, 10 AS o
      UNION ALL SELECT 'MEMBERSHIP:MEMBERSHIP_RECEIPT', 'SETTLE:-P', 20
      UNION ALL SELECT 'HORSE:HORSE_REGISTRATION_FEE', 'INVOICE', 30
      UNION ALL SELECT 'PARTICIPANT:LICENCE_FEE', 'INVOICE', 40
      UNION ALL SELECT 'RACING:RACE_ENTRY_FEE', 'INVOICE', 50
      UNION ALL SELECT 'HOSPITALITY:POS_MEMBER_CHARGE', 'INVOICE', 60
      UNION ALL SELECT 'HOSPITALITY:POS_MEMBER_TAX', 'ADD:-TAX', 70
      UNION ALL SELECT 'HOSPITALITY:EVENT_BOOKING', 'INVOICE', 80
      UNION ALL SELECT 'HOSPITALITY:EVENT_BOOKING_CANCEL', 'CREDIT:-C', 90) v
WHERE d.domain_code = 'AR_IMPORT_EVENT'
  AND NOT EXISTS (SELECT 1 FROM reference_data.ref_value y WHERE y.domain_id = d.id AND y.value_key = v.k);

-- ---------------------------------------------------------------------------
-- 3. GL accounts
-- ---------------------------------------------------------------------------
INSERT INTO financial_gl.gl_account (entity_id, account_code, name, account_type, parent_account_id, allow_posting, created_by, updated_by)
SELECT le.id, v.code, v.name, v.type, p.id, TRUE, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
JOIN (SELECT '4700' AS code, 'Interest income' AS name, 'REVENUE' AS type, '4000' AS parent
      UNION ALL SELECT '4800', 'Stabling & sundry income', 'REVENUE', '4000'
      UNION ALL SELECT '5610', 'Purchase price variance', 'EXPENSE', '5000'
      UNION ALL SELECT '5620', 'Bank charges', 'EXPENSE', '5000'
      UNION ALL SELECT '5650', 'Purchase tax (non-recoverable)', 'EXPENSE', '5000') v
JOIN financial_gl.gl_account p ON p.entity_id = le.id AND p.account_code = v.parent
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM financial_gl.gl_account x WHERE x.entity_id = le.id AND x.account_code = v.code);

-- ---------------------------------------------------------------------------
-- 4. Posting rules and event codes
-- ---------------------------------------------------------------------------
INSERT INTO financial_gl.posting_rule (entity_id, source_module, event_code, debit_account_id, credit_account_id, active, created_by, updated_by)
SELECT le.id, r.m, r.event_code, d.id, c.id, TRUE, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
JOIN (SELECT 'AP' AS m, 'AP_INVOICE_EXPENSE' AS event_code, '5500' AS dr, '2100' AS cr
      UNION ALL SELECT 'AP', 'AP_PRICE_VARIANCE',   '5610', '2100'
      UNION ALL SELECT 'AP', 'AP_INVOICE_TAX',      '5650', '2100'
      UNION ALL SELECT 'AP', 'AP_PAYMENT_REVERSAL', '1100', '2100'
      UNION ALL SELECT 'AR', 'AR_INVOICE_TAX',      '1210', '2500'
      UNION ALL SELECT 'AR', 'AR_RECEIPT_REVERSAL', '1210', '1100'
      UNION ALL SELECT 'TREASURY', 'BANK_CHARGE',   '5620', '1100'
      UNION ALL SELECT 'TREASURY', 'BANK_INTEREST', '1100', '4700') r
JOIN financial_gl.gl_account d ON d.entity_id = le.id AND d.account_code = r.dr
JOIN financial_gl.gl_account c ON c.entity_id = le.id AND c.account_code = r.cr
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM financial_gl.posting_rule p
                   WHERE p.entity_id = le.id AND p.source_module = r.m AND p.event_code = r.event_code);

INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, active, created_by, updated_by)
SELECT d.id, v.k, v.l, (SELECT COALESCE(MAX(x.sort_order), 0) FROM reference_data.ref_value x WHERE x.domain_id = d.id) + v.o,
       TRUE, 'seed-script', 'seed-script'
FROM reference_data.ref_domain d
JOIN (SELECT 'AP_INVOICE_EXPENSE' AS k, 'Supplier invoice - expense line' AS l, 1 AS o
      UNION ALL SELECT 'AP_PRICE_VARIANCE', 'Supplier invoice - price variance', 2
      UNION ALL SELECT 'AP_INVOICE_TAX', 'Supplier invoice - purchase tax', 3
      UNION ALL SELECT 'AP_PAYMENT_REVERSAL', 'Supplier payment reversed', 4
      UNION ALL SELECT 'AR_INVOICE_TAX', 'Customer invoice - sales tax', 5
      UNION ALL SELECT 'AR_RECEIPT_REVERSAL', 'Customer receipt reversed', 6
      UNION ALL SELECT 'BANK_CHARGE', 'Bank charge from the statement', 7
      UNION ALL SELECT 'BANK_INTEREST', 'Bank interest from the statement', 8) v
WHERE d.domain_code = 'ACCOUNTING_EVENT_CODE'
  AND NOT EXISTS (SELECT 1 FROM reference_data.ref_value y WHERE y.domain_id = d.id AND y.value_key = v.k);

-- ---------------------------------------------------------------------------
-- 5. Settings
-- ---------------------------------------------------------------------------
INSERT INTO reference_data.fee_schedule (entity_id, module_code, fee_code, description, currency, amount, created_by, updated_by)
SELECT le.id, f.m, f.c, f.d, 'USD', f.a, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
JOIN (SELECT 'AP' AS m, 'MATCH_TOLERANCE_PCT' AS c, 'Invoice may exceed the received value of a PO line by this percent' AS d, 2.00 AS a
      UNION ALL SELECT 'AR', 'TERMS_DAYS', 'Days until an AR invoice is due', 30.00
      UNION ALL SELECT 'TREASURY', 'MATCH_WINDOW_DAYS', 'Bank line and journal date may differ by this many days when matching', 5.00) f
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM reference_data.fee_schedule x
                   WHERE x.entity_id = le.id AND x.module_code = f.m AND x.fee_code = f.c);

-- ---------------------------------------------------------------------------
-- 6. Guard triggers
-- ---------------------------------------------------------------------------
DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_invoice_guard_ins`;
DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_invoice_guard_upd`;
DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_invoice_guard_del`;
DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_invoice_line_guard_ins`;
DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_invoice_line_guard_upd`;
DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_invoice_line_guard_del`;
DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_payment_guard_ins`;
DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_payment_guard_upd`;
DROP TRIGGER IF EXISTS `financial_ap`.`trg_ap_payment_guard_del`;
DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_invoice_guard_ins`;
DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_invoice_guard_upd`;
DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_invoice_guard_del`;
DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_invoice_line_guard_ins`;
DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_invoice_line_guard_upd`;
DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_invoice_line_guard_del`;
DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_receipt_guard_ins`;
DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_receipt_guard_upd`;
DROP TRIGGER IF EXISTS `financial_ar`.`trg_ar_receipt_guard_del`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_account_guard_ins`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_account_guard_upd`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_transaction_guard_ins`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_transaction_guard_upd`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_transaction_guard_del`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_reconciliation_guard_ins`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_reconciliation_guard_upd`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_reconciliation_guard_del`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_reconciliation_line_guard_ins`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_reconciliation_line_guard_upd`;
DROP TRIGGER IF EXISTS `treasury`.`trg_bank_reconciliation_line_guard_del`;

DELIMITER $$

-- ---- AP invoice --------------------------------------------------------------
CREATE TRIGGER `financial_ap`.`trg_ap_invoice_guard_ins` BEFORE INSERT ON `financial_ap`.`ap_invoice` FOR EACH ROW
BEGIN
  IF NEW.status <> 'DRAFT' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new supplier invoice must be DRAFT';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM `procurement`.`supplier` s WHERE s.id = NEW.supplier_id AND s.status = 'ACTIVE') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Supplier invoices can only be entered for an ACTIVE supplier';
  END IF;
  IF NEW.po_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM `procurement`.`purchase_order` o
                                           WHERE o.id = NEW.po_id AND o.supplier_id = NEW.supplier_id
                                             AND o.status IN ('SENT', 'PART_RECEIVED', 'RECEIVED')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The purchase order must be of this supplier and SENT, PART_RECEIVED or RECEIVED';
  END IF;
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_guard_upd` BEFORE UPDATE ON `financial_ap`.`ap_invoice` FOR EACH ROW
BEGIN
  DECLARE v_lines INT;
  DECLARE v_total DECIMAL(19,2);
  IF OLD.status <> 'DRAFT' AND (NEW.entity_id <> OLD.entity_id OR NEW.supplier_id <> OLD.supplier_id
       OR NOT (NEW.po_id <=> OLD.po_id) OR NEW.invoice_number <> OLD.invoice_number OR NEW.invoice_date <> OLD.invoice_date
       OR NEW.due_date <> OLD.due_date OR NEW.currency <> OLD.currency OR NEW.gross_amount <> OLD.gross_amount) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A supplier invoice can only be changed while it is DRAFT';
  END IF;
  IF NEW.status <> OLD.status AND NOT ((OLD.status = 'DRAFT' AND NEW.status IN ('APPROVED', 'VOID'))
       OR (OLD.status = 'APPROVED' AND NEW.status IN ('DRAFT', 'POSTED', 'VOID'))
       OR (OLD.status = 'POSTED' AND NEW.status IN ('PART_PAID', 'PAID'))
       OR (OLD.status = 'PART_PAID' AND NEW.status IN ('POSTED', 'PAID'))
       OR (OLD.status = 'PAID' AND NEW.status IN ('POSTED', 'PART_PAID'))) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Supplier invoices move DRAFT -> APPROVED -> POSTED -> PART_PAID -> PAID (VOID before posting)';
  END IF;
  IF NEW.status = 'APPROVED' AND OLD.status = 'DRAFT' THEN
    SELECT COUNT(*), COALESCE(SUM(l.amount + l.tax_amount), 0) INTO v_lines, v_total
      FROM `financial_ap`.`ap_invoice_line` l WHERE l.invoice_id = OLD.id;
    IF v_lines = 0 OR v_total <> NEW.gross_amount THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The invoice lines (amount + tax) must add up to the gross amount';
    END IF;
  END IF;
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_guard_del` BEFORE DELETE ON `financial_ap`.`ap_invoice` FOR EACH ROW
BEGIN
  IF OLD.status <> 'DRAFT' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only a DRAFT supplier invoice can be deleted - void it instead';
  END IF;
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_line_guard_ins` BEFORE INSERT ON `financial_ap`.`ap_invoice_line` FOR EACH ROW
BEGIN
  DECLARE v_status VARCHAR(20);
  DECLARE v_po BIGINT UNSIGNED;
  DECLARE v_entity BIGINT UNSIGNED;
  SELECT i.status, i.po_id, i.entity_id INTO v_status, v_po, v_entity FROM `financial_ap`.`ap_invoice` i WHERE i.id = NEW.invoice_id;
  IF v_status IS NULL OR v_status <> 'DRAFT' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Lines can only be added to a DRAFT supplier invoice';
  END IF;
  IF NEW.po_line_id IS NOT NULL AND (v_po IS NULL OR NOT EXISTS (SELECT 1 FROM `procurement`.`purchase_order_line` pl
                                                                 WHERE pl.id = NEW.po_line_id AND pl.po_id = v_po)) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The order line belongs to another purchase order';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM `financial_gl`.`gl_account` a WHERE a.id = NEW.expense_account_id AND a.entity_id = v_entity
                   AND a.allow_posting = TRUE AND a.active = TRUE) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The line account must be an active posting account of the invoice entity';
  END IF;
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_line_guard_upd` BEFORE UPDATE ON `financial_ap`.`ap_invoice_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `financial_ap`.`ap_invoice` i WHERE i.id = OLD.invoice_id AND i.status = 'DRAFT')
     OR NEW.invoice_id <> OLD.invoice_id OR NOT (NEW.po_line_id <=> OLD.po_line_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invoice lines can only be changed while the invoice is DRAFT';
  END IF;
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_line_guard_del` BEFORE DELETE ON `financial_ap`.`ap_invoice_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `financial_ap`.`ap_invoice` i WHERE i.id = OLD.invoice_id AND i.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invoice lines can only be removed while the invoice is DRAFT';
  END IF;
END$$

-- ---- AP payment --------------------------------------------------------------
CREATE TRIGGER `financial_ap`.`trg_ap_payment_guard_ins` BEFORE INSERT ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  DECLARE v_gross DECIMAL(18,2);
  DECLARE v_status VARCHAR(20);
  DECLARE v_paid DECIMAL(19,2);
  SELECT i.gross_amount, i.status INTO v_gross, v_status FROM `financial_ap`.`ap_invoice` i WHERE i.id = NEW.invoice_id;
  IF v_status IS NULL OR v_status NOT IN ('POSTED', 'PART_PAID') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only a POSTED or PART_PAID supplier invoice can be paid';
  END IF;
  IF NEW.status NOT IN ('PENDING', 'EXECUTED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new payment is PENDING or EXECUTED';
  END IF;
  SELECT COALESCE(SUM(p.amount), 0) INTO v_paid FROM `financial_ap`.`ap_payment` p
   WHERE p.invoice_id = NEW.invoice_id AND p.status <> 'REVERSED';
  IF v_paid + NEW.amount > v_gross THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Payments would exceed the invoice gross amount';
  END IF;
  IF NEW.bank_account_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM `treasury`.`bank_account` b
                                                     WHERE b.id = NEW.bank_account_id AND b.status = 'ACTIVE') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Payments go out of an ACTIVE bank account';
  END IF;
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_payment_guard_upd` BEFORE UPDATE ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  IF NEW.invoice_id <> OLD.invoice_id OR NEW.amount <> OLD.amount OR NEW.payment_reference <> OLD.payment_reference
     OR NOT (NEW.bank_account_id <=> OLD.bank_account_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invoice, amount, reference and bank account of a payment are fixed';
  END IF;
  IF NEW.status <> OLD.status AND NOT ((OLD.status = 'PENDING' AND NEW.status IN ('EXECUTED', 'REVERSED'))
       OR (OLD.status = 'EXECUTED' AND NEW.status = 'REVERSED')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Payments move PENDING -> EXECUTED -> REVERSED';
  END IF;
  IF OLD.status <> 'PENDING' AND NEW.paid_on <> OLD.paid_on THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The payment date is fixed once executed';
  END IF;
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_payment_guard_del` BEFORE DELETE ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Payments are never deleted - reverse them';
END$$

-- ---- AR invoice --------------------------------------------------------------
CREATE TRIGGER `financial_ar`.`trg_ar_invoice_guard_ins` BEFORE INSERT ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  IF NEW.status <> 'DRAFT' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new customer invoice must be DRAFT';
  END IF;
  IF NEW.receivable_account_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM `financial_gl`.`gl_account` a
       WHERE a.id = NEW.receivable_account_id AND a.entity_id = NEW.entity_id AND a.account_type = 'ASSET' AND a.allow_posting = TRUE) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The receivable account must be an ASSET posting account of the entity';
  END IF;
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_guard_upd` BEFORE UPDATE ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  DECLARE v_lines INT;
  DECLARE v_total DECIMAL(19,2);
  DECLARE v_received DECIMAL(19,2);
  IF NEW.invoice_number <> OLD.invoice_number OR NEW.entity_id <> OLD.entity_id OR NEW.source_module <> OLD.source_module
     OR NOT (NEW.source_reference <=> OLD.source_reference) OR NEW.accounted_by_source <> OLD.accounted_by_source THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Number, entity and source of a customer invoice cannot be changed';
  END IF;
  IF OLD.status <> 'DRAFT' AND (NEW.customer_party_id <> OLD.customer_party_id OR NEW.invoice_date <> OLD.invoice_date
       OR NEW.due_date <> OLD.due_date OR NEW.currency <> OLD.currency OR NOT (NEW.receivable_account_id <=> OLD.receivable_account_id)
       OR (NEW.gross_amount <> OLD.gross_amount AND OLD.accounted_by_source = FALSE)) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A customer invoice can only be changed while it is DRAFT';
  END IF;
  IF NEW.status <> OLD.status AND NOT ((OLD.status = 'DRAFT' AND NEW.status IN ('POSTED', 'VOID'))
       OR (OLD.status = 'POSTED' AND NEW.status IN ('PART_PAID', 'PAID'))
       OR (OLD.status = 'PART_PAID' AND NEW.status IN ('POSTED', 'PAID'))
       OR (OLD.status = 'PAID' AND NEW.status IN ('POSTED', 'PART_PAID'))) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Customer invoices move DRAFT -> POSTED -> PART_PAID -> PAID (VOID while DRAFT)';
  END IF;
  IF (NEW.status = 'POSTED' AND OLD.status = 'DRAFT') OR (OLD.status <> 'DRAFT' AND NEW.gross_amount <> OLD.gross_amount) THEN
    SELECT COUNT(*), COALESCE(SUM(l.amount + l.tax_amount), 0) INTO v_lines, v_total
      FROM `financial_ar`.`ar_invoice_line` l WHERE l.invoice_id = OLD.id;
    IF v_lines = 0 OR v_total <> NEW.gross_amount THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The invoice lines (amount + tax) must add up to the gross amount';
    END IF;
    SELECT COALESCE(SUM(r.amount), 0) INTO v_received FROM `financial_ar`.`ar_receipt` r
     WHERE r.invoice_id = OLD.id AND r.status <> 'REVERSED';
    IF v_received > NEW.gross_amount THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The gross amount cannot drop below what was received';
    END IF;
  END IF;
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_guard_del` BEFORE DELETE ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  IF OLD.status <> 'DRAFT' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only a DRAFT customer invoice can be deleted - void it instead';
  END IF;
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_line_guard_ins` BEFORE INSERT ON `financial_ar`.`ar_invoice_line` FOR EACH ROW
BEGIN
  DECLARE v_status VARCHAR(20);
  DECLARE v_by_source BOOLEAN;
  DECLARE v_entity BIGINT UNSIGNED;
  SELECT i.status, i.accounted_by_source, i.entity_id INTO v_status, v_by_source, v_entity
    FROM `financial_ar`.`ar_invoice` i WHERE i.id = NEW.invoice_id;
  IF v_status IS NULL OR NOT (v_status = 'DRAFT' OR (v_by_source AND v_status IN ('POSTED', 'PART_PAID', 'PAID'))) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Lines can only be added to a DRAFT customer invoice';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM `financial_gl`.`gl_account` a WHERE a.id = NEW.revenue_account_id AND a.entity_id = v_entity
                   AND a.allow_posting = TRUE AND a.active = TRUE) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The line account must be an active posting account of the invoice entity';
  END IF;
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_line_guard_upd` BEFORE UPDATE ON `financial_ar`.`ar_invoice_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `financial_ar`.`ar_invoice` i WHERE i.id = OLD.invoice_id AND i.status = 'DRAFT')
     OR NEW.invoice_id <> OLD.invoice_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invoice lines can only be changed while the invoice is DRAFT';
  END IF;
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_line_guard_del` BEFORE DELETE ON `financial_ar`.`ar_invoice_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `financial_ar`.`ar_invoice` i WHERE i.id = OLD.invoice_id AND i.status = 'DRAFT') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invoice lines can only be removed while the invoice is DRAFT';
  END IF;
END$$

-- ---- AR receipt --------------------------------------------------------------
CREATE TRIGGER `financial_ar`.`trg_ar_receipt_guard_ins` BEFORE INSERT ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  DECLARE v_gross DECIMAL(18,2);
  DECLARE v_status VARCHAR(20);
  DECLARE v_received DECIMAL(19,2);
  SELECT i.gross_amount, i.status INTO v_gross, v_status FROM `financial_ar`.`ar_invoice` i WHERE i.id = NEW.invoice_id;
  IF v_status IS NULL OR v_status NOT IN ('POSTED', 'PART_PAID') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Receipts can only be recorded against a POSTED or PART_PAID invoice';
  END IF;
  IF NEW.status NOT IN ('PENDING', 'CLEARED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new receipt is PENDING or CLEARED';
  END IF;
  SELECT COALESCE(SUM(r.amount), 0) INTO v_received FROM `financial_ar`.`ar_receipt` r
   WHERE r.invoice_id = NEW.invoice_id AND r.status <> 'REVERSED';
  IF v_received + NEW.amount > v_gross THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Receipts would exceed the invoice gross amount';
  END IF;
  IF NEW.bank_account_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM `treasury`.`bank_account` b
                                                     WHERE b.id = NEW.bank_account_id AND b.status = 'ACTIVE') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Receipts go into an ACTIVE bank account';
  END IF;
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_receipt_guard_upd` BEFORE UPDATE ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  IF NEW.invoice_id <> OLD.invoice_id OR NEW.amount <> OLD.amount OR NEW.receipt_reference <> OLD.receipt_reference
     OR NOT (NEW.bank_account_id <=> OLD.bank_account_id) OR NEW.accounted_by_source <> OLD.accounted_by_source THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invoice, amount, reference and bank account of a receipt are fixed';
  END IF;
  IF NEW.status <> OLD.status AND NOT ((OLD.status = 'PENDING' AND NEW.status IN ('CLEARED', 'REVERSED'))
       OR (OLD.status = 'CLEARED' AND NEW.status = 'REVERSED')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Receipts move PENDING -> CLEARED -> REVERSED';
  END IF;
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_receipt_guard_del` BEFORE DELETE ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Receipts are never deleted - reverse them';
END$$

-- ---- Treasury ----------------------------------------------------------------
CREATE TRIGGER `treasury`.`trg_bank_account_guard_ins` BEFORE INSERT ON `treasury`.`bank_account` FOR EACH ROW
BEGIN
  IF NEW.status NOT IN ('ACTIVE', 'CLOSED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Bank account status is ACTIVE or CLOSED';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM `financial_gl`.`gl_account` a WHERE a.id = NEW.gl_account_id AND a.entity_id = NEW.entity_id
                   AND a.account_type = 'ASSET' AND a.allow_posting = TRUE) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The bank GL account must be an ASSET posting account of the entity';
  END IF;
  IF EXISTS (SELECT 1 FROM `treasury`.`bank_account` b WHERE b.gl_account_id = NEW.gl_account_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Another bank account already uses this GL account';
  END IF;
END$$

CREATE TRIGGER `treasury`.`trg_bank_account_guard_upd` BEFORE UPDATE ON `treasury`.`bank_account` FOR EACH ROW
BEGIN
  IF NEW.status NOT IN ('ACTIVE', 'CLOSED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Bank account status is ACTIVE or CLOSED';
  END IF;
  IF NEW.entity_id <> OLD.entity_id OR NEW.currency <> OLD.currency OR NEW.gl_account_id <> OLD.gl_account_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Entity, currency and GL account of a bank account are fixed';
  END IF;
END$$

CREATE TRIGGER `treasury`.`trg_bank_transaction_guard_ins` BEFORE INSERT ON `treasury`.`bank_transaction` FOR EACH ROW
BEGIN
  IF NEW.status <> 'IMPORTED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new bank transaction must be IMPORTED';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM `treasury`.`bank_account` b WHERE b.id = NEW.bank_account_id AND b.status = 'ACTIVE') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Statement lines can only be imported into an ACTIVE bank account';
  END IF;
END$$

CREATE TRIGGER `treasury`.`trg_bank_transaction_guard_upd` BEFORE UPDATE ON `treasury`.`bank_transaction` FOR EACH ROW
BEGIN
  IF NEW.bank_account_id <> OLD.bank_account_id OR NEW.bank_reference <> OLD.bank_reference
     OR NEW.value_date <> OLD.value_date OR NEW.amount <> OLD.amount THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Account, reference, date and amount of a bank transaction are fixed';
  END IF;
  IF NEW.status <> OLD.status AND NOT ((OLD.status = 'IMPORTED' AND NEW.status = 'MATCHED')
       OR (OLD.status = 'MATCHED' AND NEW.status IN ('IMPORTED', 'RECONCILED'))) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Bank transactions move IMPORTED -> MATCHED -> RECONCILED';
  END IF;
END$$

CREATE TRIGGER `treasury`.`trg_bank_transaction_guard_del` BEFORE DELETE ON `treasury`.`bank_transaction` FOR EACH ROW
BEGIN
  IF OLD.status <> 'IMPORTED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only an unmatched (IMPORTED) bank transaction can be deleted';
  END IF;
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_guard_ins` BEFORE INSERT ON `treasury`.`bank_reconciliation` FOR EACH ROW
BEGIN
  IF NEW.status <> 'OPEN' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new reconciliation must be OPEN';
  END IF;
  IF EXISTS (SELECT 1 FROM `treasury`.`bank_reconciliation` r WHERE r.bank_account_id = NEW.bank_account_id AND r.status = 'OPEN') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The bank account already has an OPEN reconciliation';
  END IF;
  IF EXISTS (SELECT 1 FROM `treasury`.`bank_reconciliation` r WHERE r.bank_account_id = NEW.bank_account_id
               AND r.status = 'COMPLETED' AND r.statement_date >= NEW.statement_date) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The statement date must be after the last completed reconciliation';
  END IF;
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_guard_upd` BEFORE UPDATE ON `treasury`.`bank_reconciliation` FOR EACH ROW
BEGIN
  IF OLD.status = 'COMPLETED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A completed reconciliation cannot be changed';
  END IF;
  IF NEW.bank_account_id <> OLD.bank_account_id OR NEW.statement_date <> OLD.statement_date THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Bank account and statement date of a reconciliation are fixed';
  END IF;
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_guard_del` BEFORE DELETE ON `treasury`.`bank_reconciliation` FOR EACH ROW
BEGIN
  IF OLD.status <> 'OPEN' OR EXISTS (SELECT 1 FROM `treasury`.`bank_reconciliation_line` l WHERE l.reconciliation_id = OLD.id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only an OPEN reconciliation without matches can be deleted';
  END IF;
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_line_guard_ins` BEFORE INSERT ON `treasury`.`bank_reconciliation_line` FOR EACH ROW
BEGIN
  DECLARE v_account BIGINT UNSIGNED;
  DECLARE v_gl BIGINT UNSIGNED;
  SELECT r.bank_account_id, b.gl_account_id INTO v_account, v_gl
    FROM `treasury`.`bank_reconciliation` r JOIN `treasury`.`bank_account` b ON b.id = r.bank_account_id
   WHERE r.id = NEW.reconciliation_id AND r.status = 'OPEN';
  IF v_account IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Matches can only be added to an OPEN reconciliation';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM `treasury`.`bank_transaction` t WHERE t.id = NEW.bank_transaction_id AND t.bank_account_id = v_account) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The bank transaction belongs to another bank account';
  END IF;
  IF EXISTS (SELECT 1 FROM `treasury`.`bank_reconciliation_line` l WHERE l.bank_transaction_id = NEW.bank_transaction_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The bank transaction is already matched';
  END IF;
  IF NEW.journal_line_id IS NOT NULL THEN
    IF NOT EXISTS (SELECT 1 FROM `financial_gl`.`journal_line` jl JOIN `financial_gl`.`journal` j ON j.id = jl.journal_id
                    WHERE jl.id = NEW.journal_line_id AND jl.account_id = v_gl AND j.status IN ('POSTED', 'REVERSED')) THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The journal line must be a posted line on the bank GL account';
    END IF;
    IF EXISTS (SELECT 1 FROM `treasury`.`bank_reconciliation_line` l WHERE l.journal_line_id = NEW.journal_line_id) THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The journal line is already matched';
    END IF;
  END IF;
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_line_guard_upd` BEFORE UPDATE ON `treasury`.`bank_reconciliation_line` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Matches are not edited - remove and match again';
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_line_guard_del` BEFORE DELETE ON `treasury`.`bank_reconciliation_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `treasury`.`bank_reconciliation` r WHERE r.id = OLD.reconciliation_id AND r.status = 'OPEN') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Matches of a completed reconciliation cannot be removed';
  END IF;
END$$

DELIMITER ;

-- ---------------------------------------------------------------------------
-- 7. Demo data
-- ---------------------------------------------------------------------------
SET @entity = (SELECT id FROM enterprise_core.legal_entity WHERE code = 'RSTC');
SET @bank_gl = (SELECT id FROM financial_gl.gl_account WHERE entity_id = @entity AND account_code = '1100');

INSERT INTO treasury.bank_account (entity_id, bank_name, account_mask, currency, gl_account_id, status, created_by, updated_by)
SELECT @entity, 'Lakeside Commercial Bank - operating', '****4821', 'USD', @bank_gl, 'ACTIVE', 'seed-script', 'seed-script'
WHERE @entity IS NOT NULL AND @bank_gl IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM treasury.bank_account b WHERE b.gl_account_id = @bank_gl);
SET @bank = (SELECT id FROM treasury.bank_account WHERE gl_account_id = @bank_gl);

INSERT INTO treasury.bank_transaction (bank_account_id, bank_reference, value_date, amount, description, status, created_by, updated_by)
SELECT @bank, v.r, CURDATE() - INTERVAL 2 DAY, v.a, v.d, 'IMPORTED', 'seed-script', 'seed-script'
FROM (SELECT 'DEMO-FEE-001' AS r, -15.00 AS a, 'Monthly account maintenance fee' AS d
      UNION ALL SELECT 'DEMO-INT-001', 3.42, 'Credit interest') v
WHERE @bank IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM treasury.bank_transaction t WHERE t.bank_account_id = @bank AND t.bank_reference = v.r);

-- a DRAFT supplier invoice without a purchase order (linen hire from Lakeshore)
SET @lakeshore = (SELECT id FROM procurement.supplier WHERE supplier_code = 'LAKESHORE');
SET @stores_exp = (SELECT id FROM financial_gl.gl_account WHERE entity_id = @entity AND account_code = '5500');
INSERT INTO financial_ap.ap_invoice (entity_id, supplier_id, po_id, invoice_number, invoice_date, due_date, currency, gross_amount, status, created_by, updated_by)
SELECT @entity, @lakeshore, NULL, 'LB-88412', CURDATE(), CURDATE() + INTERVAL 14 DAY, 'USD', 450.00, 'DRAFT', 'seed-script', 'seed-script'
WHERE @lakeshore IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM financial_ap.ap_invoice i WHERE i.supplier_id = @lakeshore AND i.invoice_number = 'LB-88412');
SET @apinv = (SELECT id FROM financial_ap.ap_invoice WHERE supplier_id = @lakeshore AND invoice_number = 'LB-88412');
INSERT INTO financial_ap.ap_invoice_line (invoice_id, line_no, po_line_id, expense_account_id, description, amount, tax_amount, created_by, updated_by)
SELECT @apinv, 1, NULL, @stores_exp, 'Linen and glassware hire - raceday hospitality', 450.00, 0.00, 'seed-script', 'seed-script'
WHERE @apinv IS NOT NULL
  AND EXISTS (SELECT 1 FROM financial_ap.ap_invoice i WHERE i.id = @apinv AND i.status = 'DRAFT')
  AND NOT EXISTS (SELECT 1 FROM financial_ap.ap_invoice_line l WHERE l.invoice_id = @apinv);

-- a DRAFT customer invoice: stabling for Blue Ridge Bloodstock
SET @blueridge = (SELECT id FROM enterprise_core.party WHERE external_ref = 'OWN-0001');
SET @sundry = (SELECT id FROM financial_gl.gl_account WHERE entity_id = @entity AND account_code = '4800');
SET @ar_gl = (SELECT id FROM financial_gl.gl_account WHERE entity_id = @entity AND account_code = '1210');
SET @arno = CONCAT('ARI-', YEAR(CURDATE()), '-000001');
INSERT INTO financial_ar.ar_invoice (entity_id, customer_party_id, invoice_number, invoice_date, due_date, currency, gross_amount,
                                     source_module, source_reference, receivable_account_id, accounted_by_source, status, created_by, updated_by)
SELECT @entity, @blueridge, @arno, CURDATE(), CURDATE() + INTERVAL 30 DAY, 'USD', 1350.00, 'AR', NULL, @ar_gl, FALSE, 'DRAFT',
       'seed-script', 'seed-script'
WHERE @blueridge IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM financial_ar.ar_invoice i WHERE i.entity_id = @entity AND i.invoice_number = @arno);
SET @arinv = (SELECT id FROM financial_ar.ar_invoice WHERE entity_id = @entity AND invoice_number = @arno);
INSERT INTO financial_ar.ar_invoice_line (invoice_id, line_no, revenue_account_id, description, amount, tax_amount, created_by, updated_by)
SELECT @arinv, v.n, @sundry, v.d, v.a, 0.00, 'seed-script', 'seed-script'
FROM (SELECT 1 AS n, 'Stabling - 4 horses, 30 days' AS d, 1200.00 AS a
      UNION ALL SELECT 2, 'Farrier call-out', 150.00) v
WHERE @arinv IS NOT NULL
  AND EXISTS (SELECT 1 FROM financial_ar.ar_invoice i WHERE i.id = @arinv AND i.status = 'DRAFT')
  AND NOT EXISTS (SELECT 1 FROM financial_ar.ar_invoice_line l WHERE l.invoice_id = @arinv AND l.line_no = v.n);

INSERT INTO integration.document_sequence (entity_id, sequence_code, next_value, created_by, updated_by)
SELECT @entity, CONCAT('ARI-', YEAR(CURDATE())), 2, 'seed-script', 'seed-script'
WHERE @entity IS NOT NULL
ON DUPLICATE KEY UPDATE next_value = GREATEST(next_value, 2);

DROP PROCEDURE IF EXISTS integration.tc8_exec;
DROP PROCEDURE IF EXISTS integration.tc8_add_column;
DROP PROCEDURE IF EXISTS integration.tc8_add_constraint;

SELECT 'Stage 8 applied' AS result,
       (SELECT COUNT(*) FROM treasury.bank_account) AS bank_accounts,
       (SELECT COUNT(*) FROM financial_ap.ap_invoice) AS ap_invoices,
       (SELECT COUNT(*) FROM financial_ar.ar_invoice) AS ar_invoices,
       (SELECT COUNT(*) FROM financial_gl.posting_rule WHERE source_module IN ('AP', 'AR', 'TREASURY')) AS stage8_rules,
       (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'integration'
           AND table_name = 'accounting_event_outbox' AND column_name LIKE '%account_code') AS override_columns;
