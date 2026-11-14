-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 6 (Club Membership, Restaurants, Reservations & Events)
--   1. Configuration (reference_data.fee_schedule, Admin > Fees in each service)
--        MEMBERSHIP   RENEWAL_LEAD_DAYS (renewals generated this many days before expiry)
--        HOSPITALITY  TAX_RATE_<TAX_CODE> (percent: STD, ALC, ZERO, EXEMPT), RESERVATION_MINUTES (default sitting),
--                     EVENT_<event code> (price per attendee of a club event)
--   2. Posting rules + ACCOUNTING_EVENT_CODE values
--        MEMBERSHIP   MEMBERSHIP_FEE (seeded earlier)   Dr 1200 AR - members      Cr 4200 membership fees
--                     MEMBERSHIP_RECEIPT                Dr 1100 cash at bank      Cr 1200
--        HOSPITALITY  POS_SALE (seeded earlier)         Dr 1110 cash on hand      Cr 4300 food & beverage sales
--                     POS_SALES_TAX                     Dr 1110                   Cr 2500 sales tax payable
--                     POS_MEMBER_CHARGE                 Dr 1200                   Cr 4300
--                     POS_MEMBER_TAX                    Dr 1200                   Cr 2500
--                     EVENT_BOOKING (seeded earlier)    Dr 1200                   Cr 4400 events & hospitality revenue
--                     EVENT_BOOKING_CANCEL              Dr 4400                   Cr 1200
--   3. Guard triggers
--        club_member         party and member number fixed; CANCELLED is final
--        member_dependent    a member cannot be their own dependent; member and dependent fixed
--        membership_renewal  periods of a member never overlap; amounts fixed once invoiced;
--                            DUE -> INVOICED -> PAID, DUE -> WAIVED; only DUE renewals can be deleted
--        dining_table / menu_item   outlet fixed
--        reservation         member or guest named; table of the same outlet, active, big enough and free
--        pos_order / _line   lines only while the order is OPEN, items of the order's outlet; PAID / VOID final
--        club_event          capacity never below the seats booked; COMPLETED / CANCELLED final
--        event_booking       member or party named; only for a PUBLISHED event; capacity never exceeded
--   4. Demo: plans FULL / SOCIAL / JUNIOR, members Evelyn Hart (FULL, dependent Lucas), Oliver Grant (SOCIAL, renewal
--      due next month), Grace Lindqvist (APPLIED); outlets Paddock Grill, Winners Bar, Grandstand Pavilion with tables
--      and menus; a members' luncheon on the Stage 4 demo Saturday
-- Re-runnable.
-- =============================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 1. Configuration
-- ---------------------------------------------------------------------------
INSERT INTO reference_data.fee_schedule (entity_id, module_code, fee_code, description, currency, amount, created_by, updated_by)
SELECT le.id, f.m, f.c, f.d, 'USD', f.a, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
JOIN (SELECT 'MEMBERSHIP' AS m, 'RENEWAL_LEAD_DAYS' AS c, 'Days before expiry a renewal is generated' AS d, 30.00 AS a
      UNION ALL SELECT 'HOSPITALITY', 'TAX_RATE_STD',    'Sales tax percent - standard (food, soft drinks)', 8.25
      UNION ALL SELECT 'HOSPITALITY', 'TAX_RATE_ALC',    'Sales tax percent - alcohol', 10.25
      UNION ALL SELECT 'HOSPITALITY', 'TAX_RATE_ZERO',   'Sales tax percent - zero rated', 0.00
      UNION ALL SELECT 'HOSPITALITY', 'TAX_RATE_EXEMPT', 'Sales tax percent - exempt', 0.00
      UNION ALL SELECT 'HOSPITALITY', 'RESERVATION_MINUTES', 'Default length of a table reservation (minutes)', 120.00) f
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM reference_data.fee_schedule x
                   WHERE x.entity_id = le.id AND x.module_code = f.m AND x.fee_code = f.c);

-- ---------------------------------------------------------------------------
-- 2. Posting rules and event codes
-- ---------------------------------------------------------------------------
INSERT INTO financial_gl.posting_rule (entity_id, source_module, event_code, debit_account_id, credit_account_id, active, created_by, updated_by)
SELECT le.id, r.m, r.event_code, d.id, c.id, TRUE, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
JOIN (SELECT 'MEMBERSHIP' AS m, 'MEMBERSHIP_RECEIPT' AS event_code, '1100' AS dr, '1200' AS cr
      UNION ALL SELECT 'HOSPITALITY', 'POS_SALES_TAX',        '1110', '2500'
      UNION ALL SELECT 'HOSPITALITY', 'POS_MEMBER_CHARGE',    '1200', '4300'
      UNION ALL SELECT 'HOSPITALITY', 'POS_MEMBER_TAX',       '1200', '2500'
      UNION ALL SELECT 'HOSPITALITY', 'EVENT_BOOKING_CANCEL', '4400', '1200') r
JOIN financial_gl.gl_account d ON d.entity_id = le.id AND d.account_code = r.dr
JOIN financial_gl.gl_account c ON c.entity_id = le.id AND c.account_code = r.cr
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM financial_gl.posting_rule p
                   WHERE p.entity_id = le.id AND p.source_module = r.m AND p.event_code = r.event_code);

INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, active, created_by, updated_by)
SELECT d.id, v.k, v.l, (SELECT COALESCE(MAX(x.sort_order), 0) FROM reference_data.ref_value x WHERE x.domain_id = d.id) + v.o,
       TRUE, 'seed-script', 'seed-script'
FROM reference_data.ref_domain d
JOIN (SELECT 'MEMBERSHIP_RECEIPT' AS k, 'Membership fee received' AS l, 10 AS o
      UNION ALL SELECT 'POS_SALES_TAX', 'Sales tax on a paid POS order', 20
      UNION ALL SELECT 'POS_MEMBER_CHARGE', 'POS order charged to a member account', 30
      UNION ALL SELECT 'POS_MEMBER_TAX', 'Sales tax on a member-charged POS order', 40
      UNION ALL SELECT 'EVENT_BOOKING_CANCEL', 'Confirmed event booking cancelled', 50) v
WHERE d.domain_code = 'ACCOUNTING_EVENT_CODE'
  AND NOT EXISTS (SELECT 1 FROM reference_data.ref_value y WHERE y.domain_id = d.id AND y.value_key = v.k);

-- ---------------------------------------------------------------------------
-- 3. Guard triggers
-- ---------------------------------------------------------------------------
DROP TRIGGER IF EXISTS `membership`.`trg_club_member_guard_upd`;
DROP TRIGGER IF EXISTS `membership`.`trg_member_dependent_guard_ins`;
DROP TRIGGER IF EXISTS `membership`.`trg_member_dependent_guard_upd`;
DROP TRIGGER IF EXISTS `membership`.`trg_membership_renewal_guard_ins`;
DROP TRIGGER IF EXISTS `membership`.`trg_membership_renewal_guard_upd`;
DROP TRIGGER IF EXISTS `membership`.`trg_membership_renewal_guard_del`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_dining_table_guard_upd`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_menu_item_guard_upd`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_reservation_guard_ins`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_reservation_guard_upd`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_pos_order_guard_upd`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_pos_order_line_guard_ins`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_pos_order_line_guard_upd`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_pos_order_line_guard_del`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_club_event_guard_upd`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_event_booking_guard_ins`;
DROP TRIGGER IF EXISTS `hospitality`.`trg_event_booking_guard_upd`;

DELIMITER $$

CREATE TRIGGER `membership`.`trg_club_member_guard_upd` BEFORE UPDATE ON `membership`.`club_member` FOR EACH ROW
BEGIN
  IF NEW.party_id <> OLD.party_id OR NEW.member_number <> OLD.member_number THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Party and member number of a member cannot be changed';
  END IF;
  IF OLD.status = 'CANCELLED' AND NEW.status <> 'CANCELLED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A cancelled membership cannot be reopened - apply again';
  END IF;
END$$

CREATE TRIGGER `membership`.`trg_member_dependent_guard_ins` BEFORE INSERT ON `membership`.`member_dependent` FOR EACH ROW
BEGIN
  IF EXISTS (SELECT 1 FROM `membership`.`club_member` m WHERE m.id = NEW.member_id AND m.party_id = NEW.dependent_party_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A member cannot be their own dependent';
  END IF;
END$$

CREATE TRIGGER `membership`.`trg_member_dependent_guard_upd` BEFORE UPDATE ON `membership`.`member_dependent` FOR EACH ROW
BEGIN
  IF NEW.member_id <> OLD.member_id OR NEW.dependent_party_id <> OLD.dependent_party_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Member and dependent cannot be changed - end the access and add the dependent again';
  END IF;
END$$

CREATE TRIGGER `membership`.`trg_membership_renewal_guard_ins` BEFORE INSERT ON `membership`.`membership_renewal` FOR EACH ROW
BEGIN
  IF EXISTS (SELECT 1 FROM `membership`.`membership_renewal` r
              WHERE r.member_id = NEW.member_id AND r.period_start <= NEW.period_end AND r.period_end >= NEW.period_start) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The renewal period overlaps another renewal of this member';
  END IF;
  IF NEW.status NOT IN ('DUE', 'INVOICED', 'PAID') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A new renewal must be DUE, INVOICED or PAID';
  END IF;
END$$

CREATE TRIGGER `membership`.`trg_membership_renewal_guard_upd` BEFORE UPDATE ON `membership`.`membership_renewal` FOR EACH ROW
BEGIN
  IF NEW.member_id <> OLD.member_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The member of a renewal cannot be changed';
  END IF;
  IF OLD.status <> 'DUE' AND (NEW.fee_amount <> OLD.fee_amount OR NEW.period_start <> OLD.period_start
                              OR NEW.period_end <> OLD.period_end) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'An invoiced renewal cannot be changed';
  END IF;
  IF NEW.status <> OLD.status AND NOT ((OLD.status = 'DUE' AND NEW.status IN ('INVOICED', 'WAIVED'))
                                       OR (OLD.status = 'INVOICED' AND NEW.status = 'PAID')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Renewals move DUE -> INVOICED -> PAID or DUE -> WAIVED only';
  END IF;
  IF NEW.period_start <> OLD.period_start OR NEW.period_end <> OLD.period_end THEN
    IF EXISTS (SELECT 1 FROM `membership`.`membership_renewal` r
                WHERE r.member_id = NEW.member_id AND r.id <> OLD.id
                  AND r.period_start <= NEW.period_end AND r.period_end >= NEW.period_start) THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The renewal period overlaps another renewal of this member';
    END IF;
  END IF;
END$$

CREATE TRIGGER `membership`.`trg_membership_renewal_guard_del` BEFORE DELETE ON `membership`.`membership_renewal` FOR EACH ROW
BEGIN
  IF OLD.status <> 'DUE' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only a DUE renewal can be deleted';
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_dining_table_guard_upd` BEFORE UPDATE ON `hospitality`.`dining_table` FOR EACH ROW
BEGIN
  IF NEW.outlet_id <> OLD.outlet_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A table cannot be moved to another outlet';
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_menu_item_guard_upd` BEFORE UPDATE ON `hospitality`.`menu_item` FOR EACH ROW
BEGIN
  IF NEW.outlet_id <> OLD.outlet_id OR NEW.sku <> OLD.sku THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Outlet and SKU of a menu item cannot be changed';
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_reservation_guard_ins` BEFORE INSERT ON `hospitality`.`reservation` FOR EACH ROW
BEGIN
  DECLARE v_outlet BIGINT UNSIGNED;
  DECLARE v_seats SMALLINT UNSIGNED;
  DECLARE v_active BOOLEAN;
  IF NEW.member_id IS NULL AND NEW.guest_party_id IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A reservation needs a member or a guest';
  END IF;
  IF NEW.table_id IS NOT NULL THEN
    SELECT t.outlet_id, t.seat_count, t.active INTO v_outlet, v_seats, v_active FROM `hospitality`.`dining_table` t WHERE t.id = NEW.table_id;
    IF v_outlet IS NULL OR v_outlet <> NEW.outlet_id THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The table belongs to another outlet';
    END IF;
    IF NOT v_active THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The table is not in service';
    END IF;
    IF NEW.party_size > v_seats THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The party is larger than the table';
    END IF;
    IF NEW.status IN ('HELD', 'CONFIRMED', 'SEATED') AND EXISTS (SELECT 1 FROM `hospitality`.`reservation` r
         WHERE r.table_id = NEW.table_id AND r.status IN ('HELD', 'CONFIRMED', 'SEATED')
           AND r.reservation_start < NEW.reservation_end AND r.reservation_end > NEW.reservation_start) THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The table is already booked for that time';
    END IF;
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_reservation_guard_upd` BEFORE UPDATE ON `hospitality`.`reservation` FOR EACH ROW
BEGIN
  DECLARE v_outlet BIGINT UNSIGNED;
  DECLARE v_seats SMALLINT UNSIGNED;
  IF NEW.outlet_id <> OLD.outlet_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The outlet of a reservation cannot be changed';
  END IF;
  IF OLD.status IN ('COMPLETED', 'CANCELLED', 'NO_SHOW') AND NEW.status <> OLD.status THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The reservation is already closed';
  END IF;
  IF NEW.table_id IS NOT NULL THEN
    SELECT t.outlet_id, t.seat_count INTO v_outlet, v_seats FROM `hospitality`.`dining_table` t WHERE t.id = NEW.table_id;
    IF v_outlet IS NULL OR v_outlet <> NEW.outlet_id THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The table belongs to another outlet';
    END IF;
    IF NEW.party_size > v_seats THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The party is larger than the table';
    END IF;
    IF NEW.status IN ('HELD', 'CONFIRMED', 'SEATED') AND EXISTS (SELECT 1 FROM `hospitality`.`reservation` r
         WHERE r.id <> OLD.id AND r.table_id = NEW.table_id AND r.status IN ('HELD', 'CONFIRMED', 'SEATED')
           AND r.reservation_start < NEW.reservation_end AND r.reservation_end > NEW.reservation_start) THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The table is already booked for that time';
    END IF;
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_guard_upd` BEFORE UPDATE ON `hospitality`.`pos_order` FOR EACH ROW
BEGIN
  IF NEW.outlet_id <> OLD.outlet_id OR NEW.order_number <> OLD.order_number OR NEW.currency <> OLD.currency THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Outlet, number and currency of an order cannot be changed';
  END IF;
  IF OLD.status IN ('PAID', 'VOID') AND NEW.status <> OLD.status THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The order is already closed';
  END IF;
  IF OLD.status = 'PAID' AND (NOT (NEW.member_id <=> OLD.member_id) OR NOT (NEW.reservation_id <=> OLD.reservation_id)) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A paid order cannot be changed';
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_line_guard_ins` BEFORE INSERT ON `hospitality`.`pos_order_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `hospitality`.`pos_order` o WHERE o.id = NEW.order_id AND o.status = 'OPEN') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Lines can only be added to an OPEN order';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM `hospitality`.`pos_order` o JOIN `hospitality`.`menu_item` i ON i.outlet_id = o.outlet_id
                  WHERE o.id = NEW.order_id AND i.id = NEW.menu_item_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The menu item belongs to another outlet';
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_line_guard_upd` BEFORE UPDATE ON `hospitality`.`pos_order_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `hospitality`.`pos_order` o WHERE o.id = OLD.order_id AND o.status = 'OPEN') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Lines can only be changed while the order is OPEN';
  END IF;
  IF NEW.order_id <> OLD.order_id OR NEW.menu_item_id <> OLD.menu_item_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Order and item of a line cannot be changed';
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_line_guard_del` BEFORE DELETE ON `hospitality`.`pos_order_line` FOR EACH ROW
BEGIN
  IF NOT EXISTS (SELECT 1 FROM `hospitality`.`pos_order` o WHERE o.id = OLD.order_id AND o.status = 'OPEN') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Lines can only be removed while the order is OPEN';
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_club_event_guard_upd` BEFORE UPDATE ON `hospitality`.`club_event` FOR EACH ROW
BEGIN
  IF NEW.outlet_id <> OLD.outlet_id OR NEW.event_code <> OLD.event_code THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Outlet and code of an event cannot be changed';
  END IF;
  IF OLD.status IN ('COMPLETED', 'CANCELLED') AND NEW.status <> OLD.status THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The event is already closed';
  END IF;
  IF NEW.capacity < (SELECT COALESCE(SUM(b.attendees), 0) FROM `hospitality`.`event_booking` b
                      WHERE b.event_id = OLD.id AND b.status <> 'CANCELLED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The capacity is below the seats already booked';
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_event_booking_guard_ins` BEFORE INSERT ON `hospitality`.`event_booking` FOR EACH ROW
BEGIN
  DECLARE v_capacity INT UNSIGNED;
  DECLARE v_status VARCHAR(30);
  IF NEW.member_id IS NULL AND NEW.party_id IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A booking needs a member or a party';
  END IF;
  SELECT e.capacity, e.status INTO v_capacity, v_status FROM `hospitality`.`club_event` e WHERE e.id = NEW.event_id;
  IF v_status IS NULL OR v_status <> 'PUBLISHED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Bookings are only taken for a PUBLISHED event';
  END IF;
  IF NEW.status <> 'CANCELLED' AND NEW.attendees + (SELECT COALESCE(SUM(b.attendees), 0) FROM `hospitality`.`event_booking` b
       WHERE b.event_id = NEW.event_id AND b.status <> 'CANCELLED') > v_capacity THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Not enough places left at the event';
  END IF;
END$$

CREATE TRIGGER `hospitality`.`trg_event_booking_guard_upd` BEFORE UPDATE ON `hospitality`.`event_booking` FOR EACH ROW
BEGIN
  DECLARE v_capacity INT UNSIGNED;
  IF NEW.event_id <> OLD.event_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The event of a booking cannot be changed';
  END IF;
  IF OLD.status IN ('CANCELLED', 'ATTENDED') AND NEW.status <> OLD.status THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The booking is already closed';
  END IF;
  SELECT e.capacity INTO v_capacity FROM `hospitality`.`club_event` e WHERE e.id = NEW.event_id;
  IF NEW.status <> 'CANCELLED' AND NEW.attendees + (SELECT COALESCE(SUM(b.attendees), 0) FROM `hospitality`.`event_booking` b
       WHERE b.event_id = NEW.event_id AND b.id <> OLD.id AND b.status <> 'CANCELLED') > v_capacity THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Not enough places left at the event';
  END IF;
END$$

DELIMITER ;

-- ---------------------------------------------------------------------------
-- 4. Demo data (only what is missing)
-- ---------------------------------------------------------------------------
SET @entity = (SELECT id FROM enterprise_core.legal_entity WHERE code = 'RSTC');
SET @venue = (SELECT id FROM enterprise_core.venue WHERE code = 'MAIN');
SET @demo_sat = DATE_ADD(CURDATE(), INTERVAL ((5 - WEEKDAY(CURDATE()) + 7) % 7) + 7 DAY);

INSERT INTO membership.membership_plan (entity_id, code, name, annual_fee, currency, max_guests, created_by, updated_by)
SELECT @entity, p.c, p.n, p.f, 'USD', p.g, 'seed-script', 'seed-script'
FROM (SELECT 'FULL' AS c, 'Full Member' AS n, 2400.00 AS f, 3 AS g
      UNION ALL SELECT 'SOCIAL', 'Social Member', 900.00, 1
      UNION ALL SELECT 'JUNIOR', 'Junior Member (under 30)', 600.00, 1) p
WHERE @entity IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM membership.membership_plan x WHERE x.entity_id = @entity AND x.code = p.c);

INSERT INTO enterprise_core.party (party_type, display_name, external_ref, email, phone, status, created_by, updated_by)
SELECT 'PERSON', p.n, p.r, p.e, p.t, 'ACTIVE', 'seed-script', 'seed-script'
FROM (SELECT 'Oliver Grant' AS n, 'MEM-0001' AS r, 'oliver.grant@mail.example' AS e, '+1-312-555-0701' AS t
      UNION ALL SELECT 'Grace Lindqvist', 'MEM-0002', 'grace.lindqvist@mail.example', '+1-312-555-0702'
      UNION ALL SELECT 'Lucas Hart', 'DEP-0001', 'lucas.hart@mail.example', '+1-312-555-0703') p
WHERE NOT EXISTS (SELECT 1 FROM enterprise_core.party x WHERE x.external_ref = p.r);

SET @m_seed = (SELECT COUNT(*) = 0 FROM membership.club_member);

INSERT INTO membership.club_member (party_id, plan_id, member_number, joined_on, expires_on, status, created_by, updated_by)
SELECT pa.id, pl.id, m.num, m.joined, m.exp, m.st, 'seed-script', 'seed-script'
FROM (SELECT 'OWN-0002' AS ref, 'FULL' AS plan, 'MBR-2026-000001' AS num, DATE '2026-01-01' AS joined, DATE '2026-12-31' AS exp, 'ACTIVE' AS st
      UNION ALL SELECT 'MEM-0001', 'SOCIAL', 'MBR-2026-000002', DATE '2025-11-16', DATE '2026-11-15', 'ACTIVE'
      UNION ALL SELECT 'MEM-0002', 'JUNIOR', 'MBR-2026-000003', CURDATE(), NULL, 'APPLIED') m
JOIN enterprise_core.party pa ON pa.external_ref = m.ref
JOIN membership.membership_plan pl ON pl.entity_id = @entity AND pl.code = m.plan
WHERE @m_seed;

INSERT INTO integration.document_sequence (entity_id, sequence_code, next_value, created_by, updated_by)
SELECT @entity, 'MBR-2026', 4, 'seed-script', 'seed-script' FROM DUAL WHERE @m_seed
ON DUPLICATE KEY UPDATE next_value = GREATEST(next_value, 4);

INSERT INTO membership.membership_renewal (member_id, period_start, period_end, fee_amount, status, created_by, updated_by)
SELECT m.id, m.joined_on, m.expires_on, p.annual_fee, 'PAID', 'seed-script', 'seed-script'
FROM membership.club_member m JOIN membership.membership_plan p ON p.id = m.plan_id
WHERE @m_seed AND m.status = 'ACTIVE' AND m.expires_on IS NOT NULL;

INSERT INTO membership.member_dependent (member_id, dependent_party_id, relationship, access_until, created_by, updated_by)
SELECT m.id, d.id, 'CHILD', NULL, 'seed-script', 'seed-script'
FROM membership.club_member m
JOIN enterprise_core.party mp ON mp.id = m.party_id AND mp.external_ref = 'OWN-0002'
JOIN enterprise_core.party d ON d.external_ref = 'DEP-0001'
WHERE @m_seed;

INSERT INTO hospitality.outlet (venue_id, code, name, outlet_type, capacity, created_by, updated_by)
SELECT @venue, o.c, o.n, o.t, o.cap, 'seed-script', 'seed-script'
FROM (SELECT 'GRILL' AS c, 'Paddock Grill' AS n, 'RESTAURANT' AS t, 80 AS cap
      UNION ALL SELECT 'BAR', 'Winners Bar', 'BAR', 60
      UNION ALL SELECT 'PAVILION', 'Grandstand Pavilion', 'BANQUET', 200) o
WHERE @venue IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM hospitality.outlet x WHERE x.venue_id = @venue AND x.code = o.c);

INSERT INTO hospitality.dining_table (outlet_id, table_code, seat_count, active, created_by, updated_by)
SELECT o.id, t.c, t.s, TRUE, 'seed-script', 'seed-script'
FROM (SELECT 'GRILL' AS o, 'T1' AS c, 2 AS s UNION ALL SELECT 'GRILL', 'T2', 2 UNION ALL SELECT 'GRILL', 'T3', 4
      UNION ALL SELECT 'GRILL', 'T4', 4 UNION ALL SELECT 'GRILL', 'T5', 6 UNION ALL SELECT 'GRILL', 'T6', 8
      UNION ALL SELECT 'BAR', 'B1', 2 UNION ALL SELECT 'BAR', 'B2', 2 UNION ALL SELECT 'BAR', 'B3', 4
      UNION ALL SELECT 'BAR', 'B4', 4) t
JOIN hospitality.outlet o ON o.venue_id = @venue AND o.code = t.o
WHERE NOT EXISTS (SELECT 1 FROM hospitality.dining_table x WHERE x.outlet_id = o.id AND x.table_code = t.c);

INSERT INTO hospitality.menu_item (outlet_id, sku, name, price, tax_code, active, created_by, updated_by)
SELECT o.id, i.s, i.n, i.p, i.t, TRUE, 'seed-script', 'seed-script'
FROM (SELECT 'GRILL' AS o, 'GR-STEAK' AS s, 'Ribeye steak, fries' AS n, 38.00 AS p, 'STD' AS t
      UNION ALL SELECT 'GRILL', 'GR-SALMON', 'Grilled salmon, greens', 32.00, 'STD'
      UNION ALL SELECT 'GRILL', 'GR-BURGER', 'Paddock burger', 19.00, 'STD'
      UNION ALL SELECT 'GRILL', 'GR-KIDS', 'Kids meal', 9.00, 'STD'
      UNION ALL SELECT 'GRILL', 'GR-SODA', 'Soft drink', 3.50, 'STD'
      UNION ALL SELECT 'GRILL', 'GR-WINE', 'House red, glass', 12.00, 'ALC'
      UNION ALL SELECT 'BAR', 'BR-BEER', 'Craft beer, pint', 8.00, 'ALC'
      UNION ALL SELECT 'BAR', 'BR-JULEP', 'Mint julep', 14.00, 'ALC'
      UNION ALL SELECT 'BAR', 'BR-WATER', 'Sparkling water', 4.00, 'STD'
      UNION ALL SELECT 'BAR', 'BR-CHIPS', 'Kettle chips', 5.00, 'STD') i
JOIN hospitality.outlet o ON o.venue_id = @venue AND o.code = i.o
WHERE NOT EXISTS (SELECT 1 FROM hospitality.menu_item x WHERE x.outlet_id = o.id AND x.sku = i.s);

SET @event_code = CONCAT('EVT-', DATE_FORMAT(@demo_sat, '%Y%m%d'), '-LUNCH');
INSERT INTO hospitality.club_event (outlet_id, event_code, title, start_at, end_at, capacity, status, created_by, updated_by)
SELECT o.id, @event_code, 'Raceday Members'' Luncheon', TIMESTAMP(@demo_sat, '11:00:00'), TIMESTAMP(@demo_sat, '13:00:00'),
       120, 'PUBLISHED', 'seed-script', 'seed-script'
FROM hospitality.outlet o
WHERE o.venue_id = @venue AND o.code = 'PAVILION'
  AND NOT EXISTS (SELECT 1 FROM hospitality.club_event x WHERE x.event_code = @event_code);

INSERT INTO reference_data.fee_schedule (entity_id, module_code, fee_code, description, currency, amount, created_by, updated_by)
SELECT @entity, 'HOSPITALITY', CONCAT('EVENT_', @event_code), 'Price per attendee - Raceday Members'' Luncheon', 'USD', 85.00,
       'seed-script', 'seed-script'
FROM DUAL
WHERE @entity IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM reference_data.fee_schedule x
                   WHERE x.entity_id = @entity AND x.module_code = 'HOSPITALITY' AND x.fee_code = CONCAT('EVENT_', @event_code));

SELECT 'Stage 6 applied' AS result,
       (SELECT COUNT(*) FROM membership.membership_plan) AS plans,
       (SELECT COUNT(*) FROM membership.club_member) AS members,
       (SELECT COUNT(*) FROM hospitality.outlet) AS outlets,
       (SELECT COUNT(*) FROM hospitality.menu_item) AS menu_items,
       (SELECT COUNT(*) FROM financial_gl.posting_rule WHERE source_module IN ('MEMBERSHIP', 'HOSPITALITY')) AS stage6_rules;
