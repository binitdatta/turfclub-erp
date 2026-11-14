-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 5 (Wagering, Prizes & Settlement)
--   1. Configuration (reference_data.fee_schedule, edited under Admin > Fees in each service)
--        WAGERING  TAKEOUT_<BET TYPE> (percent), MIN_STAKE (currency)
--        PRIZE     PRIZE_SPLIT_1..5 (percent of the purse per finishing position),
--                  JOCKEY_SHARE_PCT, TRAINER_SHARE_PCT, PRIZE_WITHHOLDING_PCT,
--                  TICKET_WITHHOLDING_PCT / _THRESHOLD / _ODDS (tote winnings withholding)
--   2. Posting rules + ACCOUNTING_EVENT_CODE values
--        WAGERING  WAGER_HANDLE (seeded earlier)    Dr 1110 cash on hand      Cr 2210 pool liability
--                  TAKEOUT_REVENUE (seeded earlier) Dr 2210                   Cr 4100 takeout revenue
--                  DIVIDENDS_DECLARED               Dr 2210                   Cr 2200 dividends payable
--                  BREAKAGE                         Dr 2210                   Cr 4100
--                  MINUS_POOL                       Dr 4100                   Cr 2210
--                  WAGER_REFUND                     Dr 2210                   Cr 1110
--        PRIZE     PRIZE_AWARD (seeded earlier)     Dr 5100 purse expense     Cr 2300 prize money payable
--                  PRIZE_UNAWARDED                  Dr 2300                   Cr 5100
--                  TAX_WITHHELD (seeded earlier)    Dr 2300                   Cr 2400 withholding tax payable
--                  PRIZE_PAYMENT                    Dr 2300                   Cr 1100 cash at bank
--                  TICKET_PAYOUT                    Dr 2200                   Cr 1110
--                  TICKET_TAX_WITHHELD              Dr 2200                   Cr 2400
--      The purse is already expensed when the race is declared (RACING / PURSE_COMMITMENT), so prize awards
--      only post the difference between the awards and the committed purse (PRIZE_AWARD / PRIZE_UNAWARDED).
--   3. Guard triggers
--        betting_pool      race and bet type fixed; SETTLED / VOID are final
--        wager_ticket      sold only into an OPEN pool in the pool currency; pool, number, stake, key fixed
--        ticket_selection  runner must be in the pool's race and not scratched; selections fixed once sold
--        pool_settlement / winning_dividend  immutable
--        prize_schedule    fixed once prize awards exist for the race
--        prize_award       only for an official result; amounts fixed once APPROVED; PAID / REVERSED final
--        ticket_payout     only for a WON ticket; amounts fixed once APPROVED; PAID / CANCELLED final
--   4. Demo: a third jockey (Marco Bellini, JKY-0003) and a Stage 5 meeting on the Sunday after the Stage 4 demo
--      Saturday - one race, "Rollingstone Tote Trial", with Northern Star, Midnight Rose and Thunder Road entered;
--      six OPEN pools for every upcoming race still taking bets, prize schedules from the purse
-- Re-runnable.
-- =============================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 1. Configuration
-- ---------------------------------------------------------------------------
INSERT INTO reference_data.fee_schedule (entity_id, module_code, fee_code, description, currency, amount, created_by, updated_by)
SELECT le.id, f.m, f.c, f.d, 'USD', f.a, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
JOIN (SELECT 'WAGERING' AS m, 'TAKEOUT_WIN' AS c, 'Takeout percent - WIN pools' AS d, 16.00 AS a
      UNION ALL SELECT 'WAGERING', 'TAKEOUT_PLACE',    'Takeout percent - PLACE pools', 16.00
      UNION ALL SELECT 'WAGERING', 'TAKEOUT_SHOW',     'Takeout percent - SHOW pools', 16.00
      UNION ALL SELECT 'WAGERING', 'TAKEOUT_EXACTA',   'Takeout percent - EXACTA pools', 20.00
      UNION ALL SELECT 'WAGERING', 'TAKEOUT_QUINELLA', 'Takeout percent - QUINELLA pools', 20.00
      UNION ALL SELECT 'WAGERING', 'TAKEOUT_TRIFECTA', 'Takeout percent - TRIFECTA pools', 25.00
      UNION ALL SELECT 'WAGERING', 'MIN_STAKE',        'Minimum stake per ticket', 2.00
      UNION ALL SELECT 'PRIZE', 'PRIZE_SPLIT_1', 'Percent of the purse for 1st', 60.00
      UNION ALL SELECT 'PRIZE', 'PRIZE_SPLIT_2', 'Percent of the purse for 2nd', 20.00
      UNION ALL SELECT 'PRIZE', 'PRIZE_SPLIT_3', 'Percent of the purse for 3rd', 10.00
      UNION ALL SELECT 'PRIZE', 'PRIZE_SPLIT_4', 'Percent of the purse for 4th', 6.00
      UNION ALL SELECT 'PRIZE', 'PRIZE_SPLIT_5', 'Percent of the purse for 5th', 4.00
      UNION ALL SELECT 'PRIZE', 'JOCKEY_SHARE_PCT',  'Percent of a horse''s prize money paid to the jockey', 10.00
      UNION ALL SELECT 'PRIZE', 'TRAINER_SHARE_PCT', 'Percent of a horse''s prize money paid to the trainer', 10.00
      UNION ALL SELECT 'PRIZE', 'PRIZE_WITHHOLDING_PCT', 'Withholding percent on prize money (0 = none)', 0.00
      UNION ALL SELECT 'PRIZE', 'TICKET_WITHHOLDING_PCT', 'Withholding percent on large tote winnings', 24.00
      UNION ALL SELECT 'PRIZE', 'TICKET_WITHHOLDING_THRESHOLD', 'Withhold when winnings (payout - stake) exceed', 5000.00
      UNION ALL SELECT 'PRIZE', 'TICKET_WITHHOLDING_ODDS', '... and the payout is at least this many times the stake', 300.00) f
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM reference_data.fee_schedule x
                   WHERE x.entity_id = le.id AND x.module_code = f.m AND x.fee_code = f.c);

-- ---------------------------------------------------------------------------
-- 2. Posting rules and event codes
-- ---------------------------------------------------------------------------
INSERT INTO financial_gl.posting_rule (entity_id, source_module, event_code, debit_account_id, credit_account_id, active, created_by, updated_by)
SELECT le.id, r.m, r.event_code, d.id, c.id, TRUE, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
JOIN (SELECT 'WAGERING' AS m, 'DIVIDENDS_DECLARED' AS event_code, '2210' AS dr, '2200' AS cr
      UNION ALL SELECT 'WAGERING', 'BREAKAGE',            '2210', '4100'
      UNION ALL SELECT 'WAGERING', 'MINUS_POOL',          '4100', '2210'
      UNION ALL SELECT 'WAGERING', 'WAGER_REFUND',        '2210', '1110'
      UNION ALL SELECT 'PRIZE',    'PRIZE_UNAWARDED',     '2300', '5100'
      UNION ALL SELECT 'PRIZE',    'PRIZE_PAYMENT',       '2300', '1100'
      UNION ALL SELECT 'PRIZE',    'TICKET_PAYOUT',       '2200', '1110'
      UNION ALL SELECT 'PRIZE',    'TICKET_TAX_WITHHELD', '2200', '2400') r
JOIN financial_gl.gl_account d ON d.entity_id = le.id AND d.account_code = r.dr
JOIN financial_gl.gl_account c ON c.entity_id = le.id AND c.account_code = r.cr
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM financial_gl.posting_rule p
                   WHERE p.entity_id = le.id AND p.source_module = r.m AND p.event_code = r.event_code);

INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, active, created_by, updated_by)
SELECT d.id, v.k, v.l, (SELECT COALESCE(MAX(x.sort_order), 0) FROM reference_data.ref_value x WHERE x.domain_id = d.id) + v.o,
       TRUE, 'seed-script', 'seed-script'
FROM reference_data.ref_domain d
JOIN (SELECT 'DIVIDENDS_DECLARED' AS k, 'Pool settled - dividends payable' AS l, 10 AS o
      UNION ALL SELECT 'BREAKAGE', 'Pool settled - breakage kept', 20
      UNION ALL SELECT 'MINUS_POOL', 'Pool settled - minus pool topped up', 30
      UNION ALL SELECT 'WAGER_REFUND', 'Ticket refunded (scratching, void pool)', 40
      UNION ALL SELECT 'PRIZE_UNAWARDED', 'Committed purse not awarded', 50
      UNION ALL SELECT 'PRIZE_PAYMENT', 'Prize money paid', 60
      UNION ALL SELECT 'TICKET_TAX_WITHHELD', 'Tax withheld from tote winnings', 70) v
WHERE d.domain_code = 'ACCOUNTING_EVENT_CODE'
  AND NOT EXISTS (SELECT 1 FROM reference_data.ref_value y WHERE y.domain_id = d.id AND y.value_key = v.k);

-- ---------------------------------------------------------------------------
-- 3. Guard triggers
-- ---------------------------------------------------------------------------
DROP TRIGGER IF EXISTS `wagering`.`trg_betting_pool_guard_upd`;
DROP TRIGGER IF EXISTS `wagering`.`trg_wager_ticket_guard_ins`;
DROP TRIGGER IF EXISTS `wagering`.`trg_wager_ticket_guard_upd`;
DROP TRIGGER IF EXISTS `wagering`.`trg_wager_ticket_guard_del`;
DROP TRIGGER IF EXISTS `wagering`.`trg_ticket_selection_guard_ins`;
DROP TRIGGER IF EXISTS `wagering`.`trg_ticket_selection_guard_upd`;
DROP TRIGGER IF EXISTS `wagering`.`trg_ticket_selection_guard_del`;
DROP TRIGGER IF EXISTS `wagering`.`trg_pool_settlement_guard_upd`;
DROP TRIGGER IF EXISTS `wagering`.`trg_pool_settlement_guard_del`;
DROP TRIGGER IF EXISTS `wagering`.`trg_winning_dividend_guard_upd`;
DROP TRIGGER IF EXISTS `wagering`.`trg_winning_dividend_guard_del`;
DROP TRIGGER IF EXISTS `prizes_settlement`.`trg_prize_schedule_guard_ins`;
DROP TRIGGER IF EXISTS `prizes_settlement`.`trg_prize_schedule_guard_upd`;
DROP TRIGGER IF EXISTS `prizes_settlement`.`trg_prize_schedule_guard_del`;
DROP TRIGGER IF EXISTS `prizes_settlement`.`trg_prize_award_guard_ins`;
DROP TRIGGER IF EXISTS `prizes_settlement`.`trg_prize_award_guard_upd`;
DROP TRIGGER IF EXISTS `prizes_settlement`.`trg_prize_award_guard_del`;
DROP TRIGGER IF EXISTS `prizes_settlement`.`trg_ticket_payout_guard_ins`;
DROP TRIGGER IF EXISTS `prizes_settlement`.`trg_ticket_payout_guard_upd`;
DROP TRIGGER IF EXISTS `prizes_settlement`.`trg_ticket_payout_guard_del`;

DELIMITER $$

CREATE TRIGGER `wagering`.`trg_betting_pool_guard_upd` BEFORE UPDATE ON `wagering`.`betting_pool` FOR EACH ROW
BEGIN
  IF NEW.race_id <> OLD.race_id OR NEW.bet_type <> OLD.bet_type THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Race and bet type of a pool cannot be changed';
  END IF;
  IF OLD.status IN ('SETTLED', 'VOID') AND NEW.status <> OLD.status THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A settled or void pool cannot be reopened';
  END IF;
  IF NEW.takeout_pct <> OLD.takeout_pct AND EXISTS (SELECT 1 FROM `wagering`.`wager_ticket` t WHERE t.pool_id = OLD.id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The takeout of a pool with tickets cannot be changed';
  END IF;
END$$

CREATE TRIGGER `wagering`.`trg_wager_ticket_guard_ins` BEFORE INSERT ON `wagering`.`wager_ticket` FOR EACH ROW
BEGIN
  DECLARE v_status VARCHAR(20);
  DECLARE v_currency CHAR(3);
  SELECT p.status, p.currency INTO v_status, v_currency FROM `wagering`.`betting_pool` p WHERE p.id = NEW.pool_id;
  IF v_status IS NULL OR v_status <> 'OPEN' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Tickets can only be sold into an OPEN pool';
  END IF;
  IF NEW.currency <> v_currency THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Ticket currency must be the pool currency';
  END IF;
  IF NEW.status <> 'ISSUED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new ticket must be ISSUED';
  END IF;
END$$

CREATE TRIGGER `wagering`.`trg_wager_ticket_guard_upd` BEFORE UPDATE ON `wagering`.`wager_ticket` FOR EACH ROW
BEGIN
  IF NEW.pool_id <> OLD.pool_id OR NEW.ticket_number <> OLD.ticket_number OR NEW.stake_amount <> OLD.stake_amount
     OR NEW.currency <> OLD.currency OR NEW.idempotency_key <> OLD.idempotency_key OR NEW.sold_at <> OLD.sold_at THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A sold ticket cannot be changed';
  END IF;
  IF OLD.status IN ('PAID', 'REFUNDED', 'VOID', 'LOST') AND NEW.status <> OLD.status THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The ticket is already final';
  END IF;
  IF OLD.status = 'WON' AND NEW.status NOT IN ('WON', 'PAID') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A winning ticket can only be paid';
  END IF;
END$$

CREATE TRIGGER `wagering`.`trg_wager_ticket_guard_del` BEFORE DELETE ON `wagering`.`wager_ticket` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Tickets cannot be deleted - void or refund them';
END$$

CREATE TRIGGER `wagering`.`trg_ticket_selection_guard_ins` BEFORE INSERT ON `wagering`.`ticket_selection` FOR EACH ROW
BEGIN
  DECLARE v_pool_race BIGINT UNSIGNED;
  DECLARE v_entry_race BIGINT UNSIGNED;
  DECLARE v_entry_status VARCHAR(20);
  DECLARE v_ticket_status VARCHAR(20);
  SELECT p.race_id, t.status INTO v_pool_race, v_ticket_status
    FROM `wagering`.`wager_ticket` t JOIN `wagering`.`betting_pool` p ON p.id = t.pool_id WHERE t.id = NEW.ticket_id;
  SELECT e.race_id, e.status INTO v_entry_race, v_entry_status FROM `racing_operations`.`race_entry` e WHERE e.id = NEW.entry_id;
  IF v_ticket_status IS NULL OR v_ticket_status <> 'ISSUED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Selections can only be added to an ISSUED ticket';
  END IF;
  IF v_entry_race IS NULL OR v_entry_race <> v_pool_race THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The selected runner is not in the race of the pool';
  END IF;
  IF v_entry_status = 'SCRATCHED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A scratched runner cannot be selected';
  END IF;
END$$

CREATE TRIGGER `wagering`.`trg_ticket_selection_guard_upd` BEFORE UPDATE ON `wagering`.`ticket_selection` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Ticket selections cannot be changed';
END$$

CREATE TRIGGER `wagering`.`trg_ticket_selection_guard_del` BEFORE DELETE ON `wagering`.`ticket_selection` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Ticket selections cannot be deleted';
END$$

CREATE TRIGGER `wagering`.`trg_pool_settlement_guard_upd` BEFORE UPDATE ON `wagering`.`pool_settlement` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A pool settlement cannot be changed';
END$$

CREATE TRIGGER `wagering`.`trg_pool_settlement_guard_del` BEFORE DELETE ON `wagering`.`pool_settlement` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A pool settlement cannot be deleted';
END$$

CREATE TRIGGER `wagering`.`trg_winning_dividend_guard_upd` BEFORE UPDATE ON `wagering`.`winning_dividend` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Declared dividends cannot be changed';
END$$

CREATE TRIGGER `wagering`.`trg_winning_dividend_guard_del` BEFORE DELETE ON `wagering`.`winning_dividend` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Declared dividends cannot be deleted';
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_schedule_guard_ins` BEFORE INSERT ON `prizes_settlement`.`prize_schedule` FOR EACH ROW
BEGIN
  IF EXISTS (SELECT 1 FROM `prizes_settlement`.`prize_award` a
               JOIN `racing_operations`.`race_result` rr ON rr.id = a.result_id
               JOIN `racing_operations`.`race_entry` e ON e.id = rr.entry_id
              WHERE e.race_id = NEW.race_id AND a.status <> 'REVERSED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Prize money has been awarded for this race - the prize schedule is fixed';
  END IF;
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_schedule_guard_upd` BEFORE UPDATE ON `prizes_settlement`.`prize_schedule` FOR EACH ROW
BEGIN
  IF NEW.race_id <> OLD.race_id OR NEW.finish_position <> OLD.finish_position THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Race and position of a prize line cannot be changed';
  END IF;
  IF EXISTS (SELECT 1 FROM `prizes_settlement`.`prize_award` a
               JOIN `racing_operations`.`race_result` rr ON rr.id = a.result_id
               JOIN `racing_operations`.`race_entry` e ON e.id = rr.entry_id
              WHERE e.race_id = OLD.race_id AND a.status <> 'REVERSED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Prize money has been awarded for this race - the prize schedule is fixed';
  END IF;
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_schedule_guard_del` BEFORE DELETE ON `prizes_settlement`.`prize_schedule` FOR EACH ROW
BEGIN
  IF EXISTS (SELECT 1 FROM `prizes_settlement`.`prize_award` a
               JOIN `racing_operations`.`race_result` rr ON rr.id = a.result_id
               JOIN `racing_operations`.`race_entry` e ON e.id = rr.entry_id
              WHERE e.race_id = OLD.race_id AND a.status <> 'REVERSED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Prize money has been awarded for this race - the prize schedule is fixed';
  END IF;
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_award_guard_ins` BEFORE INSERT ON `prizes_settlement`.`prize_award` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `racing_operations`.`race_result` rr WHERE rr.id = NEW.result_id AND rr.official_at IS NOT NULL) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Prize money can only be awarded on an official result';
  END IF;
  IF NEW.status <> 'CALCULATED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new prize award must be CALCULATED';
  END IF;
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_award_guard_upd` BEFORE UPDATE ON `prizes_settlement`.`prize_award` FOR EACH ROW
BEGIN
  IF NEW.result_id <> OLD.result_id OR NEW.beneficiary_party_id <> OLD.beneficiary_party_id OR NEW.award_type <> OLD.award_type
     OR NEW.currency <> OLD.currency THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Result, beneficiary and type of a prize award cannot be changed';
  END IF;
  IF OLD.status <> 'CALCULATED' AND (NEW.gross_amount <> OLD.gross_amount OR NEW.withholding_amount <> OLD.withholding_amount) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'An approved prize award cannot be changed';
  END IF;
  IF OLD.status IN ('PAID', 'REVERSED') AND NEW.status <> OLD.status THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The prize award is already final';
  END IF;
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_award_guard_del` BEFORE DELETE ON `prizes_settlement`.`prize_award` FOR EACH ROW
BEGIN
  IF OLD.status <> 'CALCULATED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only a CALCULATED prize award can be deleted';
  END IF;
END$$

CREATE TRIGGER `prizes_settlement`.`trg_ticket_payout_guard_ins` BEFORE INSERT ON `prizes_settlement`.`ticket_payout` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `wagering`.`wager_ticket` t WHERE t.id = NEW.ticket_id AND t.status = 'WON') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A payout can only be raised for a WON ticket';
  END IF;
  IF NEW.status <> 'PENDING' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new ticket payout must be PENDING';
  END IF;
END$$

CREATE TRIGGER `prizes_settlement`.`trg_ticket_payout_guard_upd` BEFORE UPDATE ON `prizes_settlement`.`ticket_payout` FOR EACH ROW
BEGIN
  IF NEW.ticket_id <> OLD.ticket_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The ticket of a payout cannot be changed';
  END IF;
  IF OLD.status <> 'PENDING' AND (NEW.gross_amount <> OLD.gross_amount OR NEW.tax_withheld <> OLD.tax_withheld) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'An approved ticket payout cannot be changed';
  END IF;
  IF OLD.status IN ('PAID', 'CANCELLED') AND NEW.status <> OLD.status THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The ticket payout is already final';
  END IF;
END$$

CREATE TRIGGER `prizes_settlement`.`trg_ticket_payout_guard_del` BEFORE DELETE ON `prizes_settlement`.`ticket_payout` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Ticket payouts cannot be deleted - cancel them';
END$$

DELIMITER ;

-- ---------------------------------------------------------------------------
-- 4. Demo: third jockey, Stage 5 meeting (Sunday after the Stage 4 demo Saturday), pools, prize schedules
-- ---------------------------------------------------------------------------
SET @entity = (SELECT id FROM enterprise_core.legal_entity WHERE code = 'RSTC');
SET @venue = (SELECT id FROM enterprise_core.venue WHERE code = 'MAIN');
SET @s5_date = DATE_ADD(DATE_ADD(CURDATE(), INTERVAL ((5 - WEEKDAY(CURDATE()) + 7) % 7) + 7 DAY), INTERVAL 1 DAY);

INSERT INTO enterprise_core.party (party_type, display_name, external_ref, email, phone, status, created_by, updated_by)
SELECT 'PERSON', 'Marco Bellini', 'JKY-0003', 'marco.bellini@riders.example', '+1-312-555-0203', 'ACTIVE', 'seed-script', 'seed-script'
WHERE NOT EXISTS (SELECT 1 FROM enterprise_core.party WHERE external_ref = 'JKY-0003');

INSERT INTO racing_participants.participant_license (party_id, license_type, license_no, issuing_authority, valid_from, valid_to, status, created_by, updated_by)
SELECT p.id, 'JOCKEY', 'JL-2026-0003', 'STATE_RACING_BOARD', DATE '2026-01-01', DATE '2027-12-31', 'ACTIVE', 'seed-script', 'seed-script'
FROM enterprise_core.party p
WHERE p.external_ref = 'JKY-0003'
  AND NOT EXISTS (SELECT 1 FROM racing_participants.participant_license x
                   WHERE x.issuing_authority = 'STATE_RACING_BOARD' AND x.license_no = 'JL-2026-0003');

INSERT INTO enterprise_core.business_calendar (venue_id, business_date, is_open, notes, created_by, updated_by)
SELECT @venue, @s5_date, TRUE, 'Race day (Stage 5 demo)', 'seed-script', 'seed-script'
WHERE NOT EXISTS (SELECT 1 FROM enterprise_core.business_calendar WHERE venue_id = @venue AND business_date = @s5_date);
UPDATE enterprise_core.business_calendar SET is_open = TRUE
 WHERE venue_id = @venue AND business_date = @s5_date AND is_open = FALSE;

-- only when MAIN has no meeting that day yet (re-runs and user data stay untouched)
SET @s5_seed = (SELECT COUNT(*) = 0 FROM racing_operations.race_meeting WHERE venue_id = @venue AND meeting_date = @s5_date);

INSERT INTO racing_operations.race_meeting (venue_id, meeting_code, meeting_date, status, created_by, updated_by)
SELECT @venue, CONCAT('MAIN-', DATE_FORMAT(@s5_date, '%Y%m%d')), @s5_date, 'OPEN', 'seed-script', 'seed-script'
WHERE @s5_seed;
SET @s5_meeting = (SELECT id FROM racing_operations.race_meeting WHERE venue_id = @venue AND meeting_date = @s5_date
                    AND status <> 'CANCELLED' AND created_by = 'seed-script' ORDER BY id LIMIT 1);

INSERT INTO racing_operations.race (meeting_id, race_no, race_name, scheduled_start, distance_m, surface, purse_amount, status, created_by, updated_by)
SELECT @s5_meeting, 1, 'Rollingstone Tote Trial', TIMESTAMP(@s5_date, '13:30:00'), 1400, 'TURF', 30000.00, 'SCHEDULED', 'seed-script', 'seed-script'
WHERE @s5_seed AND @s5_meeting IS NOT NULL;
SET @s5_race = (SELECT id FROM racing_operations.race WHERE meeting_id = @s5_meeting AND race_no = 1);

INSERT INTO racing_operations.race_entry (race_id, horse_id, jockey_party_id, trainer_party_id, saddlecloth_no, carried_weight_kg, status, created_by, updated_by)
SELECT @s5_race, h.id, j.id, t.id, e.cloth, e.kg, 'ENTERED', 'seed-script', 'seed-script'
FROM (SELECT 'RSTC-H-0001' AS reg, 'JKY-0002' AS jky, 1 AS cloth, 58.00 AS kg
      UNION ALL SELECT 'RSTC-H-0002', 'JKY-0001', 2, 56.00
      UNION ALL SELECT 'RSTC-H-0003', 'JKY-0003', 3, 57.00) e
JOIN horse_registry.horse h ON h.registration_no = e.reg
JOIN enterprise_core.party j ON j.external_ref = e.jky
JOIN enterprise_core.party t ON t.external_ref = 'TRN-0001'
WHERE @s5_seed AND @s5_race IS NOT NULL;

INSERT INTO racing_operations.race_official (race_id, official_party_id, role_code, created_by, updated_by)
SELECT @s5_race, p.id, 'STEWARD', 'seed-script', 'seed-script'
FROM enterprise_core.party p
WHERE @s5_seed AND @s5_race IS NOT NULL AND p.external_ref = 'EMP-0002';

-- six OPEN pools for every race of an upcoming meeting that is still taking bets
INSERT INTO wagering.betting_pool (race_id, bet_type, currency, takeout_pct, status, opened_at, created_by, updated_by)
SELECT r.id, b.bt, 'USD', COALESCE(f.amount, 16.00), 'OPEN', UTC_TIMESTAMP(6), 'seed-script', 'seed-script'
FROM racing_operations.race r
JOIN racing_operations.race_meeting m ON m.id = r.meeting_id
JOIN (SELECT 'WIN' AS bt UNION ALL SELECT 'PLACE' UNION ALL SELECT 'SHOW'
      UNION ALL SELECT 'EXACTA' UNION ALL SELECT 'QUINELLA' UNION ALL SELECT 'TRIFECTA') b
LEFT JOIN reference_data.fee_schedule f ON f.entity_id = @entity AND f.module_code = 'WAGERING'
     AND f.fee_code = CONCAT('TAKEOUT_', b.bt) AND f.active = TRUE
WHERE m.meeting_date >= CURDATE() AND m.status IN ('PLANNED', 'OPEN') AND r.status IN ('SCHEDULED', 'DECLARED')
  AND NOT EXISTS (SELECT 1 FROM wagering.betting_pool p WHERE p.race_id = r.id AND p.bet_type = b.bt);

-- prize schedules (PRIZE_SPLIT_1..5 of the purse) for upcoming races without one

INSERT INTO prizes_settlement.prize_schedule (race_id, finish_position, prize_amount, currency, created_by, updated_by)
SELECT r.id, s.pos, ROUND(r.purse_amount * f.amount / 100, 2), 'USD', 'seed-script', 'seed-script'
FROM racing_operations.race r
JOIN racing_operations.race_meeting m ON m.id = r.meeting_id
JOIN (SELECT 1 AS pos UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) s
JOIN reference_data.fee_schedule f ON f.entity_id = @entity AND f.module_code = 'PRIZE'
     AND f.fee_code = CONCAT('PRIZE_SPLIT_', s.pos) AND f.active = TRUE
WHERE m.meeting_date >= CURDATE() AND m.status IN ('PLANNED', 'OPEN') AND r.status IN ('SCHEDULED', 'DECLARED')
  AND r.purse_amount > 0
  AND NOT EXISTS (SELECT 1 FROM prizes_settlement.prize_schedule x WHERE x.race_id = r.id);

SELECT 'Stage 5 applied' AS result, @s5_date AS stage5_race_day,
       (SELECT COUNT(*) FROM wagering.betting_pool) AS pools,
       (SELECT COUNT(*) FROM prizes_settlement.prize_schedule) AS prize_lines,
       (SELECT COUNT(*) FROM financial_gl.posting_rule WHERE source_module IN ('WAGERING', 'PRIZE')) AS stage5_rules,
       (SELECT COUNT(*) FROM reference_data.fee_schedule WHERE module_code IN ('WAGERING', 'PRIZE')) AS stage5_settings;
