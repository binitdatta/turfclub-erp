CREATE OR REPLACE VIEW `financial_gl`.`v_trial_balance` AS
SELECT j.entity_id, j.currency, l.account_id, a.account_code, a.name AS account_name,
SUM(l.debit) AS total_debits, SUM(l.credit) AS total_credits,
SUM(l.debit-l.credit) AS debit_minus_credit
FROM `financial_gl`.`journal_line` l JOIN `financial_gl`.`journal` j ON j.id=l.journal_id
JOIN `financial_gl`.`gl_account` a ON a.id=l.account_id
WHERE j.status='POSTED' GROUP BY j.entity_id,j.currency,l.account_id,a.account_code,a.name;
CREATE OR REPLACE VIEW `racing_operations`.`v_race_card` AS
SELECT m.meeting_date, m.meeting_code,r.race_no,r.race_name,r.scheduled_start,
e.id AS entry_id,h.registration_no,h.registered_name,e.saddlecloth_no,e.status AS entry_status,
j.display_name AS jockey_name,t.display_name AS trainer_name
FROM `racing_operations`.`race_entry` e JOIN `racing_operations`.`race` r ON r.id=e.race_id
JOIN `racing_operations`.`race_meeting` m ON m.id=r.meeting_id
JOIN `horse_registry`.`horse` h ON h.id=e.horse_id
LEFT JOIN `enterprise_core`.`party` j ON j.id=e.jockey_party_id
LEFT JOIN `enterprise_core`.`party` t ON t.id=e.trainer_party_id;
CREATE OR REPLACE VIEW `inventory`.`v_stock_on_hand` AS
SELECT i.id AS item_id,i.sku,l.id AS location_id,l.code AS location_code,
SUM(CASE WHEN m.to_location_id=l.id THEN m.quantity ELSE -m.quantity END) AS quantity_on_hand
FROM `inventory`.`stock_movement` m JOIN `inventory`.`inventory_item` i ON i.id=m.item_id
JOIN `inventory`.`stock_location` l ON l.id=m.to_location_id OR l.id=m.from_location_id
GROUP BY i.id,i.sku,l.id,l.code;
CREATE OR REPLACE VIEW `financial_ap`.`v_ap_outstanding` AS
SELECT i.id,i.invoice_number,i.gross_amount,i.currency,
i.gross_amount-COALESCE(SUM(CASE WHEN p.status='EXECUTED' THEN p.amount ELSE 0 END),0) AS balance_due
FROM `financial_ap`.`ap_invoice` i LEFT JOIN `financial_ap`.`ap_payment` p ON p.invoice_id=i.id
WHERE i.status NOT IN ('DRAFT','VOID') GROUP BY i.id,i.invoice_number,i.gross_amount,i.currency;
CREATE OR REPLACE VIEW `financial_ar`.`v_ar_outstanding` AS
SELECT i.id,i.invoice_number,i.gross_amount,i.currency,
i.gross_amount-COALESCE(SUM(CASE WHEN r.status='CLEARED' THEN r.amount ELSE 0 END),0) AS balance_due
FROM `financial_ar`.`ar_invoice` i LEFT JOIN `financial_ar`.`ar_receipt` r ON r.invoice_id=i.id
WHERE i.status NOT IN ('DRAFT','VOID') GROUP BY i.id,i.invoice_number,i.gross_amount,i.currency;
