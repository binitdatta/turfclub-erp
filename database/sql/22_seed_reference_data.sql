-- Turf Club ERP / Seed data (Stage 1). Apply AFTER 21. Safe to run once on a fresh install.
SET NAMES utf8mb4;
SET @app_actor = 'seed-script';
SET @request_id = 'seed-22';

-- ---------------------------------------------------------------------------
-- Legal entity, venue, business calendar (current + next month)
-- ---------------------------------------------------------------------------
INSERT INTO enterprise_core.legal_entity (code, name, tax_identifier, base_currency, active, created_by, updated_by)
VALUES ('RSTC', 'Rollingstone Turf Club Ltd', 'US-99-1234567', 'USD', TRUE, 'seed-script', 'seed-script');
SET @entity_id = LAST_INSERT_ID();

INSERT INTO enterprise_core.venue (entity_id, code, name, timezone_name, address, created_by, updated_by)
VALUES (@entity_id, 'MAIN', 'Rollingstone Park Racecourse', 'America/Chicago', '1 Racecourse Drive, Chicago, IL 60601', 'seed-script', 'seed-script'),
       (@entity_id, 'TRAIN', 'Rollingstone Training Centre', 'America/Chicago', '400 Paddock Road, Joliet, IL 60431', 'seed-script', 'seed-script');

-- ---------------------------------------------------------------------------
-- Reference data domains (module_code matches turfclub.module.code in each service)
-- ---------------------------------------------------------------------------
INSERT INTO reference_data.ref_domain (module_code, domain_code, name, description, system_managed, created_by, updated_by) VALUES
 ('CORE','ADDRESS_TYPE','Address Type','party_address.address_type',FALSE,'seed-script','seed-script'),
 ('CORE','EMPLOYEE_STATUS','Employee Status','employee.status',FALSE,'seed-script','seed-script'),
 ('CORE','CURRENCY','Currency','ISO 4217 currencies in use',FALSE,'seed-script','seed-script'),
 ('CORE','COUNTRY','Country','ISO 3166-1 alpha-2 countries',FALSE,'seed-script','seed-script'),
 ('CORE','TIMEZONE','Time Zone','IANA time zones for venues',FALSE,'seed-script','seed-script'),
 ('HORSE','HORSE_BREED','Horse Breed','horse.breed',FALSE,'seed-script','seed-script'),
 ('HORSE','HORSE_COLOR','Horse Colour','horse.color',FALSE,'seed-script','seed-script'),
 ('HORSE','HORSE_DOCUMENT_TYPE','Horse Document Type','horse_document.document_type',FALSE,'seed-script','seed-script'),
 ('HORSE','MEDICAL_RECORD_TYPE','Medical Record Type','horse_medical_record.record_type',FALSE,'seed-script','seed-script'),
 ('PARTICIPANT','ISSUING_AUTHORITY','License Issuing Authority','participant_license.issuing_authority',FALSE,'seed-script','seed-script'),
 ('RACING','RACE_OFFICIAL_ROLE','Race Official Role','race_official.role_code',FALSE,'seed-script','seed-script'),
 ('WAGERING','WAGER_CHANNEL','Wager Sales Channel','wager_ticket.channel',FALSE,'seed-script','seed-script'),
 ('MEMBERSHIP','DEPENDENT_RELATIONSHIP','Dependent Relationship','member_dependent.relationship',FALSE,'seed-script','seed-script'),
 ('HOSPITALITY','TAX_CODE','Tax Code','menu_item.tax_code',FALSE,'seed-script','seed-script'),
 ('HOSPITALITY','CLUB_EVENT_STATUS','Club Event Status','club_event.status',FALSE,'seed-script','seed-script'),
 ('HOSPITALITY','EVENT_BOOKING_STATUS','Event Booking Status','event_booking.status',FALSE,'seed-script','seed-script'),
 ('INVENTORY','UOM','Unit of Measure','inventory_item.uom',FALSE,'seed-script','seed-script'),
 ('TREASURY','BANK_ACCOUNT_STATUS','Bank Account Status','bank_account.status',FALSE,'seed-script','seed-script');

-- helper: insert values by domain_code
INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, created_by, updated_by)
SELECT d.id, v.k, v.l, v.s, 'seed-script', 'seed-script'
FROM reference_data.ref_domain d
JOIN (
  SELECT 'ADDRESS_TYPE' dc,'REGISTERED' k,'Registered Office' l,10 s UNION ALL
  SELECT 'ADDRESS_TYPE','BILLING','Billing',20 UNION ALL
  SELECT 'ADDRESS_TYPE','MAILING','Mailing',30 UNION ALL
  SELECT 'ADDRESS_TYPE','HOME','Home',40 UNION ALL
  SELECT 'ADDRESS_TYPE','STABLE','Stable / Yard',50 UNION ALL
  SELECT 'EMPLOYEE_STATUS','ACTIVE','Active',10 UNION ALL
  SELECT 'EMPLOYEE_STATUS','ON_LEAVE','On Leave',20 UNION ALL
  SELECT 'EMPLOYEE_STATUS','SUSPENDED','Suspended',30 UNION ALL
  SELECT 'EMPLOYEE_STATUS','TERMINATED','Terminated',40 UNION ALL
  SELECT 'CURRENCY','USD','US Dollar',10 UNION ALL
  SELECT 'CURRENCY','EUR','Euro',20 UNION ALL
  SELECT 'CURRENCY','GBP','Pound Sterling',30 UNION ALL
  SELECT 'CURRENCY','AUD','Australian Dollar',40 UNION ALL
  SELECT 'CURRENCY','HKD','Hong Kong Dollar',50 UNION ALL
  SELECT 'CURRENCY','AED','UAE Dirham',60 UNION ALL
  SELECT 'COUNTRY','US','United States',10 UNION ALL
  SELECT 'COUNTRY','GB','United Kingdom',20 UNION ALL
  SELECT 'COUNTRY','IE','Ireland',30 UNION ALL
  SELECT 'COUNTRY','FR','France',40 UNION ALL
  SELECT 'COUNTRY','AU','Australia',50 UNION ALL
  SELECT 'COUNTRY','NZ','New Zealand',60 UNION ALL
  SELECT 'COUNTRY','AE','United Arab Emirates',70 UNION ALL
  SELECT 'COUNTRY','HK','Hong Kong',80 UNION ALL
  SELECT 'COUNTRY','JP','Japan',90 UNION ALL
  SELECT 'COUNTRY','ZA','South Africa',100 UNION ALL
  SELECT 'COUNTRY','CA','Canada',110 UNION ALL
  SELECT 'TIMEZONE','America/Chicago','US Central',10 UNION ALL
  SELECT 'TIMEZONE','America/New_York','US Eastern',20 UNION ALL
  SELECT 'TIMEZONE','America/Los_Angeles','US Pacific',30 UNION ALL
  SELECT 'TIMEZONE','Europe/London','UK',40 UNION ALL
  SELECT 'TIMEZONE','Asia/Dubai','Gulf',50 UNION ALL
  SELECT 'TIMEZONE','Asia/Hong_Kong','Hong Kong',60 UNION ALL
  SELECT 'TIMEZONE','Australia/Sydney','Australia Eastern',70 UNION ALL
  SELECT 'HORSE_BREED','THOROUGHBRED','Thoroughbred',10 UNION ALL
  SELECT 'HORSE_BREED','ARABIAN','Arabian',20 UNION ALL
  SELECT 'HORSE_BREED','QUARTER_HORSE','Quarter Horse',30 UNION ALL
  SELECT 'HORSE_BREED','STANDARDBRED','Standardbred',40 UNION ALL
  SELECT 'HORSE_COLOR','BAY','Bay',10 UNION ALL
  SELECT 'HORSE_COLOR','CHESTNUT','Chestnut',20 UNION ALL
  SELECT 'HORSE_COLOR','GREY','Grey',30 UNION ALL
  SELECT 'HORSE_COLOR','BLACK','Black',40 UNION ALL
  SELECT 'HORSE_COLOR','BROWN','Brown',50 UNION ALL
  SELECT 'HORSE_COLOR','ROAN','Roan',60 UNION ALL
  SELECT 'HORSE_DOCUMENT_TYPE','PASSPORT','Equine Passport',10 UNION ALL
  SELECT 'HORSE_DOCUMENT_TYPE','DNA_CERT','DNA / Parentage Certificate',20 UNION ALL
  SELECT 'HORSE_DOCUMENT_TYPE','VACCINATION_CERT','Vaccination Certificate',30 UNION ALL
  SELECT 'HORSE_DOCUMENT_TYPE','IMPORT_PERMIT','Import Permit',40 UNION ALL
  SELECT 'HORSE_DOCUMENT_TYPE','OWNERSHIP_DEED','Ownership Deed',50 UNION ALL
  SELECT 'MEDICAL_RECORD_TYPE','VACCINATION','Vaccination',10 UNION ALL
  SELECT 'MEDICAL_RECORD_TYPE','INJURY','Injury',20 UNION ALL
  SELECT 'MEDICAL_RECORD_TYPE','TREATMENT','Treatment / Medication',30 UNION ALL
  SELECT 'MEDICAL_RECORD_TYPE','DRUG_TEST','Pre/Post-race Drug Test',40 UNION ALL
  SELECT 'MEDICAL_RECORD_TYPE','INSPECTION','Veterinary Inspection',50 UNION ALL
  SELECT 'ISSUING_AUTHORITY','RSTC_STEWARDS','Rollingstone Stewards Panel',10 UNION ALL
  SELECT 'ISSUING_AUTHORITY','STATE_RACING_BOARD','State Racing Board',20 UNION ALL
  SELECT 'ISSUING_AUTHORITY','NATIONAL_JOCKEY_CLUB','National Jockey Club',30 UNION ALL
  SELECT 'RACE_OFFICIAL_ROLE','STEWARD','Steward',10 UNION ALL
  SELECT 'RACE_OFFICIAL_ROLE','STARTER','Starter',20 UNION ALL
  SELECT 'RACE_OFFICIAL_ROLE','JUDGE','Judge',30 UNION ALL
  SELECT 'RACE_OFFICIAL_ROLE','CLERK_OF_SCALES','Clerk of Scales',40 UNION ALL
  SELECT 'RACE_OFFICIAL_ROLE','HANDICAPPER','Handicapper',50 UNION ALL
  SELECT 'RACE_OFFICIAL_ROLE','RACE_VET','Racecourse Veterinarian',60 UNION ALL
  SELECT 'WAGER_CHANNEL','ON_COURSE','On-course Tote Window',10 UNION ALL
  SELECT 'WAGER_CHANNEL','KIOSK','Self-service Kiosk',20 UNION ALL
  SELECT 'WAGER_CHANNEL','ONLINE','Online',30 UNION ALL
  SELECT 'WAGER_CHANNEL','MOBILE','Mobile App',40 UNION ALL
  SELECT 'WAGER_CHANNEL','TELEPHONE','Telephone',50 UNION ALL
  SELECT 'DEPENDENT_RELATIONSHIP','SPOUSE','Spouse',10 UNION ALL
  SELECT 'DEPENDENT_RELATIONSHIP','PARTNER','Partner',20 UNION ALL
  SELECT 'DEPENDENT_RELATIONSHIP','CHILD','Child',30 UNION ALL
  SELECT 'DEPENDENT_RELATIONSHIP','PARENT','Parent',40 UNION ALL
  SELECT 'TAX_CODE','STD','Standard Rate',10 UNION ALL
  SELECT 'TAX_CODE','ALC','Alcohol',20 UNION ALL
  SELECT 'TAX_CODE','ZERO','Zero Rated',30 UNION ALL
  SELECT 'TAX_CODE','EXEMPT','Exempt',40 UNION ALL
  SELECT 'CLUB_EVENT_STATUS','DRAFT','Draft',10 UNION ALL
  SELECT 'CLUB_EVENT_STATUS','PUBLISHED','Published',20 UNION ALL
  SELECT 'CLUB_EVENT_STATUS','SOLD_OUT','Sold Out',30 UNION ALL
  SELECT 'CLUB_EVENT_STATUS','COMPLETED','Completed',40 UNION ALL
  SELECT 'CLUB_EVENT_STATUS','CANCELLED','Cancelled',50 UNION ALL
  SELECT 'EVENT_BOOKING_STATUS','PENDING','Pending',10 UNION ALL
  SELECT 'EVENT_BOOKING_STATUS','CONFIRMED','Confirmed',20 UNION ALL
  SELECT 'EVENT_BOOKING_STATUS','ATTENDED','Attended',30 UNION ALL
  SELECT 'EVENT_BOOKING_STATUS','CANCELLED','Cancelled',40 UNION ALL
  SELECT 'UOM','EA','Each',10 UNION ALL
  SELECT 'UOM','KG','Kilogram',20 UNION ALL
  SELECT 'UOM','L','Litre',30 UNION ALL
  SELECT 'UOM','BOTTLE','Bottle',40 UNION ALL
  SELECT 'UOM','CASE','Case',50 UNION ALL
  SELECT 'UOM','BALE','Bale (hay/straw)',60 UNION ALL
  SELECT 'UOM','BAG','Bag (feed)',70 UNION ALL
  SELECT 'BANK_ACCOUNT_STATUS','ACTIVE','Active',10 UNION ALL
  SELECT 'BANK_ACCOUNT_STATUS','DORMANT','Dormant',20 UNION ALL
  SELECT 'BANK_ACCOUNT_STATUS','CLOSED','Closed',30
) v ON v.dc = d.domain_code;

-- ---------------------------------------------------------------------------
-- identity_security: application mirror of the Keycloak realm roles
-- (Keycloak is the source of truth for authentication/authorisation.)
-- ---------------------------------------------------------------------------
INSERT INTO identity_security.app_role (code, description, created_by, updated_by) VALUES
 ('TC_ADMIN','Turf Club super administrator (all modules)','seed-script','seed-script'),
 ('TC_AUDITOR','Read-only access to every module','seed-script','seed-script'),
 ('CORE_VIEW','Enterprise core - view','seed-script','seed-script'),('CORE_MANAGE','Enterprise core - manage','seed-script','seed-script'),
 ('GL_VIEW','General ledger - view','seed-script','seed-script'),('GL_MANAGE','General ledger - manage','seed-script','seed-script'),
 ('HORSE_VIEW','Horse registry - view','seed-script','seed-script'),('HORSE_MANAGE','Horse registry - manage','seed-script','seed-script'),
 ('PARTICIPANT_VIEW','Jockeys/owners/trainers - view','seed-script','seed-script'),('PARTICIPANT_MANAGE','Jockeys/owners/trainers - manage','seed-script','seed-script'),
 ('RACING_VIEW','Race operations - view','seed-script','seed-script'),('RACING_MANAGE','Race operations - manage','seed-script','seed-script'),
 ('WAGERING_VIEW','Wagering - view','seed-script','seed-script'),('WAGERING_MANAGE','Wagering - manage','seed-script','seed-script'),
 ('PRIZE_VIEW','Prize distribution - view','seed-script','seed-script'),('PRIZE_MANAGE','Prize distribution - manage','seed-script','seed-script'),
 ('MEMBERSHIP_VIEW','Club membership - view','seed-script','seed-script'),('MEMBERSHIP_MANAGE','Club membership - manage','seed-script','seed-script'),
 ('HOSPITALITY_VIEW','Restaurants/reservations/events - view','seed-script','seed-script'),('HOSPITALITY_MANAGE','Restaurants/reservations/events - manage','seed-script','seed-script'),
 ('INVENTORY_VIEW','Inventory control - view','seed-script','seed-script'),('INVENTORY_MANAGE','Inventory control - manage','seed-script','seed-script'),
 ('PROCUREMENT_VIEW','Purchasing - view','seed-script','seed-script'),('PROCUREMENT_MANAGE','Purchasing - manage','seed-script','seed-script'),
 ('AP_VIEW','Accounts payable - view','seed-script','seed-script'),('AP_MANAGE','Accounts payable - manage','seed-script','seed-script'),
 ('AR_VIEW','Accounts receivable - view','seed-script','seed-script'),('AR_MANAGE','Accounts receivable - manage','seed-script','seed-script'),
 ('TREASURY_VIEW','Treasury - view','seed-script','seed-script'),('TREASURY_MANAGE','Treasury - manage','seed-script','seed-script'),
 ('SVC_GL_POST','Service: post accounting events to GL','seed-script','seed-script'),
 ('SVC_READ','Service: read-only API access','seed-script','seed-script');

INSERT INTO identity_security.permission (code, description, created_by, updated_by) VALUES
 ('core.legal_entity.manage','Create/update legal entities','seed-script','seed-script'),
 ('core.venue.manage','Create/update venues','seed-script','seed-script'),
 ('core.party.manage','Create/update parties and addresses','seed-script','seed-script'),
 ('core.employee.manage','Create/update employees','seed-script','seed-script'),
 ('core.calendar.manage','Maintain business calendar','seed-script','seed-script'),
 ('core.refdata.manage','Maintain reference data','seed-script','seed-script'),
 ('core.audit.view','View audit trail','seed-script','seed-script');

INSERT INTO identity_security.role_permission (role_id, permission_id, created_by, updated_by)
SELECT r.id, p.id, 'seed-script', 'seed-script'
FROM identity_security.app_role r JOIN identity_security.permission p
WHERE (r.code IN ('TC_ADMIN','CORE_MANAGE') AND p.code LIKE 'core.%')
   OR (r.code = 'TC_AUDITOR' AND p.code = 'core.audit.view');

-- ---------------------------------------------------------------------------
-- Demo parties (people & organisations reused by later modules) + employees
-- ---------------------------------------------------------------------------
INSERT INTO enterprise_core.party (party_type, display_name, external_ref, email, phone, status, created_by, updated_by) VALUES
 ('PERSON','Liam Gallagher','EMP-0001','liam.gallagher@rstc.example','+1-312-555-0101','ACTIVE','seed-script','seed-script'),
 ('PERSON','Priya Raman','EMP-0002','priya.raman@rstc.example','+1-312-555-0102','ACTIVE','seed-script','seed-script'),
 ('PERSON','Marcus Bell','EMP-0003','marcus.bell@rstc.example','+1-312-555-0103','ACTIVE','seed-script','seed-script'),
 ('PERSON','Sofia Marquez','JKY-0001','sofia.marquez@riders.example','+1-312-555-0201','ACTIVE','seed-script','seed-script'),
 ('PERSON','Declan O''Rourke','JKY-0002','declan.orourke@riders.example','+1-312-555-0202','ACTIVE','seed-script','seed-script'),
 ('PERSON','Hannah Whitfield','TRN-0001','hannah@whitfieldstables.example','+1-312-555-0301','ACTIVE','seed-script','seed-script'),
 ('ORGANIZATION','Blue Ridge Bloodstock LLC','OWN-0001','office@blueridge.example','+1-312-555-0401','ACTIVE','seed-script','seed-script'),
 ('PERSON','Dr. Amara Okafor','VET-0001','amara.okafor@equinevets.example','+1-312-555-0501','ACTIVE','seed-script','seed-script'),
 ('ORGANIZATION','Prairie Feed & Bedding Co','SUP-0001','orders@prairiefeed.example','+1-312-555-0601','ACTIVE','seed-script','seed-script'),
 ('ORGANIZATION','Lakeshore Beverage Distributors','SUP-0002','sales@lakeshorebev.example','+1-312-555-0602','ACTIVE','seed-script','seed-script');

INSERT INTO enterprise_core.party_address (party_id, address_type, line1, city, region, postal_code, country_code, is_primary, created_by, updated_by)
SELECT id, 'REGISTERED', '500 Commerce Way', 'Chicago', 'IL', '60607', 'US', TRUE, 'seed-script', 'seed-script'
FROM enterprise_core.party WHERE party_type = 'ORGANIZATION';

INSERT INTO enterprise_core.employee (party_id, entity_id, employee_no, start_date, status, created_by, updated_by)
SELECT p.id, @entity_id, p.external_ref, '2024-01-15', 'ACTIVE', 'seed-script', 'seed-script'
FROM enterprise_core.party p WHERE p.external_ref LIKE 'EMP-%';

-- business calendar: every day of the current and next calendar month at MAIN venue (race days Wed/Sat/Sun)
INSERT INTO enterprise_core.business_calendar (venue_id, business_date, is_open, notes, created_by, updated_by)
WITH RECURSIVE d(dt) AS (
  SELECT DATE_FORMAT(CURRENT_DATE, '%Y-%m-01')
  UNION ALL SELECT dt + INTERVAL 1 DAY FROM d WHERE dt < LAST_DAY(DATE_FORMAT(CURRENT_DATE, '%Y-%m-01') + INTERVAL 1 MONTH)
)
SELECT v.id, d.dt, TRUE,
       CASE WHEN DAYOFWEEK(d.dt) IN (1,4,7) THEN 'Race day' ELSE 'Training / club open' END,
       'seed-script', 'seed-script'
FROM d JOIN enterprise_core.venue v ON v.code = 'MAIN' AND v.entity_id = @entity_id;
