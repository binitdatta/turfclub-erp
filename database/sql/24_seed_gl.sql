-- Turf Club ERP / Stage 2 seed - chart of accounts, fiscal periods 2026-2027, posting rules.
-- Apply AFTER 23. Entity RSTC from 22_seed_reference_data.sql.
SET NAMES utf8mb4;
SET @app_actor = 'seed-script';
SET @request_id = 'seed-24';
SET @e = (SELECT id FROM enterprise_core.legal_entity WHERE code = 'RSTC');

-- ---------------------------------------------------------------------------
-- Chart of accounts: header accounts (allow_posting = FALSE) and posting accounts
-- ---------------------------------------------------------------------------
INSERT INTO financial_gl.gl_account (entity_id, account_code, name, account_type, allow_posting, created_by, updated_by) VALUES
 (@e,'1000','Assets','ASSET',FALSE,'seed-script','seed-script'),
 (@e,'2000','Liabilities','LIABILITY',FALSE,'seed-script','seed-script'),
 (@e,'3000','Equity','EQUITY',FALSE,'seed-script','seed-script'),
 (@e,'4000','Revenue','REVENUE',FALSE,'seed-script','seed-script'),
 (@e,'5000','Expenses','EXPENSE',FALSE,'seed-script','seed-script');

INSERT INTO financial_gl.gl_account (entity_id, account_code, name, account_type, parent_account_id, allow_posting, created_by, updated_by)
SELECT @e, v.code, v.name, v.type, p.id, TRUE, 'seed-script', 'seed-script'
FROM (
  SELECT '1100' code,'Cash at bank - operating' name,'ASSET' type,'1000' parent UNION ALL
  SELECT '1110','Cash on hand - tote & outlets','ASSET','1000' UNION ALL
  SELECT '1200','Accounts receivable - members','ASSET','1000' UNION ALL
  SELECT '1210','Accounts receivable - other','ASSET','1000' UNION ALL
  SELECT '1300','Inventory - feed & bedding','ASSET','1000' UNION ALL
  SELECT '1310','Inventory - food & beverage','ASSET','1000' UNION ALL
  SELECT '1320','Inventory - stores & supplies','ASSET','1000' UNION ALL
  SELECT '1400','Prepaid expenses','ASSET','1000' UNION ALL
  SELECT '2100','Accounts payable - trade','LIABILITY','2000' UNION ALL
  SELECT '2110','Goods received not invoiced','LIABILITY','2000' UNION ALL
  SELECT '2200','Wagering - dividends payable','LIABILITY','2000' UNION ALL
  SELECT '2210','Wagering - pool liability','LIABILITY','2000' UNION ALL
  SELECT '2300','Prize money payable','LIABILITY','2000' UNION ALL
  SELECT '2400','Withholding tax payable','LIABILITY','2000' UNION ALL
  SELECT '2500','Sales tax payable','LIABILITY','2000' UNION ALL
  SELECT '2600','Deferred membership revenue','LIABILITY','2000' UNION ALL
  SELECT '3100','Retained earnings','EQUITY','3000' UNION ALL
  SELECT '3200','Opening balance equity','EQUITY','3000' UNION ALL
  SELECT '4100','Wagering takeout revenue','REVENUE','4000' UNION ALL
  SELECT '4200','Membership fees','REVENUE','4000' UNION ALL
  SELECT '4300','Food & beverage sales','REVENUE','4000' UNION ALL
  SELECT '4400','Events & hospitality revenue','REVENUE','4000' UNION ALL
  SELECT '4500','Race entry & registration fees','REVENUE','4000' UNION ALL
  SELECT '4600','Licence fees','REVENUE','4000' UNION ALL
  SELECT '5100','Purse & prize money expense','EXPENSE','5000' UNION ALL
  SELECT '5200','Cost of food & beverage sold','EXPENSE','5000' UNION ALL
  SELECT '5300','Feed & bedding expense','EXPENSE','5000' UNION ALL
  SELECT '5400','Jockey fees','EXPENSE','5000' UNION ALL
  SELECT '5500','Stores & maintenance expense','EXPENSE','5000' UNION ALL
  SELECT '5600','Inventory adjustments','EXPENSE','5000'
) v JOIN financial_gl.gl_account p ON p.entity_id = @e AND p.account_code = v.parent;

-- ---------------------------------------------------------------------------
-- Fiscal periods: monthly, 2026-01 .. 2027-12, all OPEN
-- ---------------------------------------------------------------------------
INSERT INTO financial_gl.fiscal_period (entity_id, period_code, start_date, end_date, status, created_by, updated_by)
WITH RECURSIVE m(d) AS (SELECT DATE('2026-01-01') UNION ALL SELECT d + INTERVAL 1 MONTH FROM m WHERE d < '2027-12-01')
SELECT @e, DATE_FORMAT(d, '%Y-%m'), d, LAST_DAY(d), 'OPEN', 'seed-script', 'seed-script' FROM m;

-- ---------------------------------------------------------------------------
-- Posting rules: (source module, event code) -> debit / credit account
-- ---------------------------------------------------------------------------
INSERT INTO financial_gl.posting_rule (entity_id, source_module, event_code, debit_account_id, credit_account_id, created_by, updated_by)
SELECT @e, r.module, r.event_code, d.id, c.id, 'seed-script', 'seed-script'
FROM (
  SELECT 'CORE' module,'SMOKE_TEST' event_code,'1100' dr,'3200' cr UNION ALL
  SELECT 'HORSE','HORSE_REGISTRATION_FEE','1210','4500' UNION ALL
  SELECT 'PARTICIPANT','LICENCE_FEE','1210','4600' UNION ALL
  SELECT 'PARTICIPANT','JOCKEY_CONTRACT_FEE','5400','2100' UNION ALL
  SELECT 'RACING','RACE_ENTRY_FEE','1210','4500' UNION ALL
  SELECT 'WAGERING','WAGER_HANDLE','1110','2210' UNION ALL
  SELECT 'WAGERING','TAKEOUT_REVENUE','2210','4100' UNION ALL
  SELECT 'WAGERING','TICKET_PAYOUT','2200','1110' UNION ALL
  SELECT 'PRIZE','PRIZE_AWARD','5100','2300' UNION ALL
  SELECT 'PRIZE','TAX_WITHHELD','2300','2400' UNION ALL
  SELECT 'MEMBERSHIP','MEMBERSHIP_FEE','1200','4200' UNION ALL
  SELECT 'HOSPITALITY','POS_SALE','1110','4300' UNION ALL
  SELECT 'HOSPITALITY','EVENT_BOOKING','1200','4400' UNION ALL
  SELECT 'INVENTORY','STOCK_ISSUE','5300','1300' UNION ALL
  SELECT 'INVENTORY','STOCK_ADJUSTMENT','5600','1300' UNION ALL
  SELECT 'PROCUREMENT','GOODS_RECEIVED','1300','2110' UNION ALL
  SELECT 'AP','AP_INVOICE_POSTED','2110','2100' UNION ALL
  SELECT 'AP','AP_PAYMENT','2100','1100' UNION ALL
  SELECT 'AR','AR_INVOICE_POSTED','1210','4400' UNION ALL
  SELECT 'AR','AR_RECEIPT','1100','1210'
) r
JOIN financial_gl.gl_account d ON d.entity_id = @e AND d.account_code = r.dr
JOIN financial_gl.gl_account c ON c.entity_id = @e AND c.account_code = r.cr;

-- ---------------------------------------------------------------------------
-- GL reference domain: known accounting event codes (datalist on the posting-rule form)
-- ---------------------------------------------------------------------------
INSERT INTO reference_data.ref_domain (module_code, domain_code, name, description, system_managed, created_by, updated_by)
VALUES ('GL','ACCOUNTING_EVENT_CODE','Accounting Event Code','Event codes modules send to the GL (posting_rule.event_code)',FALSE,'seed-script','seed-script');

INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, created_by, updated_by)
SELECT d.id, r.event_code, CONCAT(r.module, ' - ', REPLACE(r.event_code, '_', ' ')),
       ROW_NUMBER() OVER (ORDER BY r.module, r.event_code) * 10, 'seed-script', 'seed-script'
FROM (SELECT DISTINCT source_module module, event_code FROM financial_gl.posting_rule) r
JOIN reference_data.ref_domain d ON d.domain_code = 'ACCOUNTING_EVENT_CODE';
