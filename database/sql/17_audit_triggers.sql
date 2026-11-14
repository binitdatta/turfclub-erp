-- MySQL audit triggers. Apply after all 16 schema files.

DELIMITER $$

CREATE TRIGGER `enterprise_core`.`trg_legal_entity_insert_audit` AFTER INSERT ON `enterprise_core`.`legal_entity` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','legal_entity',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'code', NEW.`code`, 'name', NEW.`name`, 'tax_identifier', NEW.`tax_identifier`, 'base_currency', NEW.`base_currency`, 'active', NEW.`active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_legal_entity_update_audit` AFTER UPDATE ON `enterprise_core`.`legal_entity` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','legal_entity',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'code', OLD.`code`, 'name', OLD.`name`, 'tax_identifier', OLD.`tax_identifier`, 'base_currency', OLD.`base_currency`, 'active', OLD.`active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'code', NEW.`code`, 'name', NEW.`name`, 'tax_identifier', NEW.`tax_identifier`, 'base_currency', NEW.`base_currency`, 'active', NEW.`active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_legal_entity_delete_audit` AFTER DELETE ON `enterprise_core`.`legal_entity` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','legal_entity',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'code', OLD.`code`, 'name', OLD.`name`, 'tax_identifier', OLD.`tax_identifier`, 'base_currency', OLD.`base_currency`, 'active', OLD.`active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `enterprise_core`.`trg_venue_insert_audit` AFTER INSERT ON `enterprise_core`.`venue` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','venue',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'code', NEW.`code`, 'name', NEW.`name`, 'timezone_name', NEW.`timezone_name`, 'address', NEW.`address`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_venue_update_audit` AFTER UPDATE ON `enterprise_core`.`venue` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','venue',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'code', OLD.`code`, 'name', OLD.`name`, 'timezone_name', OLD.`timezone_name`, 'address', OLD.`address`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'code', NEW.`code`, 'name', NEW.`name`, 'timezone_name', NEW.`timezone_name`, 'address', NEW.`address`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_venue_delete_audit` AFTER DELETE ON `enterprise_core`.`venue` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','venue',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'code', OLD.`code`, 'name', OLD.`name`, 'timezone_name', OLD.`timezone_name`, 'address', OLD.`address`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `enterprise_core`.`trg_party_insert_audit` AFTER INSERT ON `enterprise_core`.`party` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','party',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'party_type', NEW.`party_type`, 'display_name', NEW.`display_name`, 'external_ref', NEW.`external_ref`, 'email', NEW.`email`, 'phone', NEW.`phone`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_party_update_audit` AFTER UPDATE ON `enterprise_core`.`party` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','party',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_type', OLD.`party_type`, 'display_name', OLD.`display_name`, 'external_ref', OLD.`external_ref`, 'email', OLD.`email`, 'phone', OLD.`phone`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'party_type', NEW.`party_type`, 'display_name', NEW.`display_name`, 'external_ref', NEW.`external_ref`, 'email', NEW.`email`, 'phone', NEW.`phone`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_party_delete_audit` AFTER DELETE ON `enterprise_core`.`party` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','party',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_type', OLD.`party_type`, 'display_name', OLD.`display_name`, 'external_ref', OLD.`external_ref`, 'email', OLD.`email`, 'phone', OLD.`phone`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `enterprise_core`.`trg_party_address_insert_audit` AFTER INSERT ON `enterprise_core`.`party_address` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','party_address',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'address_type', NEW.`address_type`, 'line1', NEW.`line1`, 'city', NEW.`city`, 'region', NEW.`region`, 'postal_code', NEW.`postal_code`, 'country_code', NEW.`country_code`, 'is_primary', NEW.`is_primary`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_party_address_update_audit` AFTER UPDATE ON `enterprise_core`.`party_address` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','party_address',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'address_type', OLD.`address_type`, 'line1', OLD.`line1`, 'city', OLD.`city`, 'region', OLD.`region`, 'postal_code', OLD.`postal_code`, 'country_code', OLD.`country_code`, 'is_primary', OLD.`is_primary`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'address_type', NEW.`address_type`, 'line1', NEW.`line1`, 'city', NEW.`city`, 'region', NEW.`region`, 'postal_code', NEW.`postal_code`, 'country_code', NEW.`country_code`, 'is_primary', NEW.`is_primary`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_party_address_delete_audit` AFTER DELETE ON `enterprise_core`.`party_address` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','party_address',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'address_type', OLD.`address_type`, 'line1', OLD.`line1`, 'city', OLD.`city`, 'region', OLD.`region`, 'postal_code', OLD.`postal_code`, 'country_code', OLD.`country_code`, 'is_primary', OLD.`is_primary`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `enterprise_core`.`trg_employee_insert_audit` AFTER INSERT ON `enterprise_core`.`employee` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','employee',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'entity_id', NEW.`entity_id`, 'employee_no', NEW.`employee_no`, 'start_date', NEW.`start_date`, 'end_date', NEW.`end_date`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_employee_update_audit` AFTER UPDATE ON `enterprise_core`.`employee` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','employee',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'entity_id', OLD.`entity_id`, 'employee_no', OLD.`employee_no`, 'start_date', OLD.`start_date`, 'end_date', OLD.`end_date`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'entity_id', NEW.`entity_id`, 'employee_no', NEW.`employee_no`, 'start_date', NEW.`start_date`, 'end_date', NEW.`end_date`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_employee_delete_audit` AFTER DELETE ON `enterprise_core`.`employee` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','employee',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'entity_id', OLD.`entity_id`, 'employee_no', OLD.`employee_no`, 'start_date', OLD.`start_date`, 'end_date', OLD.`end_date`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `enterprise_core`.`trg_business_calendar_insert_audit` AFTER INSERT ON `enterprise_core`.`business_calendar` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','business_calendar',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'venue_id', NEW.`venue_id`, 'business_date', NEW.`business_date`, 'is_open', NEW.`is_open`, 'notes', NEW.`notes`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_business_calendar_update_audit` AFTER UPDATE ON `enterprise_core`.`business_calendar` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','business_calendar',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'venue_id', OLD.`venue_id`, 'business_date', OLD.`business_date`, 'is_open', OLD.`is_open`, 'notes', OLD.`notes`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'venue_id', NEW.`venue_id`, 'business_date', NEW.`business_date`, 'is_open', NEW.`is_open`, 'notes', NEW.`notes`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `enterprise_core`.`trg_business_calendar_delete_audit` AFTER DELETE ON `enterprise_core`.`business_calendar` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'enterprise_core','business_calendar',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'venue_id', OLD.`venue_id`, 'business_date', OLD.`business_date`, 'is_open', OLD.`is_open`, 'notes', OLD.`notes`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `identity_security`.`trg_app_user_insert_audit` AFTER INSERT ON `identity_security`.`app_user` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','app_user',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'username', NEW.`username`, 'external_subject', NEW.`external_subject`, 'identity_provider', NEW.`identity_provider`, 'enabled', NEW.`enabled`, 'last_login_at', NEW.`last_login_at`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `identity_security`.`trg_app_user_update_audit` AFTER UPDATE ON `identity_security`.`app_user` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','app_user',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'username', OLD.`username`, 'external_subject', OLD.`external_subject`, 'identity_provider', OLD.`identity_provider`, 'enabled', OLD.`enabled`, 'last_login_at', OLD.`last_login_at`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'username', NEW.`username`, 'external_subject', NEW.`external_subject`, 'identity_provider', NEW.`identity_provider`, 'enabled', NEW.`enabled`, 'last_login_at', NEW.`last_login_at`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `identity_security`.`trg_app_user_delete_audit` AFTER DELETE ON `identity_security`.`app_user` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','app_user',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'username', OLD.`username`, 'external_subject', OLD.`external_subject`, 'identity_provider', OLD.`identity_provider`, 'enabled', OLD.`enabled`, 'last_login_at', OLD.`last_login_at`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `identity_security`.`trg_app_role_insert_audit` AFTER INSERT ON `identity_security`.`app_role` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','app_role',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'code', NEW.`code`, 'description', NEW.`description`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `identity_security`.`trg_app_role_update_audit` AFTER UPDATE ON `identity_security`.`app_role` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','app_role',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'code', OLD.`code`, 'description', OLD.`description`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'code', NEW.`code`, 'description', NEW.`description`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `identity_security`.`trg_app_role_delete_audit` AFTER DELETE ON `identity_security`.`app_role` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','app_role',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'code', OLD.`code`, 'description', OLD.`description`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `identity_security`.`trg_permission_insert_audit` AFTER INSERT ON `identity_security`.`permission` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','permission',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'code', NEW.`code`, 'description', NEW.`description`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `identity_security`.`trg_permission_update_audit` AFTER UPDATE ON `identity_security`.`permission` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','permission',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'code', OLD.`code`, 'description', OLD.`description`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'code', NEW.`code`, 'description', NEW.`description`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `identity_security`.`trg_permission_delete_audit` AFTER DELETE ON `identity_security`.`permission` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','permission',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'code', OLD.`code`, 'description', OLD.`description`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `identity_security`.`trg_role_permission_insert_audit` AFTER INSERT ON `identity_security`.`role_permission` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','role_permission',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'role_id', NEW.`role_id`, 'permission_id', NEW.`permission_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `identity_security`.`trg_role_permission_update_audit` AFTER UPDATE ON `identity_security`.`role_permission` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','role_permission',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'role_id', OLD.`role_id`, 'permission_id', OLD.`permission_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'role_id', NEW.`role_id`, 'permission_id', NEW.`permission_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `identity_security`.`trg_role_permission_delete_audit` AFTER DELETE ON `identity_security`.`role_permission` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','role_permission',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'role_id', OLD.`role_id`, 'permission_id', OLD.`permission_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `identity_security`.`trg_user_role_insert_audit` AFTER INSERT ON `identity_security`.`user_role` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','user_role',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'user_id', NEW.`user_id`, 'role_id', NEW.`role_id`, 'entity_id', NEW.`entity_id`, 'valid_from', NEW.`valid_from`, 'valid_to', NEW.`valid_to`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `identity_security`.`trg_user_role_update_audit` AFTER UPDATE ON `identity_security`.`user_role` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','user_role',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'user_id', OLD.`user_id`, 'role_id', OLD.`role_id`, 'entity_id', OLD.`entity_id`, 'valid_from', OLD.`valid_from`, 'valid_to', OLD.`valid_to`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'user_id', NEW.`user_id`, 'role_id', NEW.`role_id`, 'entity_id', NEW.`entity_id`, 'valid_from', NEW.`valid_from`, 'valid_to', NEW.`valid_to`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `identity_security`.`trg_user_role_delete_audit` AFTER DELETE ON `identity_security`.`user_role` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'identity_security','user_role',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'user_id', OLD.`user_id`, 'role_id', OLD.`role_id`, 'entity_id', OLD.`entity_id`, 'valid_from', OLD.`valid_from`, 'valid_to', OLD.`valid_to`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_insert_audit` AFTER INSERT ON `horse_registry`.`horse` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'registration_no', NEW.`registration_no`, 'registered_name', NEW.`registered_name`, 'birth_date', NEW.`birth_date`, 'sex', NEW.`sex`, 'breed', NEW.`breed`, 'color', NEW.`color`, 'sire_id', NEW.`sire_id`, 'dam_id', NEW.`dam_id`, 'country_of_birth', NEW.`country_of_birth`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_update_audit` AFTER UPDATE ON `horse_registry`.`horse` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'registration_no', OLD.`registration_no`, 'registered_name', OLD.`registered_name`, 'birth_date', OLD.`birth_date`, 'sex', OLD.`sex`, 'breed', OLD.`breed`, 'color', OLD.`color`, 'sire_id', OLD.`sire_id`, 'dam_id', OLD.`dam_id`, 'country_of_birth', OLD.`country_of_birth`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'registration_no', NEW.`registration_no`, 'registered_name', NEW.`registered_name`, 'birth_date', NEW.`birth_date`, 'sex', NEW.`sex`, 'breed', NEW.`breed`, 'color', NEW.`color`, 'sire_id', NEW.`sire_id`, 'dam_id', NEW.`dam_id`, 'country_of_birth', NEW.`country_of_birth`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_delete_audit` AFTER DELETE ON `horse_registry`.`horse` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'registration_no', OLD.`registration_no`, 'registered_name', OLD.`registered_name`, 'birth_date', OLD.`birth_date`, 'sex', OLD.`sex`, 'breed', OLD.`breed`, 'color', OLD.`color`, 'sire_id', OLD.`sire_id`, 'dam_id', OLD.`dam_id`, 'country_of_birth', OLD.`country_of_birth`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_ownership_insert_audit` AFTER INSERT ON `horse_registry`.`horse_ownership` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse_ownership',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'horse_id', NEW.`horse_id`, 'owner_party_id', NEW.`owner_party_id`, 'ownership_pct', NEW.`ownership_pct`, 'effective_from', NEW.`effective_from`, 'effective_to', NEW.`effective_to`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_ownership_update_audit` AFTER UPDATE ON `horse_registry`.`horse_ownership` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse_ownership',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'horse_id', OLD.`horse_id`, 'owner_party_id', OLD.`owner_party_id`, 'ownership_pct', OLD.`ownership_pct`, 'effective_from', OLD.`effective_from`, 'effective_to', OLD.`effective_to`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'horse_id', NEW.`horse_id`, 'owner_party_id', NEW.`owner_party_id`, 'ownership_pct', NEW.`ownership_pct`, 'effective_from', NEW.`effective_from`, 'effective_to', NEW.`effective_to`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_ownership_delete_audit` AFTER DELETE ON `horse_registry`.`horse_ownership` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse_ownership',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'horse_id', OLD.`horse_id`, 'owner_party_id', OLD.`owner_party_id`, 'ownership_pct', OLD.`ownership_pct`, 'effective_from', OLD.`effective_from`, 'effective_to', OLD.`effective_to`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_document_insert_audit` AFTER INSERT ON `horse_registry`.`horse_document` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse_document',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'horse_id', NEW.`horse_id`, 'document_type', NEW.`document_type`, 'storage_uri', NEW.`storage_uri`, 'sha256', NEW.`sha256`, 'verified_at', NEW.`verified_at`, 'expires_on', NEW.`expires_on`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_document_update_audit` AFTER UPDATE ON `horse_registry`.`horse_document` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse_document',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'horse_id', OLD.`horse_id`, 'document_type', OLD.`document_type`, 'storage_uri', OLD.`storage_uri`, 'sha256', OLD.`sha256`, 'verified_at', OLD.`verified_at`, 'expires_on', OLD.`expires_on`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'horse_id', NEW.`horse_id`, 'document_type', NEW.`document_type`, 'storage_uri', NEW.`storage_uri`, 'sha256', NEW.`sha256`, 'verified_at', NEW.`verified_at`, 'expires_on', NEW.`expires_on`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_document_delete_audit` AFTER DELETE ON `horse_registry`.`horse_document` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse_document',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'horse_id', OLD.`horse_id`, 'document_type', OLD.`document_type`, 'storage_uri', OLD.`storage_uri`, 'sha256', OLD.`sha256`, 'verified_at', OLD.`verified_at`, 'expires_on', OLD.`expires_on`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_medical_record_insert_audit` AFTER INSERT ON `horse_registry`.`horse_medical_record` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse_medical_record',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'horse_id', NEW.`horse_id`, 'veterinarian_party_id', NEW.`veterinarian_party_id`, 'recorded_on', NEW.`recorded_on`, 'record_type', NEW.`record_type`, 'notes', NEW.`notes`, 'withdrawal_until', NEW.`withdrawal_until`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_medical_record_update_audit` AFTER UPDATE ON `horse_registry`.`horse_medical_record` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse_medical_record',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'horse_id', OLD.`horse_id`, 'veterinarian_party_id', OLD.`veterinarian_party_id`, 'recorded_on', OLD.`recorded_on`, 'record_type', OLD.`record_type`, 'notes', OLD.`notes`, 'withdrawal_until', OLD.`withdrawal_until`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'horse_id', NEW.`horse_id`, 'veterinarian_party_id', NEW.`veterinarian_party_id`, 'recorded_on', NEW.`recorded_on`, 'record_type', NEW.`record_type`, 'notes', NEW.`notes`, 'withdrawal_until', NEW.`withdrawal_until`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_medical_record_delete_audit` AFTER DELETE ON `horse_registry`.`horse_medical_record` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'horse_registry','horse_medical_record',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'horse_id', OLD.`horse_id`, 'veterinarian_party_id', OLD.`veterinarian_party_id`, 'recorded_on', OLD.`recorded_on`, 'record_type', OLD.`record_type`, 'notes', OLD.`notes`, 'withdrawal_until', OLD.`withdrawal_until`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `racing_participants`.`trg_participant_license_insert_audit` AFTER INSERT ON `racing_participants`.`participant_license` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_participants','participant_license',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'license_type', NEW.`license_type`, 'license_no', NEW.`license_no`, 'issuing_authority', NEW.`issuing_authority`, 'valid_from', NEW.`valid_from`, 'valid_to', NEW.`valid_to`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_participants`.`trg_participant_license_update_audit` AFTER UPDATE ON `racing_participants`.`participant_license` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_participants','participant_license',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'license_type', OLD.`license_type`, 'license_no', OLD.`license_no`, 'issuing_authority', OLD.`issuing_authority`, 'valid_from', OLD.`valid_from`, 'valid_to', OLD.`valid_to`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'license_type', NEW.`license_type`, 'license_no', NEW.`license_no`, 'issuing_authority', NEW.`issuing_authority`, 'valid_from', NEW.`valid_from`, 'valid_to', NEW.`valid_to`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_participants`.`trg_participant_license_delete_audit` AFTER DELETE ON `racing_participants`.`participant_license` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_participants','participant_license',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'license_type', OLD.`license_type`, 'license_no', OLD.`license_no`, 'issuing_authority', OLD.`issuing_authority`, 'valid_from', OLD.`valid_from`, 'valid_to', OLD.`valid_to`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `racing_participants`.`trg_horse_trainer_assignment_insert_audit` AFTER INSERT ON `racing_participants`.`horse_trainer_assignment` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_participants','horse_trainer_assignment',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'horse_id', NEW.`horse_id`, 'trainer_party_id', NEW.`trainer_party_id`, 'start_date', NEW.`start_date`, 'end_date', NEW.`end_date`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_participants`.`trg_horse_trainer_assignment_update_audit` AFTER UPDATE ON `racing_participants`.`horse_trainer_assignment` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_participants','horse_trainer_assignment',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'horse_id', OLD.`horse_id`, 'trainer_party_id', OLD.`trainer_party_id`, 'start_date', OLD.`start_date`, 'end_date', OLD.`end_date`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'horse_id', NEW.`horse_id`, 'trainer_party_id', NEW.`trainer_party_id`, 'start_date', NEW.`start_date`, 'end_date', NEW.`end_date`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_participants`.`trg_horse_trainer_assignment_delete_audit` AFTER DELETE ON `racing_participants`.`horse_trainer_assignment` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_participants','horse_trainer_assignment',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'horse_id', OLD.`horse_id`, 'trainer_party_id', OLD.`trainer_party_id`, 'start_date', OLD.`start_date`, 'end_date', OLD.`end_date`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `racing_participants`.`trg_jockey_contract_insert_audit` AFTER INSERT ON `racing_participants`.`jockey_contract` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_participants','jockey_contract',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'jockey_party_id', NEW.`jockey_party_id`, 'entity_id', NEW.`entity_id`, 'start_date', NEW.`start_date`, 'end_date', NEW.`end_date`, 'base_fee', NEW.`base_fee`, 'currency', NEW.`currency`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_participants`.`trg_jockey_contract_update_audit` AFTER UPDATE ON `racing_participants`.`jockey_contract` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_participants','jockey_contract',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'jockey_party_id', OLD.`jockey_party_id`, 'entity_id', OLD.`entity_id`, 'start_date', OLD.`start_date`, 'end_date', OLD.`end_date`, 'base_fee', OLD.`base_fee`, 'currency', OLD.`currency`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'jockey_party_id', NEW.`jockey_party_id`, 'entity_id', NEW.`entity_id`, 'start_date', NEW.`start_date`, 'end_date', NEW.`end_date`, 'base_fee', NEW.`base_fee`, 'currency', NEW.`currency`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_participants`.`trg_jockey_contract_delete_audit` AFTER DELETE ON `racing_participants`.`jockey_contract` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_participants','jockey_contract',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'jockey_party_id', OLD.`jockey_party_id`, 'entity_id', OLD.`entity_id`, 'start_date', OLD.`start_date`, 'end_date', OLD.`end_date`, 'base_fee', OLD.`base_fee`, 'currency', OLD.`currency`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `racing_operations`.`trg_race_meeting_insert_audit` AFTER INSERT ON `racing_operations`.`race_meeting` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_meeting',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'venue_id', NEW.`venue_id`, 'meeting_code', NEW.`meeting_code`, 'meeting_date', NEW.`meeting_date`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_operations`.`trg_race_meeting_update_audit` AFTER UPDATE ON `racing_operations`.`race_meeting` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_meeting',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'venue_id', OLD.`venue_id`, 'meeting_code', OLD.`meeting_code`, 'meeting_date', OLD.`meeting_date`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'venue_id', NEW.`venue_id`, 'meeting_code', NEW.`meeting_code`, 'meeting_date', NEW.`meeting_date`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_operations`.`trg_race_meeting_delete_audit` AFTER DELETE ON `racing_operations`.`race_meeting` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_meeting',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'venue_id', OLD.`venue_id`, 'meeting_code', OLD.`meeting_code`, 'meeting_date', OLD.`meeting_date`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `racing_operations`.`trg_race_insert_audit` AFTER INSERT ON `racing_operations`.`race` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'meeting_id', NEW.`meeting_id`, 'race_no', NEW.`race_no`, 'race_name', NEW.`race_name`, 'scheduled_start', NEW.`scheduled_start`, 'distance_m', NEW.`distance_m`, 'surface', NEW.`surface`, 'purse_amount', NEW.`purse_amount`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_operations`.`trg_race_update_audit` AFTER UPDATE ON `racing_operations`.`race` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'meeting_id', OLD.`meeting_id`, 'race_no', OLD.`race_no`, 'race_name', OLD.`race_name`, 'scheduled_start', OLD.`scheduled_start`, 'distance_m', OLD.`distance_m`, 'surface', OLD.`surface`, 'purse_amount', OLD.`purse_amount`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'meeting_id', NEW.`meeting_id`, 'race_no', NEW.`race_no`, 'race_name', NEW.`race_name`, 'scheduled_start', NEW.`scheduled_start`, 'distance_m', NEW.`distance_m`, 'surface', NEW.`surface`, 'purse_amount', NEW.`purse_amount`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_operations`.`trg_race_delete_audit` AFTER DELETE ON `racing_operations`.`race` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'meeting_id', OLD.`meeting_id`, 'race_no', OLD.`race_no`, 'race_name', OLD.`race_name`, 'scheduled_start', OLD.`scheduled_start`, 'distance_m', OLD.`distance_m`, 'surface', OLD.`surface`, 'purse_amount', OLD.`purse_amount`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `racing_operations`.`trg_race_entry_insert_audit` AFTER INSERT ON `racing_operations`.`race_entry` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_entry',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'race_id', NEW.`race_id`, 'horse_id', NEW.`horse_id`, 'jockey_party_id', NEW.`jockey_party_id`, 'trainer_party_id', NEW.`trainer_party_id`, 'saddlecloth_no', NEW.`saddlecloth_no`, 'draw_no', NEW.`draw_no`, 'carried_weight_kg', NEW.`carried_weight_kg`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_operations`.`trg_race_entry_update_audit` AFTER UPDATE ON `racing_operations`.`race_entry` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_entry',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'race_id', OLD.`race_id`, 'horse_id', OLD.`horse_id`, 'jockey_party_id', OLD.`jockey_party_id`, 'trainer_party_id', OLD.`trainer_party_id`, 'saddlecloth_no', OLD.`saddlecloth_no`, 'draw_no', OLD.`draw_no`, 'carried_weight_kg', OLD.`carried_weight_kg`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'race_id', NEW.`race_id`, 'horse_id', NEW.`horse_id`, 'jockey_party_id', NEW.`jockey_party_id`, 'trainer_party_id', NEW.`trainer_party_id`, 'saddlecloth_no', NEW.`saddlecloth_no`, 'draw_no', NEW.`draw_no`, 'carried_weight_kg', NEW.`carried_weight_kg`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_operations`.`trg_race_entry_delete_audit` AFTER DELETE ON `racing_operations`.`race_entry` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_entry',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'race_id', OLD.`race_id`, 'horse_id', OLD.`horse_id`, 'jockey_party_id', OLD.`jockey_party_id`, 'trainer_party_id', OLD.`trainer_party_id`, 'saddlecloth_no', OLD.`saddlecloth_no`, 'draw_no', OLD.`draw_no`, 'carried_weight_kg', OLD.`carried_weight_kg`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `racing_operations`.`trg_race_result_insert_audit` AFTER INSERT ON `racing_operations`.`race_result` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_result',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entry_id', NEW.`entry_id`, 'finish_position', NEW.`finish_position`, 'finish_time_ms', NEW.`finish_time_ms`, 'official_at', NEW.`official_at`, 'disqualified', NEW.`disqualified`, 'steward_notes', NEW.`steward_notes`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_operations`.`trg_race_result_update_audit` AFTER UPDATE ON `racing_operations`.`race_result` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_result',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entry_id', OLD.`entry_id`, 'finish_position', OLD.`finish_position`, 'finish_time_ms', OLD.`finish_time_ms`, 'official_at', OLD.`official_at`, 'disqualified', OLD.`disqualified`, 'steward_notes', OLD.`steward_notes`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entry_id', NEW.`entry_id`, 'finish_position', NEW.`finish_position`, 'finish_time_ms', NEW.`finish_time_ms`, 'official_at', NEW.`official_at`, 'disqualified', NEW.`disqualified`, 'steward_notes', NEW.`steward_notes`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_operations`.`trg_race_result_delete_audit` AFTER DELETE ON `racing_operations`.`race_result` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_result',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entry_id', OLD.`entry_id`, 'finish_position', OLD.`finish_position`, 'finish_time_ms', OLD.`finish_time_ms`, 'official_at', OLD.`official_at`, 'disqualified', OLD.`disqualified`, 'steward_notes', OLD.`steward_notes`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `racing_operations`.`trg_race_official_insert_audit` AFTER INSERT ON `racing_operations`.`race_official` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_official',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'race_id', NEW.`race_id`, 'official_party_id', NEW.`official_party_id`, 'role_code', NEW.`role_code`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_operations`.`trg_race_official_update_audit` AFTER UPDATE ON `racing_operations`.`race_official` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_official',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'race_id', OLD.`race_id`, 'official_party_id', OLD.`official_party_id`, 'role_code', OLD.`role_code`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'race_id', NEW.`race_id`, 'official_party_id', NEW.`official_party_id`, 'role_code', NEW.`role_code`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `racing_operations`.`trg_race_official_delete_audit` AFTER DELETE ON `racing_operations`.`race_official` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'racing_operations','race_official',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'race_id', OLD.`race_id`, 'official_party_id', OLD.`official_party_id`, 'role_code', OLD.`role_code`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `wagering`.`trg_betting_pool_insert_audit` AFTER INSERT ON `wagering`.`betting_pool` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','betting_pool',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'race_id', NEW.`race_id`, 'bet_type', NEW.`bet_type`, 'currency', NEW.`currency`, 'takeout_pct', NEW.`takeout_pct`, 'status', NEW.`status`, 'opened_at', NEW.`opened_at`, 'closed_at', NEW.`closed_at`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `wagering`.`trg_betting_pool_update_audit` AFTER UPDATE ON `wagering`.`betting_pool` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','betting_pool',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'race_id', OLD.`race_id`, 'bet_type', OLD.`bet_type`, 'currency', OLD.`currency`, 'takeout_pct', OLD.`takeout_pct`, 'status', OLD.`status`, 'opened_at', OLD.`opened_at`, 'closed_at', OLD.`closed_at`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'race_id', NEW.`race_id`, 'bet_type', NEW.`bet_type`, 'currency', NEW.`currency`, 'takeout_pct', NEW.`takeout_pct`, 'status', NEW.`status`, 'opened_at', NEW.`opened_at`, 'closed_at', NEW.`closed_at`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `wagering`.`trg_betting_pool_delete_audit` AFTER DELETE ON `wagering`.`betting_pool` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','betting_pool',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'race_id', OLD.`race_id`, 'bet_type', OLD.`bet_type`, 'currency', OLD.`currency`, 'takeout_pct', OLD.`takeout_pct`, 'status', OLD.`status`, 'opened_at', OLD.`opened_at`, 'closed_at', OLD.`closed_at`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `wagering`.`trg_wager_ticket_insert_audit` AFTER INSERT ON `wagering`.`wager_ticket` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','wager_ticket',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'pool_id', NEW.`pool_id`, 'ticket_number', NEW.`ticket_number`, 'purchaser_party_id', NEW.`purchaser_party_id`, 'sold_at', NEW.`sold_at`, 'stake_amount', NEW.`stake_amount`, 'currency', NEW.`currency`, 'status', NEW.`status`, 'channel', NEW.`channel`, 'idempotency_key', NEW.`idempotency_key`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `wagering`.`trg_wager_ticket_update_audit` AFTER UPDATE ON `wagering`.`wager_ticket` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','wager_ticket',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'pool_id', OLD.`pool_id`, 'ticket_number', OLD.`ticket_number`, 'purchaser_party_id', OLD.`purchaser_party_id`, 'sold_at', OLD.`sold_at`, 'stake_amount', OLD.`stake_amount`, 'currency', OLD.`currency`, 'status', OLD.`status`, 'channel', OLD.`channel`, 'idempotency_key', OLD.`idempotency_key`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'pool_id', NEW.`pool_id`, 'ticket_number', NEW.`ticket_number`, 'purchaser_party_id', NEW.`purchaser_party_id`, 'sold_at', NEW.`sold_at`, 'stake_amount', NEW.`stake_amount`, 'currency', NEW.`currency`, 'status', NEW.`status`, 'channel', NEW.`channel`, 'idempotency_key', NEW.`idempotency_key`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `wagering`.`trg_wager_ticket_delete_audit` AFTER DELETE ON `wagering`.`wager_ticket` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','wager_ticket',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'pool_id', OLD.`pool_id`, 'ticket_number', OLD.`ticket_number`, 'purchaser_party_id', OLD.`purchaser_party_id`, 'sold_at', OLD.`sold_at`, 'stake_amount', OLD.`stake_amount`, 'currency', OLD.`currency`, 'status', OLD.`status`, 'channel', OLD.`channel`, 'idempotency_key', OLD.`idempotency_key`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `wagering`.`trg_ticket_selection_insert_audit` AFTER INSERT ON `wagering`.`ticket_selection` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','ticket_selection',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'ticket_id', NEW.`ticket_id`, 'leg_no', NEW.`leg_no`, 'selection_order', NEW.`selection_order`, 'entry_id', NEW.`entry_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `wagering`.`trg_ticket_selection_update_audit` AFTER UPDATE ON `wagering`.`ticket_selection` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','ticket_selection',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'ticket_id', OLD.`ticket_id`, 'leg_no', OLD.`leg_no`, 'selection_order', OLD.`selection_order`, 'entry_id', OLD.`entry_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'ticket_id', NEW.`ticket_id`, 'leg_no', NEW.`leg_no`, 'selection_order', NEW.`selection_order`, 'entry_id', NEW.`entry_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `wagering`.`trg_ticket_selection_delete_audit` AFTER DELETE ON `wagering`.`ticket_selection` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','ticket_selection',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'ticket_id', OLD.`ticket_id`, 'leg_no', OLD.`leg_no`, 'selection_order', OLD.`selection_order`, 'entry_id', OLD.`entry_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `wagering`.`trg_pool_settlement_insert_audit` AFTER INSERT ON `wagering`.`pool_settlement` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','pool_settlement',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'pool_id', NEW.`pool_id`, 'gross_handle', NEW.`gross_handle`, 'takeout_amount', NEW.`takeout_amount`, 'net_pool', NEW.`net_pool`, 'settled_at', NEW.`settled_at`, 'settlement_ref', NEW.`settlement_ref`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `wagering`.`trg_pool_settlement_update_audit` AFTER UPDATE ON `wagering`.`pool_settlement` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','pool_settlement',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'pool_id', OLD.`pool_id`, 'gross_handle', OLD.`gross_handle`, 'takeout_amount', OLD.`takeout_amount`, 'net_pool', OLD.`net_pool`, 'settled_at', OLD.`settled_at`, 'settlement_ref', OLD.`settlement_ref`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'pool_id', NEW.`pool_id`, 'gross_handle', NEW.`gross_handle`, 'takeout_amount', NEW.`takeout_amount`, 'net_pool', NEW.`net_pool`, 'settled_at', NEW.`settled_at`, 'settlement_ref', NEW.`settlement_ref`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `wagering`.`trg_pool_settlement_delete_audit` AFTER DELETE ON `wagering`.`pool_settlement` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','pool_settlement',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'pool_id', OLD.`pool_id`, 'gross_handle', OLD.`gross_handle`, 'takeout_amount', OLD.`takeout_amount`, 'net_pool', OLD.`net_pool`, 'settled_at', OLD.`settled_at`, 'settlement_ref', OLD.`settlement_ref`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `wagering`.`trg_winning_dividend_insert_audit` AFTER INSERT ON `wagering`.`winning_dividend` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','winning_dividend',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'pool_settlement_id', NEW.`pool_settlement_id`, 'winning_combination', NEW.`winning_combination`, 'unit_stake', NEW.`unit_stake`, 'dividend_amount', NEW.`dividend_amount`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `wagering`.`trg_winning_dividend_update_audit` AFTER UPDATE ON `wagering`.`winning_dividend` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','winning_dividend',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'pool_settlement_id', OLD.`pool_settlement_id`, 'winning_combination', OLD.`winning_combination`, 'unit_stake', OLD.`unit_stake`, 'dividend_amount', OLD.`dividend_amount`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'pool_settlement_id', NEW.`pool_settlement_id`, 'winning_combination', NEW.`winning_combination`, 'unit_stake', NEW.`unit_stake`, 'dividend_amount', NEW.`dividend_amount`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `wagering`.`trg_winning_dividend_delete_audit` AFTER DELETE ON `wagering`.`winning_dividend` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'wagering','winning_dividend',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'pool_settlement_id', OLD.`pool_settlement_id`, 'winning_combination', OLD.`winning_combination`, 'unit_stake', OLD.`unit_stake`, 'dividend_amount', OLD.`dividend_amount`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_schedule_insert_audit` AFTER INSERT ON `prizes_settlement`.`prize_schedule` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'prizes_settlement','prize_schedule',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'race_id', NEW.`race_id`, 'finish_position', NEW.`finish_position`, 'prize_amount', NEW.`prize_amount`, 'currency', NEW.`currency`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_schedule_update_audit` AFTER UPDATE ON `prizes_settlement`.`prize_schedule` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'prizes_settlement','prize_schedule',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'race_id', OLD.`race_id`, 'finish_position', OLD.`finish_position`, 'prize_amount', OLD.`prize_amount`, 'currency', OLD.`currency`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'race_id', NEW.`race_id`, 'finish_position', NEW.`finish_position`, 'prize_amount', NEW.`prize_amount`, 'currency', NEW.`currency`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_schedule_delete_audit` AFTER DELETE ON `prizes_settlement`.`prize_schedule` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'prizes_settlement','prize_schedule',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'race_id', OLD.`race_id`, 'finish_position', OLD.`finish_position`, 'prize_amount', OLD.`prize_amount`, 'currency', OLD.`currency`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_award_insert_audit` AFTER INSERT ON `prizes_settlement`.`prize_award` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'prizes_settlement','prize_award',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'result_id', NEW.`result_id`, 'beneficiary_party_id', NEW.`beneficiary_party_id`, 'award_type', NEW.`award_type`, 'gross_amount', NEW.`gross_amount`, 'withholding_amount', NEW.`withholding_amount`, 'net_amount', NEW.`net_amount`, 'currency', NEW.`currency`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_award_update_audit` AFTER UPDATE ON `prizes_settlement`.`prize_award` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'prizes_settlement','prize_award',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'result_id', OLD.`result_id`, 'beneficiary_party_id', OLD.`beneficiary_party_id`, 'award_type', OLD.`award_type`, 'gross_amount', OLD.`gross_amount`, 'withholding_amount', OLD.`withholding_amount`, 'net_amount', OLD.`net_amount`, 'currency', OLD.`currency`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'result_id', NEW.`result_id`, 'beneficiary_party_id', NEW.`beneficiary_party_id`, 'award_type', NEW.`award_type`, 'gross_amount', NEW.`gross_amount`, 'withholding_amount', NEW.`withholding_amount`, 'net_amount', NEW.`net_amount`, 'currency', NEW.`currency`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `prizes_settlement`.`trg_prize_award_delete_audit` AFTER DELETE ON `prizes_settlement`.`prize_award` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'prizes_settlement','prize_award',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'result_id', OLD.`result_id`, 'beneficiary_party_id', OLD.`beneficiary_party_id`, 'award_type', OLD.`award_type`, 'gross_amount', OLD.`gross_amount`, 'withholding_amount', OLD.`withholding_amount`, 'net_amount', OLD.`net_amount`, 'currency', OLD.`currency`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `prizes_settlement`.`trg_ticket_payout_insert_audit` AFTER INSERT ON `prizes_settlement`.`ticket_payout` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'prizes_settlement','ticket_payout',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'ticket_id', NEW.`ticket_id`, 'beneficiary_party_id', NEW.`beneficiary_party_id`, 'gross_amount', NEW.`gross_amount`, 'tax_withheld', NEW.`tax_withheld`, 'paid_amount', NEW.`paid_amount`, 'paid_at', NEW.`paid_at`, 'payment_reference', NEW.`payment_reference`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `prizes_settlement`.`trg_ticket_payout_update_audit` AFTER UPDATE ON `prizes_settlement`.`ticket_payout` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'prizes_settlement','ticket_payout',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'ticket_id', OLD.`ticket_id`, 'beneficiary_party_id', OLD.`beneficiary_party_id`, 'gross_amount', OLD.`gross_amount`, 'tax_withheld', OLD.`tax_withheld`, 'paid_amount', OLD.`paid_amount`, 'paid_at', OLD.`paid_at`, 'payment_reference', OLD.`payment_reference`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'ticket_id', NEW.`ticket_id`, 'beneficiary_party_id', NEW.`beneficiary_party_id`, 'gross_amount', NEW.`gross_amount`, 'tax_withheld', NEW.`tax_withheld`, 'paid_amount', NEW.`paid_amount`, 'paid_at', NEW.`paid_at`, 'payment_reference', NEW.`payment_reference`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `prizes_settlement`.`trg_ticket_payout_delete_audit` AFTER DELETE ON `prizes_settlement`.`ticket_payout` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'prizes_settlement','ticket_payout',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'ticket_id', OLD.`ticket_id`, 'beneficiary_party_id', OLD.`beneficiary_party_id`, 'gross_amount', OLD.`gross_amount`, 'tax_withheld', OLD.`tax_withheld`, 'paid_amount', OLD.`paid_amount`, 'paid_at', OLD.`paid_at`, 'payment_reference', OLD.`payment_reference`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `membership`.`trg_membership_plan_insert_audit` AFTER INSERT ON `membership`.`membership_plan` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','membership_plan',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'code', NEW.`code`, 'name', NEW.`name`, 'annual_fee', NEW.`annual_fee`, 'currency', NEW.`currency`, 'max_guests', NEW.`max_guests`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `membership`.`trg_membership_plan_update_audit` AFTER UPDATE ON `membership`.`membership_plan` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','membership_plan',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'code', OLD.`code`, 'name', OLD.`name`, 'annual_fee', OLD.`annual_fee`, 'currency', OLD.`currency`, 'max_guests', OLD.`max_guests`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'code', NEW.`code`, 'name', NEW.`name`, 'annual_fee', NEW.`annual_fee`, 'currency', NEW.`currency`, 'max_guests', NEW.`max_guests`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `membership`.`trg_membership_plan_delete_audit` AFTER DELETE ON `membership`.`membership_plan` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','membership_plan',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'code', OLD.`code`, 'name', OLD.`name`, 'annual_fee', OLD.`annual_fee`, 'currency', OLD.`currency`, 'max_guests', OLD.`max_guests`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `membership`.`trg_club_member_insert_audit` AFTER INSERT ON `membership`.`club_member` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','club_member',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'plan_id', NEW.`plan_id`, 'member_number', NEW.`member_number`, 'joined_on', NEW.`joined_on`, 'expires_on', NEW.`expires_on`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `membership`.`trg_club_member_update_audit` AFTER UPDATE ON `membership`.`club_member` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','club_member',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'plan_id', OLD.`plan_id`, 'member_number', OLD.`member_number`, 'joined_on', OLD.`joined_on`, 'expires_on', OLD.`expires_on`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'plan_id', NEW.`plan_id`, 'member_number', NEW.`member_number`, 'joined_on', NEW.`joined_on`, 'expires_on', NEW.`expires_on`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `membership`.`trg_club_member_delete_audit` AFTER DELETE ON `membership`.`club_member` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','club_member',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'plan_id', OLD.`plan_id`, 'member_number', OLD.`member_number`, 'joined_on', OLD.`joined_on`, 'expires_on', OLD.`expires_on`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `membership`.`trg_member_dependent_insert_audit` AFTER INSERT ON `membership`.`member_dependent` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','member_dependent',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'member_id', NEW.`member_id`, 'dependent_party_id', NEW.`dependent_party_id`, 'relationship', NEW.`relationship`, 'access_until', NEW.`access_until`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `membership`.`trg_member_dependent_update_audit` AFTER UPDATE ON `membership`.`member_dependent` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','member_dependent',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'member_id', OLD.`member_id`, 'dependent_party_id', OLD.`dependent_party_id`, 'relationship', OLD.`relationship`, 'access_until', OLD.`access_until`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'member_id', NEW.`member_id`, 'dependent_party_id', NEW.`dependent_party_id`, 'relationship', NEW.`relationship`, 'access_until', NEW.`access_until`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `membership`.`trg_member_dependent_delete_audit` AFTER DELETE ON `membership`.`member_dependent` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','member_dependent',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'member_id', OLD.`member_id`, 'dependent_party_id', OLD.`dependent_party_id`, 'relationship', OLD.`relationship`, 'access_until', OLD.`access_until`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `membership`.`trg_membership_renewal_insert_audit` AFTER INSERT ON `membership`.`membership_renewal` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','membership_renewal',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'member_id', NEW.`member_id`, 'period_start', NEW.`period_start`, 'period_end', NEW.`period_end`, 'fee_amount', NEW.`fee_amount`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `membership`.`trg_membership_renewal_update_audit` AFTER UPDATE ON `membership`.`membership_renewal` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','membership_renewal',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'member_id', OLD.`member_id`, 'period_start', OLD.`period_start`, 'period_end', OLD.`period_end`, 'fee_amount', OLD.`fee_amount`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'member_id', NEW.`member_id`, 'period_start', NEW.`period_start`, 'period_end', NEW.`period_end`, 'fee_amount', NEW.`fee_amount`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `membership`.`trg_membership_renewal_delete_audit` AFTER DELETE ON `membership`.`membership_renewal` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'membership','membership_renewal',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'member_id', OLD.`member_id`, 'period_start', OLD.`period_start`, 'period_end', OLD.`period_end`, 'fee_amount', OLD.`fee_amount`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `hospitality`.`trg_outlet_insert_audit` AFTER INSERT ON `hospitality`.`outlet` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','outlet',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'venue_id', NEW.`venue_id`, 'code', NEW.`code`, 'name', NEW.`name`, 'outlet_type', NEW.`outlet_type`, 'capacity', NEW.`capacity`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_outlet_update_audit` AFTER UPDATE ON `hospitality`.`outlet` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','outlet',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'venue_id', OLD.`venue_id`, 'code', OLD.`code`, 'name', OLD.`name`, 'outlet_type', OLD.`outlet_type`, 'capacity', OLD.`capacity`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'venue_id', NEW.`venue_id`, 'code', NEW.`code`, 'name', NEW.`name`, 'outlet_type', NEW.`outlet_type`, 'capacity', NEW.`capacity`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_outlet_delete_audit` AFTER DELETE ON `hospitality`.`outlet` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','outlet',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'venue_id', OLD.`venue_id`, 'code', OLD.`code`, 'name', OLD.`name`, 'outlet_type', OLD.`outlet_type`, 'capacity', OLD.`capacity`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `hospitality`.`trg_dining_table_insert_audit` AFTER INSERT ON `hospitality`.`dining_table` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','dining_table',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'outlet_id', NEW.`outlet_id`, 'table_code', NEW.`table_code`, 'seat_count', NEW.`seat_count`, 'active', NEW.`active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_dining_table_update_audit` AFTER UPDATE ON `hospitality`.`dining_table` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','dining_table',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'outlet_id', OLD.`outlet_id`, 'table_code', OLD.`table_code`, 'seat_count', OLD.`seat_count`, 'active', OLD.`active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'outlet_id', NEW.`outlet_id`, 'table_code', NEW.`table_code`, 'seat_count', NEW.`seat_count`, 'active', NEW.`active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_dining_table_delete_audit` AFTER DELETE ON `hospitality`.`dining_table` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','dining_table',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'outlet_id', OLD.`outlet_id`, 'table_code', OLD.`table_code`, 'seat_count', OLD.`seat_count`, 'active', OLD.`active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `hospitality`.`trg_reservation_insert_audit` AFTER INSERT ON `hospitality`.`reservation` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','reservation',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'outlet_id', NEW.`outlet_id`, 'table_id', NEW.`table_id`, 'member_id', NEW.`member_id`, 'guest_party_id', NEW.`guest_party_id`, 'reservation_start', NEW.`reservation_start`, 'reservation_end', NEW.`reservation_end`, 'party_size', NEW.`party_size`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_reservation_update_audit` AFTER UPDATE ON `hospitality`.`reservation` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','reservation',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'outlet_id', OLD.`outlet_id`, 'table_id', OLD.`table_id`, 'member_id', OLD.`member_id`, 'guest_party_id', OLD.`guest_party_id`, 'reservation_start', OLD.`reservation_start`, 'reservation_end', OLD.`reservation_end`, 'party_size', OLD.`party_size`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'outlet_id', NEW.`outlet_id`, 'table_id', NEW.`table_id`, 'member_id', NEW.`member_id`, 'guest_party_id', NEW.`guest_party_id`, 'reservation_start', NEW.`reservation_start`, 'reservation_end', NEW.`reservation_end`, 'party_size', NEW.`party_size`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_reservation_delete_audit` AFTER DELETE ON `hospitality`.`reservation` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','reservation',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'outlet_id', OLD.`outlet_id`, 'table_id', OLD.`table_id`, 'member_id', OLD.`member_id`, 'guest_party_id', OLD.`guest_party_id`, 'reservation_start', OLD.`reservation_start`, 'reservation_end', OLD.`reservation_end`, 'party_size', OLD.`party_size`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `hospitality`.`trg_menu_item_insert_audit` AFTER INSERT ON `hospitality`.`menu_item` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','menu_item',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'outlet_id', NEW.`outlet_id`, 'sku', NEW.`sku`, 'name', NEW.`name`, 'price', NEW.`price`, 'tax_code', NEW.`tax_code`, 'active', NEW.`active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_menu_item_update_audit` AFTER UPDATE ON `hospitality`.`menu_item` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','menu_item',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'outlet_id', OLD.`outlet_id`, 'sku', OLD.`sku`, 'name', OLD.`name`, 'price', OLD.`price`, 'tax_code', OLD.`tax_code`, 'active', OLD.`active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'outlet_id', NEW.`outlet_id`, 'sku', NEW.`sku`, 'name', NEW.`name`, 'price', NEW.`price`, 'tax_code', NEW.`tax_code`, 'active', NEW.`active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_menu_item_delete_audit` AFTER DELETE ON `hospitality`.`menu_item` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','menu_item',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'outlet_id', OLD.`outlet_id`, 'sku', OLD.`sku`, 'name', OLD.`name`, 'price', OLD.`price`, 'tax_code', OLD.`tax_code`, 'active', OLD.`active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_insert_audit` AFTER INSERT ON `hospitality`.`pos_order` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','pos_order',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'outlet_id', NEW.`outlet_id`, 'reservation_id', NEW.`reservation_id`, 'member_id', NEW.`member_id`, 'order_number', NEW.`order_number`, 'ordered_at', NEW.`ordered_at`, 'status', NEW.`status`, 'currency', NEW.`currency`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_update_audit` AFTER UPDATE ON `hospitality`.`pos_order` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','pos_order',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'outlet_id', OLD.`outlet_id`, 'reservation_id', OLD.`reservation_id`, 'member_id', OLD.`member_id`, 'order_number', OLD.`order_number`, 'ordered_at', OLD.`ordered_at`, 'status', OLD.`status`, 'currency', OLD.`currency`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'outlet_id', NEW.`outlet_id`, 'reservation_id', NEW.`reservation_id`, 'member_id', NEW.`member_id`, 'order_number', NEW.`order_number`, 'ordered_at', NEW.`ordered_at`, 'status', NEW.`status`, 'currency', NEW.`currency`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_delete_audit` AFTER DELETE ON `hospitality`.`pos_order` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','pos_order',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'outlet_id', OLD.`outlet_id`, 'reservation_id', OLD.`reservation_id`, 'member_id', OLD.`member_id`, 'order_number', OLD.`order_number`, 'ordered_at', OLD.`ordered_at`, 'status', OLD.`status`, 'currency', OLD.`currency`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_line_insert_audit` AFTER INSERT ON `hospitality`.`pos_order_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','pos_order_line',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'order_id', NEW.`order_id`, 'menu_item_id', NEW.`menu_item_id`, 'quantity', NEW.`quantity`, 'unit_price', NEW.`unit_price`, 'tax_amount', NEW.`tax_amount`, 'line_total', NEW.`line_total`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_line_update_audit` AFTER UPDATE ON `hospitality`.`pos_order_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','pos_order_line',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'order_id', OLD.`order_id`, 'menu_item_id', OLD.`menu_item_id`, 'quantity', OLD.`quantity`, 'unit_price', OLD.`unit_price`, 'tax_amount', OLD.`tax_amount`, 'line_total', OLD.`line_total`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'order_id', NEW.`order_id`, 'menu_item_id', NEW.`menu_item_id`, 'quantity', NEW.`quantity`, 'unit_price', NEW.`unit_price`, 'tax_amount', NEW.`tax_amount`, 'line_total', NEW.`line_total`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_pos_order_line_delete_audit` AFTER DELETE ON `hospitality`.`pos_order_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','pos_order_line',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'order_id', OLD.`order_id`, 'menu_item_id', OLD.`menu_item_id`, 'quantity', OLD.`quantity`, 'unit_price', OLD.`unit_price`, 'tax_amount', OLD.`tax_amount`, 'line_total', OLD.`line_total`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `hospitality`.`trg_club_event_insert_audit` AFTER INSERT ON `hospitality`.`club_event` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','club_event',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'outlet_id', NEW.`outlet_id`, 'event_code', NEW.`event_code`, 'title', NEW.`title`, 'start_at', NEW.`start_at`, 'end_at', NEW.`end_at`, 'capacity', NEW.`capacity`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_club_event_update_audit` AFTER UPDATE ON `hospitality`.`club_event` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','club_event',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'outlet_id', OLD.`outlet_id`, 'event_code', OLD.`event_code`, 'title', OLD.`title`, 'start_at', OLD.`start_at`, 'end_at', OLD.`end_at`, 'capacity', OLD.`capacity`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'outlet_id', NEW.`outlet_id`, 'event_code', NEW.`event_code`, 'title', NEW.`title`, 'start_at', NEW.`start_at`, 'end_at', NEW.`end_at`, 'capacity', NEW.`capacity`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_club_event_delete_audit` AFTER DELETE ON `hospitality`.`club_event` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','club_event',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'outlet_id', OLD.`outlet_id`, 'event_code', OLD.`event_code`, 'title', OLD.`title`, 'start_at', OLD.`start_at`, 'end_at', OLD.`end_at`, 'capacity', OLD.`capacity`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `hospitality`.`trg_event_booking_insert_audit` AFTER INSERT ON `hospitality`.`event_booking` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','event_booking',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'event_id', NEW.`event_id`, 'member_id', NEW.`member_id`, 'party_id', NEW.`party_id`, 'attendees', NEW.`attendees`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_event_booking_update_audit` AFTER UPDATE ON `hospitality`.`event_booking` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','event_booking',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'event_id', OLD.`event_id`, 'member_id', OLD.`member_id`, 'party_id', OLD.`party_id`, 'attendees', OLD.`attendees`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'event_id', NEW.`event_id`, 'member_id', NEW.`member_id`, 'party_id', NEW.`party_id`, 'attendees', NEW.`attendees`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `hospitality`.`trg_event_booking_delete_audit` AFTER DELETE ON `hospitality`.`event_booking` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'hospitality','event_booking',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'event_id', OLD.`event_id`, 'member_id', OLD.`member_id`, 'party_id', OLD.`party_id`, 'attendees', OLD.`attendees`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `inventory`.`trg_item_category_insert_audit` AFTER INSERT ON `inventory`.`item_category` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','item_category',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'code', NEW.`code`, 'name', NEW.`name`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `inventory`.`trg_item_category_update_audit` AFTER UPDATE ON `inventory`.`item_category` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','item_category',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'code', OLD.`code`, 'name', OLD.`name`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'code', NEW.`code`, 'name', NEW.`name`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `inventory`.`trg_item_category_delete_audit` AFTER DELETE ON `inventory`.`item_category` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','item_category',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'code', OLD.`code`, 'name', OLD.`name`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `inventory`.`trg_inventory_item_insert_audit` AFTER INSERT ON `inventory`.`inventory_item` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','inventory_item',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'category_id', NEW.`category_id`, 'sku', NEW.`sku`, 'description', NEW.`description`, 'uom', NEW.`uom`, 'standard_cost', NEW.`standard_cost`, 'reorder_point', NEW.`reorder_point`, 'is_active', NEW.`is_active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `inventory`.`trg_inventory_item_update_audit` AFTER UPDATE ON `inventory`.`inventory_item` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','inventory_item',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'category_id', OLD.`category_id`, 'sku', OLD.`sku`, 'description', OLD.`description`, 'uom', OLD.`uom`, 'standard_cost', OLD.`standard_cost`, 'reorder_point', OLD.`reorder_point`, 'is_active', OLD.`is_active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'category_id', NEW.`category_id`, 'sku', NEW.`sku`, 'description', NEW.`description`, 'uom', NEW.`uom`, 'standard_cost', NEW.`standard_cost`, 'reorder_point', NEW.`reorder_point`, 'is_active', NEW.`is_active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `inventory`.`trg_inventory_item_delete_audit` AFTER DELETE ON `inventory`.`inventory_item` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','inventory_item',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'category_id', OLD.`category_id`, 'sku', OLD.`sku`, 'description', OLD.`description`, 'uom', OLD.`uom`, 'standard_cost', OLD.`standard_cost`, 'reorder_point', OLD.`reorder_point`, 'is_active', OLD.`is_active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `inventory`.`trg_stock_location_insert_audit` AFTER INSERT ON `inventory`.`stock_location` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','stock_location',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'venue_id', NEW.`venue_id`, 'code', NEW.`code`, 'name', NEW.`name`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `inventory`.`trg_stock_location_update_audit` AFTER UPDATE ON `inventory`.`stock_location` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','stock_location',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'venue_id', OLD.`venue_id`, 'code', OLD.`code`, 'name', OLD.`name`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'venue_id', NEW.`venue_id`, 'code', NEW.`code`, 'name', NEW.`name`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `inventory`.`trg_stock_location_delete_audit` AFTER DELETE ON `inventory`.`stock_location` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','stock_location',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'venue_id', OLD.`venue_id`, 'code', OLD.`code`, 'name', OLD.`name`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `inventory`.`trg_stock_lot_insert_audit` AFTER INSERT ON `inventory`.`stock_lot` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','stock_lot',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'item_id', NEW.`item_id`, 'lot_number', NEW.`lot_number`, 'expires_on', NEW.`expires_on`, 'unit_cost', NEW.`unit_cost`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `inventory`.`trg_stock_lot_update_audit` AFTER UPDATE ON `inventory`.`stock_lot` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','stock_lot',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'item_id', OLD.`item_id`, 'lot_number', OLD.`lot_number`, 'expires_on', OLD.`expires_on`, 'unit_cost', OLD.`unit_cost`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'item_id', NEW.`item_id`, 'lot_number', NEW.`lot_number`, 'expires_on', NEW.`expires_on`, 'unit_cost', NEW.`unit_cost`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `inventory`.`trg_stock_lot_delete_audit` AFTER DELETE ON `inventory`.`stock_lot` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','stock_lot',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'item_id', OLD.`item_id`, 'lot_number', OLD.`lot_number`, 'expires_on', OLD.`expires_on`, 'unit_cost', OLD.`unit_cost`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `inventory`.`trg_stock_movement_insert_audit` AFTER INSERT ON `inventory`.`stock_movement` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','stock_movement',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'item_id', NEW.`item_id`, 'lot_id', NEW.`lot_id`, 'from_location_id', NEW.`from_location_id`, 'to_location_id', NEW.`to_location_id`, 'movement_type', NEW.`movement_type`, 'quantity', NEW.`quantity`, 'reference_type', NEW.`reference_type`, 'reference_id', NEW.`reference_id`, 'moved_at', NEW.`moved_at`, 'unit_cost', NEW.`unit_cost`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `inventory`.`trg_stock_movement_update_audit` AFTER UPDATE ON `inventory`.`stock_movement` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','stock_movement',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'item_id', OLD.`item_id`, 'lot_id', OLD.`lot_id`, 'from_location_id', OLD.`from_location_id`, 'to_location_id', OLD.`to_location_id`, 'movement_type', OLD.`movement_type`, 'quantity', OLD.`quantity`, 'reference_type', OLD.`reference_type`, 'reference_id', OLD.`reference_id`, 'moved_at', OLD.`moved_at`, 'unit_cost', OLD.`unit_cost`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'item_id', NEW.`item_id`, 'lot_id', NEW.`lot_id`, 'from_location_id', NEW.`from_location_id`, 'to_location_id', NEW.`to_location_id`, 'movement_type', NEW.`movement_type`, 'quantity', NEW.`quantity`, 'reference_type', NEW.`reference_type`, 'reference_id', NEW.`reference_id`, 'moved_at', NEW.`moved_at`, 'unit_cost', NEW.`unit_cost`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `inventory`.`trg_stock_movement_delete_audit` AFTER DELETE ON `inventory`.`stock_movement` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'inventory','stock_movement',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'item_id', OLD.`item_id`, 'lot_id', OLD.`lot_id`, 'from_location_id', OLD.`from_location_id`, 'to_location_id', OLD.`to_location_id`, 'movement_type', OLD.`movement_type`, 'quantity', OLD.`quantity`, 'reference_type', OLD.`reference_type`, 'reference_id', OLD.`reference_id`, 'moved_at', OLD.`moved_at`, 'unit_cost', OLD.`unit_cost`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `procurement`.`trg_supplier_insert_audit` AFTER INSERT ON `procurement`.`supplier` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','supplier',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'supplier_code', NEW.`supplier_code`, 'payment_terms_days', NEW.`payment_terms_days`, 'tax_identifier', NEW.`tax_identifier`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_supplier_update_audit` AFTER UPDATE ON `procurement`.`supplier` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','supplier',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'supplier_code', OLD.`supplier_code`, 'payment_terms_days', OLD.`payment_terms_days`, 'tax_identifier', OLD.`tax_identifier`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'party_id', NEW.`party_id`, 'supplier_code', NEW.`supplier_code`, 'payment_terms_days', NEW.`payment_terms_days`, 'tax_identifier', NEW.`tax_identifier`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_supplier_delete_audit` AFTER DELETE ON `procurement`.`supplier` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','supplier',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'party_id', OLD.`party_id`, 'supplier_code', OLD.`supplier_code`, 'payment_terms_days', OLD.`payment_terms_days`, 'tax_identifier', OLD.`tax_identifier`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_insert_audit` AFTER INSERT ON `procurement`.`purchase_requisition` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_requisition',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'requester_party_id', NEW.`requester_party_id`, 'requisition_no', NEW.`requisition_no`, 'requested_on', NEW.`requested_on`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_update_audit` AFTER UPDATE ON `procurement`.`purchase_requisition` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_requisition',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'requester_party_id', OLD.`requester_party_id`, 'requisition_no', OLD.`requisition_no`, 'requested_on', OLD.`requested_on`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'requester_party_id', NEW.`requester_party_id`, 'requisition_no', NEW.`requisition_no`, 'requested_on', NEW.`requested_on`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_purchase_requisition_delete_audit` AFTER DELETE ON `procurement`.`purchase_requisition` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_requisition',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'requester_party_id', OLD.`requester_party_id`, 'requisition_no', OLD.`requisition_no`, 'requested_on', OLD.`requested_on`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_insert_audit` AFTER INSERT ON `procurement`.`purchase_order` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_order',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'supplier_id', NEW.`supplier_id`, 'requisition_id', NEW.`requisition_id`, 'po_number', NEW.`po_number`, 'ordered_on', NEW.`ordered_on`, 'currency', NEW.`currency`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_update_audit` AFTER UPDATE ON `procurement`.`purchase_order` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_order',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'supplier_id', OLD.`supplier_id`, 'requisition_id', OLD.`requisition_id`, 'po_number', OLD.`po_number`, 'ordered_on', OLD.`ordered_on`, 'currency', OLD.`currency`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'supplier_id', NEW.`supplier_id`, 'requisition_id', NEW.`requisition_id`, 'po_number', NEW.`po_number`, 'ordered_on', NEW.`ordered_on`, 'currency', NEW.`currency`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_delete_audit` AFTER DELETE ON `procurement`.`purchase_order` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_order',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'supplier_id', OLD.`supplier_id`, 'requisition_id', OLD.`requisition_id`, 'po_number', OLD.`po_number`, 'ordered_on', OLD.`ordered_on`, 'currency', OLD.`currency`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_line_insert_audit` AFTER INSERT ON `procurement`.`purchase_order_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_order_line',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'po_id', NEW.`po_id`, 'line_no', NEW.`line_no`, 'item_id', NEW.`item_id`, 'ordered_qty', NEW.`ordered_qty`, 'unit_price', NEW.`unit_price`, 'received_qty', NEW.`received_qty`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_line_update_audit` AFTER UPDATE ON `procurement`.`purchase_order_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_order_line',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'po_id', OLD.`po_id`, 'line_no', OLD.`line_no`, 'item_id', OLD.`item_id`, 'ordered_qty', OLD.`ordered_qty`, 'unit_price', OLD.`unit_price`, 'received_qty', OLD.`received_qty`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'po_id', NEW.`po_id`, 'line_no', NEW.`line_no`, 'item_id', NEW.`item_id`, 'ordered_qty', NEW.`ordered_qty`, 'unit_price', NEW.`unit_price`, 'received_qty', NEW.`received_qty`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_purchase_order_line_delete_audit` AFTER DELETE ON `procurement`.`purchase_order_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','purchase_order_line',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'po_id', OLD.`po_id`, 'line_no', OLD.`line_no`, 'item_id', OLD.`item_id`, 'ordered_qty', OLD.`ordered_qty`, 'unit_price', OLD.`unit_price`, 'received_qty', OLD.`received_qty`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_insert_audit` AFTER INSERT ON `procurement`.`goods_receipt` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','goods_receipt',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'po_id', NEW.`po_id`, 'receipt_number', NEW.`receipt_number`, 'received_at', NEW.`received_at`, 'received_by_party_id', NEW.`received_by_party_id`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_update_audit` AFTER UPDATE ON `procurement`.`goods_receipt` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','goods_receipt',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'po_id', OLD.`po_id`, 'receipt_number', OLD.`receipt_number`, 'received_at', OLD.`received_at`, 'received_by_party_id', OLD.`received_by_party_id`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'po_id', NEW.`po_id`, 'receipt_number', NEW.`receipt_number`, 'received_at', NEW.`received_at`, 'received_by_party_id', NEW.`received_by_party_id`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_delete_audit` AFTER DELETE ON `procurement`.`goods_receipt` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','goods_receipt',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'po_id', OLD.`po_id`, 'receipt_number', OLD.`receipt_number`, 'received_at', OLD.`received_at`, 'received_by_party_id', OLD.`received_by_party_id`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_line_insert_audit` AFTER INSERT ON `procurement`.`goods_receipt_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','goods_receipt_line',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'receipt_id', NEW.`receipt_id`, 'po_line_id', NEW.`po_line_id`, 'stock_location_id', NEW.`stock_location_id`, 'received_qty', NEW.`received_qty`, 'accepted_qty', NEW.`accepted_qty`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_line_update_audit` AFTER UPDATE ON `procurement`.`goods_receipt_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','goods_receipt_line',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'receipt_id', OLD.`receipt_id`, 'po_line_id', OLD.`po_line_id`, 'stock_location_id', OLD.`stock_location_id`, 'received_qty', OLD.`received_qty`, 'accepted_qty', OLD.`accepted_qty`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'receipt_id', NEW.`receipt_id`, 'po_line_id', NEW.`po_line_id`, 'stock_location_id', NEW.`stock_location_id`, 'received_qty', NEW.`received_qty`, 'accepted_qty', NEW.`accepted_qty`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `procurement`.`trg_goods_receipt_line_delete_audit` AFTER DELETE ON `procurement`.`goods_receipt_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'procurement','goods_receipt_line',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'receipt_id', OLD.`receipt_id`, 'po_line_id', OLD.`po_line_id`, 'stock_location_id', OLD.`stock_location_id`, 'received_qty', OLD.`received_qty`, 'accepted_qty', OLD.`accepted_qty`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_gl`.`trg_fiscal_period_insert_audit` AFTER INSERT ON `financial_gl`.`fiscal_period` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','fiscal_period',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'period_code', NEW.`period_code`, 'start_date', NEW.`start_date`, 'end_date', NEW.`end_date`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_gl`.`trg_fiscal_period_update_audit` AFTER UPDATE ON `financial_gl`.`fiscal_period` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','fiscal_period',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'period_code', OLD.`period_code`, 'start_date', OLD.`start_date`, 'end_date', OLD.`end_date`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'period_code', NEW.`period_code`, 'start_date', NEW.`start_date`, 'end_date', NEW.`end_date`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_gl`.`trg_fiscal_period_delete_audit` AFTER DELETE ON `financial_gl`.`fiscal_period` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','fiscal_period',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'period_code', OLD.`period_code`, 'start_date', OLD.`start_date`, 'end_date', OLD.`end_date`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_gl`.`trg_gl_account_insert_audit` AFTER INSERT ON `financial_gl`.`gl_account` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','gl_account',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'account_code', NEW.`account_code`, 'name', NEW.`name`, 'account_type', NEW.`account_type`, 'parent_account_id', NEW.`parent_account_id`, 'allow_posting', NEW.`allow_posting`, 'active', NEW.`active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_gl`.`trg_gl_account_update_audit` AFTER UPDATE ON `financial_gl`.`gl_account` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','gl_account',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'account_code', OLD.`account_code`, 'name', OLD.`name`, 'account_type', OLD.`account_type`, 'parent_account_id', OLD.`parent_account_id`, 'allow_posting', OLD.`allow_posting`, 'active', OLD.`active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'account_code', NEW.`account_code`, 'name', NEW.`name`, 'account_type', NEW.`account_type`, 'parent_account_id', NEW.`parent_account_id`, 'allow_posting', NEW.`allow_posting`, 'active', NEW.`active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_gl`.`trg_gl_account_delete_audit` AFTER DELETE ON `financial_gl`.`gl_account` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','gl_account',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'account_code', OLD.`account_code`, 'name', OLD.`name`, 'account_type', OLD.`account_type`, 'parent_account_id', OLD.`parent_account_id`, 'allow_posting', OLD.`allow_posting`, 'active', OLD.`active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_gl`.`trg_journal_insert_audit` AFTER INSERT ON `financial_gl`.`journal` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','journal',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'period_id', NEW.`period_id`, 'journal_no', NEW.`journal_no`, 'journal_date', NEW.`journal_date`, 'currency', NEW.`currency`, 'source_module', NEW.`source_module`, 'source_reference', NEW.`source_reference`, 'status', NEW.`status`, 'posted_at', NEW.`posted_at`, 'reversal_of_id', NEW.`reversal_of_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_gl`.`trg_journal_update_audit` AFTER UPDATE ON `financial_gl`.`journal` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','journal',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'period_id', OLD.`period_id`, 'journal_no', OLD.`journal_no`, 'journal_date', OLD.`journal_date`, 'currency', OLD.`currency`, 'source_module', OLD.`source_module`, 'source_reference', OLD.`source_reference`, 'status', OLD.`status`, 'posted_at', OLD.`posted_at`, 'reversal_of_id', OLD.`reversal_of_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'period_id', NEW.`period_id`, 'journal_no', NEW.`journal_no`, 'journal_date', NEW.`journal_date`, 'currency', NEW.`currency`, 'source_module', NEW.`source_module`, 'source_reference', NEW.`source_reference`, 'status', NEW.`status`, 'posted_at', NEW.`posted_at`, 'reversal_of_id', NEW.`reversal_of_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_gl`.`trg_journal_delete_audit` AFTER DELETE ON `financial_gl`.`journal` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','journal',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'period_id', OLD.`period_id`, 'journal_no', OLD.`journal_no`, 'journal_date', OLD.`journal_date`, 'currency', OLD.`currency`, 'source_module', OLD.`source_module`, 'source_reference', OLD.`source_reference`, 'status', OLD.`status`, 'posted_at', OLD.`posted_at`, 'reversal_of_id', OLD.`reversal_of_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_gl`.`trg_journal_line_insert_audit` AFTER INSERT ON `financial_gl`.`journal_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','journal_line',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'journal_id', NEW.`journal_id`, 'line_no', NEW.`line_no`, 'account_id', NEW.`account_id`, 'description', NEW.`description`, 'debit', NEW.`debit`, 'credit', NEW.`credit`, 'party_id', NEW.`party_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_gl`.`trg_journal_line_update_audit` AFTER UPDATE ON `financial_gl`.`journal_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','journal_line',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'journal_id', OLD.`journal_id`, 'line_no', OLD.`line_no`, 'account_id', OLD.`account_id`, 'description', OLD.`description`, 'debit', OLD.`debit`, 'credit', OLD.`credit`, 'party_id', OLD.`party_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'journal_id', NEW.`journal_id`, 'line_no', NEW.`line_no`, 'account_id', NEW.`account_id`, 'description', NEW.`description`, 'debit', NEW.`debit`, 'credit', NEW.`credit`, 'party_id', NEW.`party_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_gl`.`trg_journal_line_delete_audit` AFTER DELETE ON `financial_gl`.`journal_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','journal_line',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'journal_id', OLD.`journal_id`, 'line_no', OLD.`line_no`, 'account_id', OLD.`account_id`, 'description', OLD.`description`, 'debit', OLD.`debit`, 'credit', OLD.`credit`, 'party_id', OLD.`party_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_gl`.`trg_posting_rule_insert_audit` AFTER INSERT ON `financial_gl`.`posting_rule` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','posting_rule',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'source_module', NEW.`source_module`, 'event_code', NEW.`event_code`, 'debit_account_id', NEW.`debit_account_id`, 'credit_account_id', NEW.`credit_account_id`, 'active', NEW.`active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_gl`.`trg_posting_rule_update_audit` AFTER UPDATE ON `financial_gl`.`posting_rule` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','posting_rule',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'source_module', OLD.`source_module`, 'event_code', OLD.`event_code`, 'debit_account_id', OLD.`debit_account_id`, 'credit_account_id', OLD.`credit_account_id`, 'active', OLD.`active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'source_module', NEW.`source_module`, 'event_code', NEW.`event_code`, 'debit_account_id', NEW.`debit_account_id`, 'credit_account_id', NEW.`credit_account_id`, 'active', NEW.`active`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_gl`.`trg_posting_rule_delete_audit` AFTER DELETE ON `financial_gl`.`posting_rule` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_gl','posting_rule',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'source_module', OLD.`source_module`, 'event_code', OLD.`event_code`, 'debit_account_id', OLD.`debit_account_id`, 'credit_account_id', OLD.`credit_account_id`, 'active', OLD.`active`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_insert_audit` AFTER INSERT ON `financial_ap`.`ap_invoice` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_invoice',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'supplier_id', NEW.`supplier_id`, 'po_id', NEW.`po_id`, 'invoice_number', NEW.`invoice_number`, 'invoice_date', NEW.`invoice_date`, 'due_date', NEW.`due_date`, 'currency', NEW.`currency`, 'gross_amount', NEW.`gross_amount`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_update_audit` AFTER UPDATE ON `financial_ap`.`ap_invoice` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_invoice',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'supplier_id', OLD.`supplier_id`, 'po_id', OLD.`po_id`, 'invoice_number', OLD.`invoice_number`, 'invoice_date', OLD.`invoice_date`, 'due_date', OLD.`due_date`, 'currency', OLD.`currency`, 'gross_amount', OLD.`gross_amount`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'supplier_id', NEW.`supplier_id`, 'po_id', NEW.`po_id`, 'invoice_number', NEW.`invoice_number`, 'invoice_date', NEW.`invoice_date`, 'due_date', NEW.`due_date`, 'currency', NEW.`currency`, 'gross_amount', NEW.`gross_amount`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_delete_audit` AFTER DELETE ON `financial_ap`.`ap_invoice` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_invoice',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'supplier_id', OLD.`supplier_id`, 'po_id', OLD.`po_id`, 'invoice_number', OLD.`invoice_number`, 'invoice_date', OLD.`invoice_date`, 'due_date', OLD.`due_date`, 'currency', OLD.`currency`, 'gross_amount', OLD.`gross_amount`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_line_insert_audit` AFTER INSERT ON `financial_ap`.`ap_invoice_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_invoice_line',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'line_no', NEW.`line_no`, 'po_line_id', NEW.`po_line_id`, 'expense_account_id', NEW.`expense_account_id`, 'description', NEW.`description`, 'amount', NEW.`amount`, 'tax_amount', NEW.`tax_amount`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_line_update_audit` AFTER UPDATE ON `financial_ap`.`ap_invoice_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_invoice_line',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'line_no', OLD.`line_no`, 'po_line_id', OLD.`po_line_id`, 'expense_account_id', OLD.`expense_account_id`, 'description', OLD.`description`, 'amount', OLD.`amount`, 'tax_amount', OLD.`tax_amount`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'line_no', NEW.`line_no`, 'po_line_id', NEW.`po_line_id`, 'expense_account_id', NEW.`expense_account_id`, 'description', NEW.`description`, 'amount', NEW.`amount`, 'tax_amount', NEW.`tax_amount`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_invoice_line_delete_audit` AFTER DELETE ON `financial_ap`.`ap_invoice_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_invoice_line',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'line_no', OLD.`line_no`, 'po_line_id', OLD.`po_line_id`, 'expense_account_id', OLD.`expense_account_id`, 'description', OLD.`description`, 'amount', OLD.`amount`, 'tax_amount', OLD.`tax_amount`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_payment_insert_audit` AFTER INSERT ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_payment',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'payment_reference', NEW.`payment_reference`, 'paid_on', NEW.`paid_on`, 'amount', NEW.`amount`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_payment_update_audit` AFTER UPDATE ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_payment',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'payment_reference', OLD.`payment_reference`, 'paid_on', OLD.`paid_on`, 'amount', OLD.`amount`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'payment_reference', NEW.`payment_reference`, 'paid_on', NEW.`paid_on`, 'amount', NEW.`amount`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ap`.`trg_ap_payment_delete_audit` AFTER DELETE ON `financial_ap`.`ap_payment` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ap','ap_payment',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'payment_reference', OLD.`payment_reference`, 'paid_on', OLD.`paid_on`, 'amount', OLD.`amount`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_insert_audit` AFTER INSERT ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_invoice',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'customer_party_id', NEW.`customer_party_id`, 'invoice_number', NEW.`invoice_number`, 'invoice_date', NEW.`invoice_date`, 'due_date', NEW.`due_date`, 'currency', NEW.`currency`, 'gross_amount', NEW.`gross_amount`, 'source_module', NEW.`source_module`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_update_audit` AFTER UPDATE ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_invoice',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'customer_party_id', OLD.`customer_party_id`, 'invoice_number', OLD.`invoice_number`, 'invoice_date', OLD.`invoice_date`, 'due_date', OLD.`due_date`, 'currency', OLD.`currency`, 'gross_amount', OLD.`gross_amount`, 'source_module', OLD.`source_module`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'customer_party_id', NEW.`customer_party_id`, 'invoice_number', NEW.`invoice_number`, 'invoice_date', NEW.`invoice_date`, 'due_date', NEW.`due_date`, 'currency', NEW.`currency`, 'gross_amount', NEW.`gross_amount`, 'source_module', NEW.`source_module`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_delete_audit` AFTER DELETE ON `financial_ar`.`ar_invoice` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_invoice',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'customer_party_id', OLD.`customer_party_id`, 'invoice_number', OLD.`invoice_number`, 'invoice_date', OLD.`invoice_date`, 'due_date', OLD.`due_date`, 'currency', OLD.`currency`, 'gross_amount', OLD.`gross_amount`, 'source_module', OLD.`source_module`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_line_insert_audit` AFTER INSERT ON `financial_ar`.`ar_invoice_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_invoice_line',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'line_no', NEW.`line_no`, 'revenue_account_id', NEW.`revenue_account_id`, 'description', NEW.`description`, 'amount', NEW.`amount`, 'tax_amount', NEW.`tax_amount`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_line_update_audit` AFTER UPDATE ON `financial_ar`.`ar_invoice_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_invoice_line',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'line_no', OLD.`line_no`, 'revenue_account_id', OLD.`revenue_account_id`, 'description', OLD.`description`, 'amount', OLD.`amount`, 'tax_amount', OLD.`tax_amount`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'line_no', NEW.`line_no`, 'revenue_account_id', NEW.`revenue_account_id`, 'description', NEW.`description`, 'amount', NEW.`amount`, 'tax_amount', NEW.`tax_amount`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_invoice_line_delete_audit` AFTER DELETE ON `financial_ar`.`ar_invoice_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_invoice_line',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'line_no', OLD.`line_no`, 'revenue_account_id', OLD.`revenue_account_id`, 'description', OLD.`description`, 'amount', OLD.`amount`, 'tax_amount', OLD.`tax_amount`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_receipt_insert_audit` AFTER INSERT ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_receipt',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'receipt_reference', NEW.`receipt_reference`, 'received_on', NEW.`received_on`, 'amount', NEW.`amount`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_receipt_update_audit` AFTER UPDATE ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_receipt',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'receipt_reference', OLD.`receipt_reference`, 'received_on', OLD.`received_on`, 'amount', OLD.`amount`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'invoice_id', NEW.`invoice_id`, 'receipt_reference', NEW.`receipt_reference`, 'received_on', NEW.`received_on`, 'amount', NEW.`amount`, 'status', NEW.`status`, 'journal_id', NEW.`journal_id`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `financial_ar`.`trg_ar_receipt_delete_audit` AFTER DELETE ON `financial_ar`.`ar_receipt` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'financial_ar','ar_receipt',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'invoice_id', OLD.`invoice_id`, 'receipt_reference', OLD.`receipt_reference`, 'received_on', OLD.`received_on`, 'amount', OLD.`amount`, 'status', OLD.`status`, 'journal_id', OLD.`journal_id`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `treasury`.`trg_bank_account_insert_audit` AFTER INSERT ON `treasury`.`bank_account` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_account',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'bank_name', NEW.`bank_name`, 'account_mask', NEW.`account_mask`, 'currency', NEW.`currency`, 'gl_account_id', NEW.`gl_account_id`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `treasury`.`trg_bank_account_update_audit` AFTER UPDATE ON `treasury`.`bank_account` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_account',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'bank_name', OLD.`bank_name`, 'account_mask', OLD.`account_mask`, 'currency', OLD.`currency`, 'gl_account_id', OLD.`gl_account_id`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'entity_id', NEW.`entity_id`, 'bank_name', NEW.`bank_name`, 'account_mask', NEW.`account_mask`, 'currency', NEW.`currency`, 'gl_account_id', NEW.`gl_account_id`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `treasury`.`trg_bank_account_delete_audit` AFTER DELETE ON `treasury`.`bank_account` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_account',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'entity_id', OLD.`entity_id`, 'bank_name', OLD.`bank_name`, 'account_mask', OLD.`account_mask`, 'currency', OLD.`currency`, 'gl_account_id', OLD.`gl_account_id`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `treasury`.`trg_bank_transaction_insert_audit` AFTER INSERT ON `treasury`.`bank_transaction` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_transaction',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'bank_account_id', NEW.`bank_account_id`, 'bank_reference', NEW.`bank_reference`, 'value_date', NEW.`value_date`, 'amount', NEW.`amount`, 'description', NEW.`description`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `treasury`.`trg_bank_transaction_update_audit` AFTER UPDATE ON `treasury`.`bank_transaction` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_transaction',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'bank_account_id', OLD.`bank_account_id`, 'bank_reference', OLD.`bank_reference`, 'value_date', OLD.`value_date`, 'amount', OLD.`amount`, 'description', OLD.`description`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'bank_account_id', NEW.`bank_account_id`, 'bank_reference', NEW.`bank_reference`, 'value_date', NEW.`value_date`, 'amount', NEW.`amount`, 'description', NEW.`description`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `treasury`.`trg_bank_transaction_delete_audit` AFTER DELETE ON `treasury`.`bank_transaction` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_transaction',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'bank_account_id', OLD.`bank_account_id`, 'bank_reference', OLD.`bank_reference`, 'value_date', OLD.`value_date`, 'amount', OLD.`amount`, 'description', OLD.`description`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_insert_audit` AFTER INSERT ON `treasury`.`bank_reconciliation` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_reconciliation',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'bank_account_id', NEW.`bank_account_id`, 'statement_date', NEW.`statement_date`, 'opening_balance', NEW.`opening_balance`, 'closing_balance', NEW.`closing_balance`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_update_audit` AFTER UPDATE ON `treasury`.`bank_reconciliation` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_reconciliation',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'bank_account_id', OLD.`bank_account_id`, 'statement_date', OLD.`statement_date`, 'opening_balance', OLD.`opening_balance`, 'closing_balance', OLD.`closing_balance`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'bank_account_id', NEW.`bank_account_id`, 'statement_date', NEW.`statement_date`, 'opening_balance', NEW.`opening_balance`, 'closing_balance', NEW.`closing_balance`, 'status', NEW.`status`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_delete_audit` AFTER DELETE ON `treasury`.`bank_reconciliation` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_reconciliation',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'bank_account_id', OLD.`bank_account_id`, 'statement_date', OLD.`statement_date`, 'opening_balance', OLD.`opening_balance`, 'closing_balance', OLD.`closing_balance`, 'status', OLD.`status`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_line_insert_audit` AFTER INSERT ON `treasury`.`bank_reconciliation_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_reconciliation_line',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,JSON_OBJECT('id', NEW.`id`, 'reconciliation_id', NEW.`reconciliation_id`, 'bank_transaction_id', NEW.`bank_transaction_id`, 'journal_line_id', NEW.`journal_line_id`, 'matched_amount', NEW.`matched_amount`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_line_update_audit` AFTER UPDATE ON `treasury`.`bank_reconciliation_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_reconciliation_line',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'reconciliation_id', OLD.`reconciliation_id`, 'bank_transaction_id', OLD.`bank_transaction_id`, 'journal_line_id', OLD.`journal_line_id`, 'matched_amount', OLD.`matched_amount`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),JSON_OBJECT('id', NEW.`id`, 'reconciliation_id', NEW.`reconciliation_id`, 'bank_transaction_id', NEW.`bank_transaction_id`, 'journal_line_id', NEW.`journal_line_id`, 'matched_amount', NEW.`matched_amount`, 'created_at', NEW.`created_at`, 'created_by', NEW.`created_by`, 'updated_at', NEW.`updated_at`, 'updated_by', NEW.`updated_by`, 'version_no', NEW.`version_no`));
END$$

CREATE TRIGGER `treasury`.`trg_bank_reconciliation_line_delete_audit` AFTER DELETE ON `treasury`.`bank_reconciliation_line` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'treasury','bank_reconciliation_line',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,JSON_OBJECT('id', OLD.`id`, 'reconciliation_id', OLD.`reconciliation_id`, 'bank_transaction_id', OLD.`bank_transaction_id`, 'journal_line_id', OLD.`journal_line_id`, 'matched_amount', OLD.`matched_amount`, 'created_at', OLD.`created_at`, 'created_by', OLD.`created_by`, 'updated_at', OLD.`updated_at`, 'updated_by', OLD.`updated_by`, 'version_no', OLD.`version_no`),NULL);
END$$

DELIMITER ;
