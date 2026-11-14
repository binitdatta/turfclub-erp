-- Optimistic version increment; applications must use WHERE version_no = expected_version.

DELIMITER $$

CREATE TRIGGER `enterprise_core`.`trg_legal_entity_version` BEFORE UPDATE ON `enterprise_core`.`legal_entity` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `enterprise_core`.`trg_venue_version` BEFORE UPDATE ON `enterprise_core`.`venue` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `enterprise_core`.`trg_party_version` BEFORE UPDATE ON `enterprise_core`.`party` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `enterprise_core`.`trg_party_address_version` BEFORE UPDATE ON `enterprise_core`.`party_address` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `enterprise_core`.`trg_employee_version` BEFORE UPDATE ON `enterprise_core`.`employee` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `enterprise_core`.`trg_business_calendar_version` BEFORE UPDATE ON `enterprise_core`.`business_calendar` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `identity_security`.`trg_app_user_version` BEFORE UPDATE ON `identity_security`.`app_user` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `identity_security`.`trg_app_role_version` BEFORE UPDATE ON `identity_security`.`app_role` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `identity_security`.`trg_permission_version` BEFORE UPDATE ON `identity_security`.`permission` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `identity_security`.`trg_role_permission_version` BEFORE UPDATE ON `identity_security`.`role_permission` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `identity_security`.`trg_user_role_version` BEFORE UPDATE ON `identity_security`.`user_role` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_version` BEFORE UPDATE ON `horse_registry`.`horse` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_ownership_version` BEFORE UPDATE ON `horse_registry`.`horse_ownership` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_document_version` BEFORE UPDATE ON `horse_registry`.`horse_document` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_medical_record_version` BEFORE UPDATE ON `horse_registry`.`horse_medical_record` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `racing_participants`.`trg_participant_license_version` BEFORE UPDATE ON `racing_participants`.`participant_license` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `racing_participants`.`trg_horse_trainer_assignment_version` BEFORE UPDATE ON `racing_participants`.`horse_trainer_assignment` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `racing_participants`.`trg_jockey_contract_version` BEFORE UPDATE ON `racing_participants`.`jockey_contract` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `racing_operations`.`trg_race_meeting_version` BEFORE UPDATE ON `racing_operations`.`race_meeting` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `racing_operations`.`trg_race_version` BEFORE UPDATE ON `racing_operations`.`race` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `racing_operations`.`trg_race_entry_version` BEFORE UPDATE ON `racing_operations`.`race_entry` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `racing_operations`.`trg_race_result_version` BEFORE UPDATE ON `racing_operations`.`race_result` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `racing_operations`.`trg_race_official_version` BEFORE UPDATE ON `racing_operations`.`race_official` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `wagering`.`trg_betting_pool_version` BEFORE UPDATE ON `wagering`.`betting_pool` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `wagering`.`trg_wager_ticket_version` BEFORE UPDATE ON `wagering`.`wager_ticket` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `wagering`.`trg_ticket_selection_version` BEFORE UPDATE ON `wagering`.`ticket_selection` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `wagering`.`trg_pool_settlement_version` BEFORE UPDATE ON `wagering`.`pool_settlement` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `wagering`.`trg_winning_dividend_version` BEFORE UPDATE ON `wagering`.`winning_dividend` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_schedule_version` BEFORE UPDATE ON `prizes_settlement`.`prize_schedule` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_award_version` BEFORE UPDATE ON `prizes_settlement`.`prize_award` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `prizes_settlement`.`trg_ticket_payout_version` BEFORE UPDATE ON `prizes_settlement`.`ticket_payout` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `membership`.`trg_membership_plan_version` BEFORE UPDATE ON `membership`.`membership_plan` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `membership`.`trg_club_member_version` BEFORE UPDATE ON `membership`.`club_member` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `membership`.`trg_member_dependent_version` BEFORE UPDATE ON `membership`.`member_dependent` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `membership`.`trg_membership_renewal_version` BEFORE UPDATE ON `membership`.`membership_renewal` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `hospitality`.`trg_outlet_version` BEFORE UPDATE ON `hospitality`.`outlet` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `hospitality`.`trg_dining_table_version` BEFORE UPDATE ON `hospitality`.`dining_table` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `hospitality`.`trg_reservation_version` BEFORE UPDATE ON `hospitality`.`reservation` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `hospitality`.`trg_menu_item_version` BEFORE UPDATE ON `hospitality`.`menu_item` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_version` BEFORE UPDATE ON `hospitality`.`pos_order` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_line_version` BEFORE UPDATE ON `hospitality`.`pos_order_line` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `hospitality`.`trg_club_event_version` BEFORE UPDATE ON `hospitality`.`club_event` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `hospitality`.`trg_event_booking_version` BEFORE UPDATE ON `hospitality`.`event_booking` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `inventory`.`trg_item_category_version` BEFORE UPDATE ON `inventory`.`item_category` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `inventory`.`trg_inventory_item_version` BEFORE UPDATE ON `inventory`.`inventory_item` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `inventory`.`trg_stock_location_version` BEFORE UPDATE ON `inventory`.`stock_location` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `inventory`.`trg_stock_lot_version` BEFORE UPDATE ON `inventory`.`stock_lot` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `inventory`.`trg_stock_movement_version` BEFORE UPDATE ON `inventory`.`stock_movement` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `procurement`.`trg_supplier_version` BEFORE UPDATE ON `procurement`.`supplier` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_version` BEFORE UPDATE ON `procurement`.`purchase_requisition` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_version` BEFORE UPDATE ON `procurement`.`purchase_order` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_line_version` BEFORE UPDATE ON `procurement`.`purchase_order_line` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_version` BEFORE UPDATE ON `procurement`.`goods_receipt` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_line_version` BEFORE UPDATE ON `procurement`.`goods_receipt_line` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_gl`.`trg_fiscal_period_version` BEFORE UPDATE ON `financial_gl`.`fiscal_period` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_gl`.`trg_gl_account_version` BEFORE UPDATE ON `financial_gl`.`gl_account` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_gl`.`trg_journal_version` BEFORE UPDATE ON `financial_gl`.`journal` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_gl`.`trg_journal_line_version` BEFORE UPDATE ON `financial_gl`.`journal_line` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_gl`.`trg_posting_rule_version` BEFORE UPDATE ON `financial_gl`.`posting_rule` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_version` BEFORE UPDATE ON `financial_ap`.`ap_invoice` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_line_version` BEFORE UPDATE ON `financial_ap`.`ap_invoice_line` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_payment_version` BEFORE UPDATE ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_version` BEFORE UPDATE ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_line_version` BEFORE UPDATE ON `financial_ar`.`ar_invoice_line` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_receipt_version` BEFORE UPDATE ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `treasury`.`trg_bank_account_version` BEFORE UPDATE ON `treasury`.`bank_account` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `treasury`.`trg_bank_transaction_version` BEFORE UPDATE ON `treasury`.`bank_transaction` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_version` BEFORE UPDATE ON `treasury`.`bank_reconciliation` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_line_version` BEFORE UPDATE ON `treasury`.`bank_reconciliation_line` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

DELIMITER ;
