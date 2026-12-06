-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 10 demo staging for the AI Workforce (run by scripts/reset-workforce-demo.sh)
--
-- Puts fresh, realistic work in front of the six AI employees - with every date relative to today - and retires what
-- the previous demo left behind, so the same demo can be given again and again. Every row it creates has
-- created_by = 'workforce-demo'; it never deletes real data. Each run is one numbered "batch" (DEMO BATCH n).
--
--   Nova  (steward's aide)   a race meeting tomorrow (or the day after) with three declared runners:
--                            Northern Star under a vet withdrawal, Midnight Rose ridden by Declan O'Rourke whose
--                            jockey licence lapsed 12 days ago, Thunder Road clean
--   Lena  (licensing)        Declan's lapsed licence (he is engaged tomorrow -> urgent notice) and Hannah Whitfield's
--                            trainer licence ending in 25 days (routine reminder)
--   Ava   (AP clerk)         purchase order PO-WFD-n from Prairie Feed, fully received, and three DRAFT invoices:
--                            $860 clean (auto-approve), $4,200 clean (above the limit -> AP manager), $512 against
--                            $430 received (match fails -> query to the supplier)
--   Theo  (reconciler)       an OPEN reconciliation on the club-receipts bank account with four statement lines:
--                            a card settlement with one GL candidate, a cheque with two candidates, a bank fee with
--                            none, an unidentified transfer with none
--   Iris  (membership)       Charlotte Ainsworth's membership expiring in 21 days (reminder) and Daniel Okoro's
--                            renewal invoiced 46 days ago and still unpaid in AR (suspension -> membership manager)
--   Felix (events)           a Members' Gala Dinner in 2 days, 104 of 120 booked (team briefing) and Jazz on the Lawn
--                            in 9 days, 40 of 200 booked (member promotion -> hospitality manager)
--   Rex / Cleo               requisitions Rex raised that are still SUBMITTED are rejected; the ones a buyer APPROVED
--                            are closed (orders raised from them with nothing received yet are cancelled); accounts
--                            Cleo put on hold are lifted - so both can work again
--
-- Amounts in the bank scenario change by a few cents with every batch, so GL lines of earlier batches (posted
-- journals are never deleted) can never be candidates for the new statement lines.
-- Re-runnable: run it as often as you like. Needs fiscal periods for the dates used (seeded to 2027-12).
-- =============================================================================
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `workforce` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

DROP PROCEDURE IF EXISTS `workforce`.`stage_workforce_demo`;
DELIMITER $$
CREATE PROCEDURE `workforce`.`stage_workforce_demo`()
BEGIN
  DECLARE v_who VARCHAR(40) DEFAULT 'workforce-demo';
  DECLARE v_batch INT;
  DECLARE v_tag VARCHAR(10);
  DECLARE v_cents DECIMAL(4,2);
  DECLARE v_day DATE;
  DECLARE v_entity BIGINT UNSIGNED;
  DECLARE v_venue BIGINT UNSIGNED;
  DECLARE v_meeting BIGINT UNSIGNED;
  DECLARE v_race BIGINT UNSIGNED;
  DECLARE v_h1, v_h2, v_h3 BIGINT UNSIGNED;
  DECLARE v_sofia, v_declan, v_marco, v_hannah, v_vet BIGINT UNSIGNED;
  DECLARE v_lic BIGINT UNSIGNED;
  DECLARE v_supplier BIGINT UNSIGNED;
  DECLARE v_po BIGINT UNSIGNED;
  DECLARE v_pl1, v_pl2, v_pl3 BIGINT UNSIGNED;
  DECLARE v_oats, v_hay BIGINT UNSIGNED;
  DECLARE v_feed_exp BIGINT UNSIGNED;
  DECLARE v_inv BIGINT UNSIGNED;
  DECLARE v_inv_no INT;
  DECLARE v_assets, v_gl_bank, v_gl_fnb, v_gl_ap, v_gl_prize, v_gl_ar, v_gl_fees BIGINT UNSIGNED;
  DECLARE v_bank BIGINT UNSIGNED;
  DECLARE v_rec BIGINT UNSIGNED;
  DECLARE v_stmt DATE;
  DECLARE v_opening DECIMAL(19,2);
  DECLARE v_card, v_cheque, v_fee, v_transfer DECIMAL(18,2);
  DECLARE v_cheque_no INT;
  DECLARE v_journal BIGINT UNSIGNED;
  DECLARE v_period BIGINT UNSIGNED;
  DECLARE v_jdate DATE;
  DECLARE v_full, v_social BIGINT UNSIGNED;
  DECLARE v_social_fee DECIMAL(18,2);
  DECLARE v_party BIGINT UNSIGNED;
  DECLARE v_member BIGINT UNSIGNED;
  DECLARE v_renewal BIGINT UNSIGNED;
  DECLARE v_ar BIGINT UNSIGNED;
  DECLARE v_pavilion, v_bar BIGINT UNSIGNED;
  DECLARE v_event BIGINT UNSIGNED;
  DECLARE v_evelyn_member, v_oliver_member BIGINT UNSIGNED;
  DECLARE v_msg VARCHAR(255);

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    ROLLBACK;
    RESIGNAL;
  END;

  START TRANSACTION;
  SET @app_actor = v_who;                                           -- the audit and version triggers record this as the actor

  -- ------------------------------------------------------------------ batch number, reference data
  SELECT COUNT(*) + 1 INTO v_batch FROM `procurement`.`purchase_order` WHERE created_by = v_who;
  SET v_tag = LPAD(v_batch, 3, '0');
  SET v_cents = ((v_batch * 37) MOD 89 + 11) / 100;                -- 0.11 .. 0.99, different for every batch

  SELECT id INTO v_entity FROM `enterprise_core`.`legal_entity` ORDER BY id LIMIT 1;
  SELECT id INTO v_venue FROM `enterprise_core`.`venue` WHERE code = 'MAIN';
  SELECT id INTO v_h1 FROM `horse_registry`.`horse` WHERE registered_name = 'Northern Star' ORDER BY id LIMIT 1;
  SELECT id INTO v_h2 FROM `horse_registry`.`horse` WHERE registered_name = 'Midnight Rose' ORDER BY id LIMIT 1;
  SELECT id INTO v_h3 FROM `horse_registry`.`horse` WHERE registered_name = 'Thunder Road' ORDER BY id LIMIT 1;
  SELECT id INTO v_sofia FROM `enterprise_core`.`party` WHERE external_ref = 'JKY-0001';
  SELECT id INTO v_declan FROM `enterprise_core`.`party` WHERE external_ref = 'JKY-0002';
  SELECT id INTO v_marco FROM `enterprise_core`.`party` WHERE external_ref = 'JKY-0003';
  SELECT id INTO v_hannah FROM `enterprise_core`.`party` WHERE external_ref = 'TRN-0001';
  SELECT id INTO v_vet FROM `enterprise_core`.`party` WHERE external_ref = 'VET-0001';
  SELECT id INTO v_supplier FROM `procurement`.`supplier` WHERE supplier_code = 'PRAIRIE';
  SELECT id INTO v_oats FROM `inventory`.`inventory_item` WHERE sku = 'FEED-OATS-25';
  SELECT id INTO v_hay FROM `inventory`.`inventory_item` WHERE sku = 'FEED-HAY';
  SELECT id INTO v_assets FROM `financial_gl`.`gl_account` WHERE entity_id = v_entity AND account_code = '1000';
  SELECT id INTO v_feed_exp FROM `financial_gl`.`gl_account` WHERE entity_id = v_entity AND account_code = '5300';
  SELECT id INTO v_gl_fnb FROM `financial_gl`.`gl_account` WHERE entity_id = v_entity AND account_code = '4300';
  SELECT id INTO v_gl_ap FROM `financial_gl`.`gl_account` WHERE entity_id = v_entity AND account_code = '2100';
  SELECT id INTO v_gl_prize FROM `financial_gl`.`gl_account` WHERE entity_id = v_entity AND account_code = '2300';
  SELECT id INTO v_gl_ar FROM `financial_gl`.`gl_account` WHERE entity_id = v_entity AND account_code = '1200';
  SELECT id INTO v_gl_fees FROM `financial_gl`.`gl_account` WHERE entity_id = v_entity AND account_code = '4200';
  SELECT id, annual_fee INTO v_social, v_social_fee FROM `membership`.`membership_plan` WHERE code = 'SOCIAL';
  SELECT id INTO v_full FROM `membership`.`membership_plan` WHERE code = 'FULL';
  SELECT id INTO v_pavilion FROM `hospitality`.`outlet` WHERE code = 'PAVILION';
  SELECT id INTO v_bar FROM `hospitality`.`outlet` WHERE code = 'BAR';
  IF v_entity IS NULL OR v_venue IS NULL OR v_h1 IS NULL OR v_h2 IS NULL OR v_h3 IS NULL OR v_sofia IS NULL OR v_declan IS NULL
     OR v_marco IS NULL OR v_hannah IS NULL OR v_supplier IS NULL OR v_oats IS NULL OR v_hay IS NULL OR v_feed_exp IS NULL
     OR v_gl_fnb IS NULL OR v_gl_ap IS NULL OR v_gl_prize IS NULL OR v_gl_ar IS NULL OR v_gl_fees IS NULL OR v_social IS NULL
     OR v_full IS NULL OR v_pavilion IS NULL OR v_bar IS NULL OR v_assets IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Demo staging: the seed data (database/sql 01-31) is incomplete - a horse, party, supplier, item, GL account, plan or outlet is missing';
  END IF;

  -- ================================================================== Rex and Cleo: let them work again
  UPDATE `procurement`.`purchase_requisition` SET status = 'REJECTED', updated_by = v_who
   WHERE created_by = 'service-account-ai-replenisher' AND status = 'SUBMITTED';
  -- a requisition of Rex a buyer APPROVED in an earlier demo still covers its items: orders raised from it that have
  -- no goods received yet are cancelled, then the requisition is closed - so Rex sees those items as uncovered again
  UPDATE `procurement`.`purchase_order` SET status = 'CANCELLED', updated_by = v_who
   WHERE status IN ('DRAFT', 'APPROVED', 'SENT')
     AND requisition_id IN (SELECT id FROM (SELECT id FROM `procurement`.`purchase_requisition`
                                            WHERE created_by = 'service-account-ai-replenisher') AS rex)
     AND NOT EXISTS (SELECT 1 FROM `procurement`.`goods_receipt` g WHERE g.po_id = `purchase_order`.id AND g.status = 'POSTED');
  UPDATE `procurement`.`purchase_requisition` SET status = 'CLOSED', updated_by = v_who
   WHERE created_by = 'service-account-ai-replenisher' AND status = 'APPROVED';
  UPDATE `enterprise_core`.`party` SET status = 'ACTIVE', updated_by = v_who
   WHERE status = 'BLOCKED' AND updated_by = 'service-account-ai-collections';

  -- ================================================================== Nova and Lena: racing
  -- retire the previous demo meeting(s) and their vet withdrawals
  UPDATE `racing_operations`.`race` r JOIN `racing_operations`.`race_meeting` m ON m.id = r.meeting_id
     SET r.status = 'CANCELLED', r.updated_by = v_who
   WHERE m.created_by = v_who AND r.status <> 'CANCELLED';
  UPDATE `racing_operations`.`race_meeting` SET status = 'CANCELLED', updated_by = v_who
   WHERE created_by = v_who AND status <> 'CANCELLED';
  UPDATE `horse_registry`.`horse_medical_record` SET withdrawal_until = NULL, updated_by = v_who
   WHERE created_by = v_who AND withdrawal_until IS NOT NULL;

  -- race day: tomorrow, or the day after when another meeting is already on (Nova looks 2 days ahead)
  IF NOT EXISTS (SELECT 1 FROM `racing_operations`.`race_meeting` WHERE meeting_date = CURDATE() + INTERVAL 1 DAY AND status <> 'CANCELLED') THEN
    SET v_day = CURDATE() + INTERVAL 1 DAY;
  ELSEIF NOT EXISTS (SELECT 1 FROM `racing_operations`.`race_meeting` WHERE meeting_date = CURDATE() + INTERVAL 2 DAY AND status <> 'CANCELLED') THEN
    SET v_day = CURDATE() + INTERVAL 2 DAY;
  ELSE
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Demo staging: race meetings are already on tomorrow and the day after - run the reset again tomorrow';
  END IF;

  INSERT INTO `racing_operations`.`race_meeting` (created_by, updated_by, venue_id, meeting_code, meeting_date, status)
  VALUES (v_who, v_who, v_venue, CONCAT('MAIN-', DATE_FORMAT(v_day, '%Y%m%d'), '-D', v_tag), v_day, 'OPEN');
  SET v_meeting = LAST_INSERT_ID();
  INSERT INTO `racing_operations`.`race` (created_by, updated_by, meeting_id, race_no, race_name, scheduled_start, distance_m, surface,
                                          purse_amount, status)
  VALUES (v_who, v_who, v_meeting, 1, 'Lakeshore Handicap', TIMESTAMP(v_day, '15:00:00'), 1400, 'TURF', 30000.00, 'SCHEDULED');
  SET v_race = LAST_INSERT_ID();
  INSERT INTO `racing_operations`.`race_entry` (created_by, updated_by, race_id, horse_id, jockey_party_id, trainer_party_id,
                                                saddlecloth_no, draw_no, carried_weight_kg, status)
  VALUES (v_who, v_who, v_race, v_h1, v_sofia, v_hannah, 1, 3, 57.50, 'DECLARED'),
         (v_who, v_who, v_race, v_h2, v_declan, v_hannah, 2, 1, 55.00, 'DECLARED'),
         (v_who, v_who, v_race, v_h3, v_marco, v_hannah, 3, 2, 56.50, 'DECLARED');

  -- Northern Star: a vet withdrawal that runs past race day
  INSERT INTO `horse_registry`.`horse_medical_record` (created_by, updated_by, horse_id, veterinarian_party_id, recorded_on, record_type,
                                                       notes, withdrawal_until)
  VALUES (v_who, v_who, v_h1, v_vet, CURDATE(), 'TREATMENT',
          'Phenylbutazone course after a minor tendon strain - not to race until the withdrawal period ends.',
          TIMESTAMP(v_day + INTERVAL 5 DAY, '00:00:00'));

  -- licences: exactly one ACTIVE licence per demo person, with demo dates
  UPDATE `racing_participants`.`participant_license` l
    JOIN (SELECT party_id, license_type, MIN(id) keep_id FROM `racing_participants`.`participant_license`
           WHERE (party_id, license_type) IN ((v_sofia, 'JOCKEY'), (v_declan, 'JOCKEY'), (v_marco, 'JOCKEY'), (v_hannah, 'TRAINER'))
           GROUP BY party_id, license_type) k ON k.party_id = l.party_id AND k.license_type = l.license_type
     SET l.status = 'EXPIRED', l.updated_by = v_who
   WHERE l.id <> k.keep_id AND l.status = 'ACTIVE';
  SELECT MIN(id) INTO v_lic FROM `racing_participants`.`participant_license` WHERE party_id = v_declan AND license_type = 'JOCKEY';
  UPDATE `racing_participants`.`participant_license` SET valid_from = CURDATE() - INTERVAL 377 DAY, valid_to = CURDATE() - INTERVAL 12 DAY,
         status = 'ACTIVE', updated_by = v_who WHERE id = v_lic;
  SELECT MIN(id) INTO v_lic FROM `racing_participants`.`participant_license` WHERE party_id = v_hannah AND license_type = 'TRAINER';
  UPDATE `racing_participants`.`participant_license` SET valid_from = CURDATE() - INTERVAL 340 DAY, valid_to = CURDATE() + INTERVAL 25 DAY,
         status = 'ACTIVE', updated_by = v_who WHERE id = v_lic;
  UPDATE `racing_participants`.`participant_license`
     SET valid_from = LEAST(valid_from, CURDATE() - INTERVAL 30 DAY), valid_to = GREATEST(valid_to, CURDATE() + INTERVAL 200 DAY),
         status = 'ACTIVE', updated_by = v_who
   WHERE id IN (SELECT keep_id FROM (SELECT MIN(id) keep_id FROM `racing_participants`.`participant_license`
                                      WHERE (party_id, license_type) IN ((v_sofia, 'JOCKEY'), (v_marco, 'JOCKEY'))
                                      GROUP BY party_id, license_type) x);

  -- ================================================================== Ava: accounts payable
  UPDATE `financial_ap`.`ap_invoice` SET status = 'VOID', updated_by = v_who
   WHERE created_by = v_who AND status IN ('DRAFT', 'APPROVED');

  INSERT INTO `procurement`.`purchase_order` (created_by, updated_by, entity_id, supplier_id, po_number, ordered_on, currency, status)
  VALUES (v_who, v_who, v_entity, v_supplier, CONCAT('PO-WFD-', v_tag), CURDATE() - INTERVAL 12 DAY, 'USD', 'DRAFT');
  SET v_po = LAST_INSERT_ID();
  INSERT INTO `procurement`.`purchase_order_line` (created_by, updated_by, po_id, line_no, item_id, ordered_qty, unit_price, received_qty)
  VALUES (v_who, v_who, v_po, 1, v_oats, 40, 21.5000, 0);
  SET v_pl1 = LAST_INSERT_ID();
  INSERT INTO `procurement`.`purchase_order_line` (created_by, updated_by, po_id, line_no, item_id, ordered_qty, unit_price, received_qty)
  VALUES (v_who, v_who, v_po, 2, v_hay, 400, 10.5000, 0);
  SET v_pl2 = LAST_INSERT_ID();
  INSERT INTO `procurement`.`purchase_order_line` (created_by, updated_by, po_id, line_no, item_id, ordered_qty, unit_price, received_qty)
  VALUES (v_who, v_who, v_po, 3, v_oats, 24, 21.5000, 0);
  SET v_pl3 = LAST_INSERT_ID();
  UPDATE `procurement`.`purchase_order` SET status = 'APPROVED', updated_by = v_who WHERE id = v_po;
  UPDATE `procurement`.`purchase_order` SET status = 'SENT', updated_by = v_who WHERE id = v_po;
  UPDATE `procurement`.`purchase_order_line` SET received_qty = 40, updated_by = v_who WHERE id = v_pl1;
  UPDATE `procurement`.`purchase_order_line` SET received_qty = 400, updated_by = v_who WHERE id = v_pl2;
  UPDATE `procurement`.`purchase_order_line` SET received_qty = 20, updated_by = v_who WHERE id = v_pl3;
  UPDATE `procurement`.`purchase_order` SET status = 'PART_RECEIVED', updated_by = v_who WHERE id = v_po;

  SET v_inv_no = 5000 + v_batch * 3;
  INSERT INTO `financial_ap`.`ap_invoice` (created_by, updated_by, entity_id, supplier_id, po_id, invoice_number, invoice_date, due_date,
                                           currency, gross_amount, status)
  VALUES (v_who, v_who, v_entity, v_supplier, v_po, CONCAT('PF-', v_inv_no), CURDATE() - INTERVAL 3 DAY, CURDATE() + INTERVAL 27 DAY,
          'USD', 860.00, 'DRAFT');
  SET v_inv = LAST_INSERT_ID();
  INSERT INTO `financial_ap`.`ap_invoice_line` (created_by, updated_by, invoice_id, line_no, po_line_id, expense_account_id, description,
                                                amount, tax_amount)
  VALUES (v_who, v_who, v_inv, 1, v_pl1, v_feed_exp, 'Rolled oats 25 kg - 40 bags', 860.00, 0.00);

  INSERT INTO `financial_ap`.`ap_invoice` (created_by, updated_by, entity_id, supplier_id, po_id, invoice_number, invoice_date, due_date,
                                           currency, gross_amount, status)
  VALUES (v_who, v_who, v_entity, v_supplier, v_po, CONCAT('PF-', v_inv_no + 1), CURDATE() - INTERVAL 2 DAY, CURDATE() + INTERVAL 28 DAY,
          'USD', 4200.00, 'DRAFT');
  SET v_inv = LAST_INSERT_ID();
  INSERT INTO `financial_ap`.`ap_invoice_line` (created_by, updated_by, invoice_id, line_no, po_line_id, expense_account_id, description,
                                                amount, tax_amount)
  VALUES (v_who, v_who, v_inv, 1, v_pl2, v_feed_exp, 'Timothy hay small bales - 400 bales (winter contract)', 4200.00, 0.00);

  INSERT INTO `financial_ap`.`ap_invoice` (created_by, updated_by, entity_id, supplier_id, po_id, invoice_number, invoice_date, due_date,
                                           currency, gross_amount, status)
  VALUES (v_who, v_who, v_entity, v_supplier, v_po, CONCAT('PF-', v_inv_no + 2), CURDATE() - INTERVAL 1 DAY, CURDATE() + INTERVAL 29 DAY,
          'USD', 516.00, 'DRAFT');
  SET v_inv = LAST_INSERT_ID();
  INSERT INTO `financial_ap`.`ap_invoice_line` (created_by, updated_by, invoice_id, line_no, po_line_id, expense_account_id, description,
                                                amount, tax_amount)
  VALUES (v_who, v_who, v_inv, 1, v_pl3, v_feed_exp, 'Rolled oats 25 kg - 24 bags', 516.00, 0.00);

  -- ================================================================== Theo: treasury
  -- one-time: a second bank account (club receipts) with its own GL account, used only by the demo
  SELECT id INTO v_gl_bank FROM `financial_gl`.`gl_account` WHERE entity_id = v_entity AND account_code = '1120';
  IF v_gl_bank IS NULL THEN
    INSERT INTO `financial_gl`.`gl_account` (created_by, updated_by, entity_id, account_code, name, account_type, parent_account_id,
                                             allow_posting, active)
    VALUES (v_who, v_who, v_entity, '1120', 'Cash at bank - club receipts', 'ASSET', v_assets, 1, 1);
    SET v_gl_bank = LAST_INSERT_ID();
  END IF;
  SELECT id INTO v_bank FROM `treasury`.`bank_account` WHERE gl_account_id = v_gl_bank;
  IF v_bank IS NULL THEN
    INSERT INTO `treasury`.`bank_account` (created_by, updated_by, entity_id, bank_name, account_mask, currency, gl_account_id, status)
    VALUES (v_who, v_who, v_entity, 'Prairie State Bank - club receipts', '****7302', 'USD', v_gl_bank, 'ACTIVE');
    SET v_bank = LAST_INSERT_ID();
  END IF;

  -- retire the previous demo reconciliation: remove its matches, its statement lines and the reconciliation itself
  DELETE l FROM `treasury`.`bank_reconciliation_line` l JOIN `treasury`.`bank_reconciliation` r ON r.id = l.reconciliation_id
   WHERE r.bank_account_id = v_bank AND r.status = 'OPEN';
  UPDATE `treasury`.`bank_transaction` SET status = 'IMPORTED', updated_by = v_who WHERE bank_account_id = v_bank AND status = 'MATCHED';
  DELETE FROM `treasury`.`bank_transaction` WHERE bank_account_id = v_bank AND status = 'IMPORTED';
  DELETE FROM `treasury`.`bank_reconciliation` WHERE bank_account_id = v_bank AND status = 'OPEN';

  SELECT GREATEST(CURDATE(), COALESCE(MAX(statement_date) + INTERVAL 1 DAY, CURDATE())) INTO v_stmt
    FROM `treasury`.`bank_reconciliation` WHERE bank_account_id = v_bank AND status = 'COMPLETED';
  SELECT COALESCE((SELECT closing_balance FROM `treasury`.`bank_reconciliation` WHERE bank_account_id = v_bank AND status = 'COMPLETED'
                   ORDER BY statement_date DESC LIMIT 1), 25000.00) INTO v_opening;

  SET v_card = 1240.00 + v_cents;
  SET v_cheque = 2500.00 + v_cents;
  SET v_fee = 18.00 + v_cents;
  SET v_transfer = v_social_fee + v_cents;
  SET v_cheque_no = 4470 + v_batch;

  INSERT INTO `treasury`.`bank_transaction` (created_by, updated_by, bank_account_id, bank_reference, value_date, amount, description, status)
  VALUES (v_who, v_who, v_bank, CONCAT('CARD-SETTLE-', v_tag), CURDATE() - INTERVAL 3 DAY, v_card,
          'Card settlement - Paddock Grill and Winners Bar', 'IMPORTED'),
         (v_who, v_who, v_bank, CONCAT('CHQ-', v_cheque_no), CURDATE() - INTERVAL 2 DAY, -v_cheque,
          CONCAT('Cheque ', v_cheque_no, ' presented'), 'IMPORTED'),
         (v_who, v_who, v_bank, CONCAT('FEE-', v_tag), CURDATE() - INTERVAL 1 DAY, -v_fee,
          'Monthly account maintenance fee', 'IMPORTED'),
         (v_who, v_who, v_bank, CONCAT('TRF-', v_tag), CURDATE() - INTERVAL 1 DAY, v_transfer,
          'Incoming transfer - ref D OKORO MEMBERSHIP', 'IMPORTED');
  INSERT INTO `treasury`.`bank_reconciliation` (created_by, updated_by, bank_account_id, statement_date, opening_balance, closing_balance, status)
  VALUES (v_who, v_who, v_bank, v_stmt, v_opening, v_opening + v_card - v_cheque - v_fee + v_transfer, 'OPEN');

  -- the GL side: three posted journals on the bank's GL account (the card settlement, and two payments of the same
  -- amount - only one of them is the presented cheque)
  SET v_jdate = CURDATE() - INTERVAL 3 DAY;
  SELECT id INTO v_period FROM `financial_gl`.`fiscal_period` WHERE entity_id = v_entity AND v_jdate BETWEEN start_date AND end_date LIMIT 1;
  IF v_period IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Demo staging: no fiscal period covers the demo dates - add fiscal periods in the GL';
  END IF;
  INSERT INTO `financial_gl`.`journal` (created_by, updated_by, entity_id, period_id, journal_no, journal_date, currency, source_module,
                                        source_reference, status)
  VALUES (v_who, v_who, v_entity, v_period, CONCAT('JE-WFD-', v_tag, '-1'), v_jdate, 'USD', 'HOSPITALITY', CONCAT('Z-REPORT-WFD-', v_tag), 'DRAFT');
  SET v_journal = LAST_INSERT_ID();
  INSERT INTO `financial_gl`.`journal_line` (created_by, updated_by, journal_id, line_no, account_id, description, debit, credit)
  VALUES (v_who, v_who, v_journal, 1, v_gl_bank, 'Card takings - Paddock Grill and Winners Bar', v_card, 0),
         (v_who, v_who, v_journal, 2, v_gl_fnb, 'Card takings - Paddock Grill and Winners Bar', 0, v_card);
  UPDATE `financial_gl`.`journal` SET status = 'POSTED', posted_at = NOW(6), updated_by = v_who WHERE id = v_journal;

  SET v_jdate = CURDATE() - INTERVAL 4 DAY;
  SELECT id INTO v_period FROM `financial_gl`.`fiscal_period` WHERE entity_id = v_entity AND v_jdate BETWEEN start_date AND end_date LIMIT 1;
  INSERT INTO `financial_gl`.`journal` (created_by, updated_by, entity_id, period_id, journal_no, journal_date, currency, source_module,
                                        source_reference, status)
  VALUES (v_who, v_who, v_entity, v_period, CONCAT('JE-WFD-', v_tag, '-2'), v_jdate, 'USD', 'AP', CONCAT('PAYRUN-WFD-', v_tag), 'DRAFT');
  SET v_journal = LAST_INSERT_ID();
  INSERT INTO `financial_gl`.`journal_line` (created_by, updated_by, journal_id, line_no, account_id, description, debit, credit)
  VALUES (v_who, v_who, v_journal, 1, v_gl_ap, 'Supplier payment run - EFT to Lakeshore Beverage Distributors', v_cheque, 0),
         (v_who, v_who, v_journal, 2, v_gl_bank, 'Supplier payment run - EFT to Lakeshore Beverage Distributors', 0, v_cheque);
  UPDATE `financial_gl`.`journal` SET status = 'POSTED', posted_at = NOW(6), updated_by = v_who WHERE id = v_journal;

  SET v_jdate = CURDATE() - INTERVAL 2 DAY;
  SELECT id INTO v_period FROM `financial_gl`.`fiscal_period` WHERE entity_id = v_entity AND v_jdate BETWEEN start_date AND end_date LIMIT 1;
  INSERT INTO `financial_gl`.`journal` (created_by, updated_by, entity_id, period_id, journal_no, journal_date, currency, source_module,
                                        source_reference, status)
  VALUES (v_who, v_who, v_entity, v_period, CONCAT('JE-WFD-', v_tag, '-3'), v_jdate, 'USD', 'PRIZES', CONCAT('PRIZE-CHQ-', v_cheque_no), 'DRAFT');
  SET v_journal = LAST_INSERT_ID();
  INSERT INTO `financial_gl`.`journal_line` (created_by, updated_by, journal_id, line_no, account_id, description, debit, credit)
  VALUES (v_who, v_who, v_journal, 1, v_gl_prize, CONCAT('Prize money paid by cheque ', v_cheque_no, ' - Blue Ridge Bloodstock LLC'), v_cheque, 0),
         (v_who, v_who, v_journal, 2, v_gl_bank, CONCAT('Prize money paid by cheque ', v_cheque_no, ' - Blue Ridge Bloodstock LLC'), 0, v_cheque);
  UPDATE `financial_gl`.`journal` SET status = 'POSTED', posted_at = NOW(6), updated_by = v_who WHERE id = v_journal;

  -- ================================================================== Iris: membership
  -- Charlotte Ainsworth (created once): a long-standing full member whose membership expires in 21 days
  SELECT id INTO v_party FROM `enterprise_core`.`party` WHERE external_ref = 'MEM-0101';
  IF v_party IS NULL THEN
    INSERT INTO `enterprise_core`.`party` (created_by, updated_by, party_type, display_name, external_ref, email, status)
    VALUES (v_who, v_who, 'PERSON', 'Charlotte Ainsworth', 'MEM-0101', 'charlotte.ainsworth@mail.example', 'ACTIVE');
    SET v_party = LAST_INSERT_ID();
    INSERT INTO `membership`.`club_member` (created_by, updated_by, party_id, plan_id, member_number, joined_on, expires_on, status)
    VALUES (v_who, v_who, v_party, v_full, 'MBR-2019-000101', '2019-04-01', CURDATE() + INTERVAL 21 DAY, 'ACTIVE');
  ELSE
    UPDATE `membership`.`club_member` SET expires_on = CURDATE() + INTERVAL 21 DAY, status = 'ACTIVE', updated_by = v_who
     WHERE party_id = v_party AND status <> 'CANCELLED';
  END IF;

  -- earlier Daniel Okoros: membership cancelled, renewal and fee invoice closed - so they drop out of every worklist
  UPDATE `membership`.`membership_renewal` r JOIN `membership`.`club_member` m ON m.id = r.member_id
     SET r.status = 'PAID', r.updated_by = v_who
   WHERE m.created_by = v_who AND m.member_number LIKE 'MBR-2021-D%' AND r.status = 'INVOICED';
  UPDATE `membership`.`club_member` SET status = 'CANCELLED', updated_by = v_who
   WHERE created_by = v_who AND member_number LIKE 'MBR-2021-D%' AND status <> 'CANCELLED';
  UPDATE `financial_ar`.`ar_invoice` SET status = 'PAID', updated_by = v_who
   WHERE created_by = v_who AND source_module = 'MEMBERSHIP' AND status IN ('POSTED', 'PART_PAID');

  -- this batch's Daniel Okoro: social member since 2021, renewal invoiced 46 days ago and still unpaid
  INSERT INTO `enterprise_core`.`party` (created_by, updated_by, party_type, display_name, external_ref, email, status)
  VALUES (v_who, v_who, 'PERSON', 'Daniel Okoro', CONCAT('MEM-D', v_tag), 'daniel.okoro@mail.example', 'ACTIVE');
  SET v_party = LAST_INSERT_ID();
  INSERT INTO `membership`.`club_member` (created_by, updated_by, party_id, plan_id, member_number, joined_on, expires_on, status)
  VALUES (v_who, v_who, v_party, v_social, CONCAT('MBR-2021-D', v_tag), '2021-05-10', CURDATE() + INTERVAL 319 DAY, 'ACTIVE');
  SET v_member = LAST_INSERT_ID();
  INSERT INTO `membership`.`membership_renewal` (created_by, updated_by, member_id, period_start, period_end, fee_amount, status)
  VALUES (v_who, v_who, v_member, CURDATE() - INTERVAL 45 DAY, CURDATE() + INTERVAL 319 DAY, v_social_fee, 'INVOICED');
  SET v_renewal = LAST_INSERT_ID();
  INSERT INTO `financial_ar`.`ar_invoice` (created_by, updated_by, entity_id, customer_party_id, invoice_number, invoice_date, due_date,
                                           currency, gross_amount, source_module, source_reference, receivable_account_id,
                                           accounted_by_source, status)
  VALUES (v_who, v_who, v_entity, v_party, CONCAT('AR-MEM-WFD-', v_tag), CURDATE() - INTERVAL 46 DAY, CURDATE() - INTERVAL 40 DAY,
          'USD', v_social_fee, 'MEMBERSHIP', CONCAT('REN-', v_renewal), v_gl_ar, 1, 'DRAFT');
  SET v_ar = LAST_INSERT_ID();
  INSERT INTO `financial_ar`.`ar_invoice_line` (created_by, updated_by, invoice_id, line_no, revenue_account_id, description, amount, tax_amount)
  VALUES (v_who, v_who, v_ar, 1, v_gl_fees, 'Social membership renewal - annual fee', v_social_fee, 0.00);
  UPDATE `financial_ar`.`ar_invoice` SET status = 'POSTED', updated_by = v_who WHERE id = v_ar;

  -- ================================================================== Felix: events
  UPDATE `hospitality`.`club_event` SET status = 'CANCELLED', updated_by = v_who
   WHERE created_by = v_who AND status NOT IN ('COMPLETED', 'CANCELLED');
  SELECT m.id INTO v_evelyn_member FROM `membership`.`club_member` m JOIN `enterprise_core`.`party` p ON p.id = m.party_id
   WHERE p.external_ref = 'OWN-0002' LIMIT 1;
  SELECT m.id INTO v_oliver_member FROM `membership`.`club_member` m JOIN `enterprise_core`.`party` p ON p.id = m.party_id
   WHERE p.external_ref = 'MEM-0001' LIMIT 1;

  INSERT INTO `hospitality`.`club_event` (created_by, updated_by, outlet_id, event_code, title, start_at, end_at, capacity, status)
  VALUES (v_who, v_who, v_pavilion, CONCAT('EVT-WFD', v_tag, '-GALA'), 'Members'' Gala Dinner',
          TIMESTAMP(CURDATE() + INTERVAL 2 DAY, '19:00:00'), TIMESTAMP(CURDATE() + INTERVAL 2 DAY, '23:00:00'), 120, 'PUBLISHED');
  SET v_event = LAST_INSERT_ID();
  INSERT INTO `hospitality`.`event_booking` (created_by, updated_by, event_id, member_id, party_id, attendees, status)
  SELECT v_who, v_who, v_event, NULL, p.id, x.n, 'CONFIRMED'
    FROM (SELECT 'OWN-0001' ref, 30 n UNION ALL SELECT 'SUP-0002', 24 UNION ALL SELECT 'SUP-0003', 20 UNION ALL SELECT 'SUP-0001', 16) x
    JOIN `enterprise_core`.`party` p ON p.external_ref = x.ref;
  INSERT INTO `hospitality`.`event_booking` (created_by, updated_by, event_id, member_id, party_id, attendees, status)
  SELECT v_who, v_who, v_event, v_evelyn_member, NULL, 6, 'CONFIRMED' FROM DUAL WHERE v_evelyn_member IS NOT NULL;
  INSERT INTO `hospitality`.`event_booking` (created_by, updated_by, event_id, member_id, party_id, attendees, status)
  SELECT v_who, v_who, v_event, v_oliver_member, NULL, 8, 'CONFIRMED' FROM DUAL WHERE v_oliver_member IS NOT NULL;

  INSERT INTO `hospitality`.`club_event` (created_by, updated_by, outlet_id, event_code, title, start_at, end_at, capacity, status)
  VALUES (v_who, v_who, v_bar, CONCAT('EVT-WFD', v_tag, '-JAZZ'), 'Jazz on the Lawn',
          TIMESTAMP(CURDATE() + INTERVAL 9 DAY, '17:00:00'), TIMESTAMP(CURDATE() + INTERVAL 9 DAY, '21:00:00'), 200, 'PUBLISHED');
  SET v_event = LAST_INSERT_ID();
  INSERT INTO `hospitality`.`event_booking` (created_by, updated_by, event_id, member_id, party_id, attendees, status)
  SELECT v_who, v_who, v_event, NULL, p.id, 25, 'CONFIRMED' FROM `enterprise_core`.`party` p WHERE p.external_ref = 'OWN-0001';
  INSERT INTO `hospitality`.`event_booking` (created_by, updated_by, event_id, member_id, party_id, attendees, status)
  SELECT v_who, v_who, v_event, v_evelyn_member, NULL, 15, 'CONFIRMED' FROM DUAL WHERE v_evelyn_member IS NOT NULL;

  -- ticket prices: the hospitality service reads them from the fee schedule as EVENT_<event code>
  INSERT INTO `reference_data`.`fee_schedule` (created_by, updated_by, entity_id, module_code, fee_code, description, currency, amount, active)
  VALUES (v_who, v_who, v_entity, 'HOSPITALITY', CONCAT('EVENT_EVT-WFD', v_tag, '-GALA'), 'Members'' Gala Dinner - per person', 'USD', 145.00, 1),
         (v_who, v_who, v_entity, 'HOSPITALITY', CONCAT('EVENT_EVT-WFD', v_tag, '-JAZZ'), 'Jazz on the Lawn - per person', 'USD', 35.00, 1);

  COMMIT;

  SELECT CONCAT('DEMO BATCH ', v_batch, ' staged: race day ', v_day, ', PO-WFD-', v_tag, ', invoices PF-', v_inv_no, '..PF-', v_inv_no + 2,
                ', bank lines *-', v_tag, ' (cents .', LPAD(ROUND(v_cents * 100), 2, '0'), '), Daniel Okoro MBR-2021-D', v_tag,
                ', events EVT-WFD', v_tag, '-GALA / -JAZZ') AS staged;
END$$
DELIMITER ;

CALL `workforce`.`stage_workforce_demo`();
DROP PROCEDURE IF EXISTS `workforce`.`stage_workforce_demo`;
