# Turf Club ERP - database

> **Stage 1 changes to the original package** (details in `../docs/SCHEMA-REVIEW.md`)
> * Scripts moved to `sql/`. Run `./install-db.sh` (or `./install-db.sh --reset`).
> * `sql/03_horse_registry.sql`: removed `chk_horse_1/2` (MySQL ERROR 3818 - CHECK on AUTO_INCREMENT) which
>   prevented 7 of the 20 scripts from running; replaced by triggers in `sql/21`.
> * `sql/21_turfclub_extensions.sql`: pedigree guard triggers, `reference_data` schema, `integration` outbox.
> * `sql/22_seed_reference_data.sql`: legal entity RSTC, venues, 18 reference domains, roles, demo parties, calendar.
> * Verified on MySQL 8.0.46: 75 tables, 215 audit triggers, 72 version triggers.
>
> **Stage 2 additions**
> * `sql/23_gl_controls.sql`: `reverse_journal` procedure + reversal-aware guard trigger, fiscal-period overlap
>   triggers, `v_trial_balance` including REVERSED journals, `integration.document_sequence`.
> * `sql/24_seed_gl.sql`: 35-account turf-club chart of accounts, monthly periods 2026-2027, 20 posting rules,
>   `ACCOUNTING_EVENT_CODE` reference domain.
> * Upgrade an existing Stage 1 database: run only 23 and 24. Fresh install: 76 tables.
>
> **Stage 3 additions**
> * `sql/25_stage3.sql`: `reference_data.fee_schedule` (+ audit/version triggers, 5 seeded fees),
>   guard triggers for horse ownership (no owner overlapping itself, shares in force never above 100 %),
>   trainer assignments (one per horse at a time), jockey contracts (one per jockey and entity at a time,
>   end >= start) and licences (one ACTIVE licence of a type per party for overlapping dates);
>   demo data: owner Evelyn Hart, 4 horses with pedigree, ownership, 6 licences, 3 trainer assignments.
> * Upgrade an existing Stage 2 database: run only 25 (re-runnable). Fresh install: 77 tables.
>
> **Stage 4 additions**
> * `sql/26_stage4.sql`: RACING / ENTRY_FEE fee, PURSE_COMMITMENT / PURSE_RELEASE posting rules and event codes,
>   guard triggers (one meeting per venue and day, unique start times, one run per horse per race day, immutable
>   official results), demo meeting with three races on the Saturday 7-13 days ahead. Re-runnable. Still 77 tables.
>
> **Stage 5 additions**
> * `sql/27_stage5.sql`: WAGERING settings (TAKEOUT_<bet type>, MIN_STAKE) and PRIZE settings (PRIZE_SPLIT_1..5,
>   jockey / trainer shares, withholding) in `fee_schedule`; posting rules DIVIDENDS_DECLARED, BREAKAGE, MINUS_POOL,
>   WAGER_REFUND, PRIZE_UNAWARDED, PRIZE_PAYMENT, TICKET_PAYOUT, TICKET_TAX_WITHHELD and their event codes; guard
>   triggers on pools, tickets, selections, settlements, dividends, prize schedules, awards and payouts; demo: jockey
>   Marco Bellini (JKY-0003), an OPEN meeting on the Sunday after the Stage 4 demo Saturday with one race (three
>   runners, steward), six OPEN pools and a prize schedule for every upcoming race. Re-runnable. Still 77 tables.
>
> **Stage 6 additions**
> * `sql/28_stage6.sql`: MEMBERSHIP RENEWAL_LEAD_DAYS and HOSPITALITY TAX_RATE_* / RESERVATION_MINUTES settings, posting
>   rules MEMBERSHIP_RECEIPT, POS_SALES_TAX, POS_MEMBER_CHARGE, POS_MEMBER_TAX, EVENT_BOOKING_CANCEL; guard triggers on
>   members, dependents, renewals, tables, menu items, reservations, POS orders / lines, events and bookings; demo plans,
>   three members (one with a dependent), three outlets with tables and menus, a members' luncheon. Re-runnable. Still 77 tables.
>
> **Stage 7 additions**
> * `sql/29_stage7.sql`: new table `procurement.purchase_requisition_line` (+ audit / version triggers) - **78 tables**;
>   reference domains INVENTORY_GL_CLASS and ITEM_CATEGORY_CLASS; 15 posting rules per GL class (GOODS_RECEIVED_FNB /
>   _STORES, GOODS_RETURNED*, STOCK_ISSUE_*, STOCK_ADJUSTMENT_*, STOCK_GAIN*, STOCK_RETURN*); guard triggers on stock
>   movements (no negative stock, immutable ledger), items, lots, suppliers, requisitions and their lines, purchase orders
>   and lines, goods receipts and lines; demo: 5 categories, 5 locations, 10 items with opening stock (4 below reorder),
>   suppliers PRAIRIE / LAKESHORE (ACTIVE) and MIDWEST (PENDING), REQ-yyyy-000001 SUBMITTED, PO-yyyy-000001 SENT.
>   Re-runnable.
>
> **Stage 8 additions**
> * `sql/30_stage8.sql`: outbox `debit_account_code` / `credit_account_code` (events may name their accounts),
>   `ap_payment.bank_account_id`, `ar_invoice.source_reference / receivable_account_id / accounted_by_source`,
>   `ar_receipt.bank_account_id / accounted_by_source`, new table `financial_ar.ar_import` - **79 tables**; audit triggers of
>   the changed tables recreated with the new columns; reference domain AR_IMPORT_EVENT; GL accounts 4700, 4800, 5610, 5620,
>   5650; 8 posting rules (AP_INVOICE_EXPENSE, AP_PRICE_VARIANCE, AP_INVOICE_TAX, AP_PAYMENT_REVERSAL, AR_INVOICE_TAX,
>   AR_RECEIPT_REVERSAL, BANK_CHARGE, BANK_INTEREST); settings AP MATCH_TOLERANCE_PCT, AR TERMS_DAYS, TREASURY
>   MATCH_WINDOW_DAYS; guard triggers on invoices, lines, payments, receipts, bank accounts, statement lines and
>   reconciliations; demo bank account, two statement lines, a draft supplier invoice and a draft customer invoice. Re-runnable.
>
> **Stage 9 additions**
> * `sql/31_stage9.sql`: new schema `chatbot` owned by TurfBot (Python, not audited by the ERP triggers - it *is* the AI
>   audit trail): `conversation`, `message`, `tool_call`, `llm_usage` - **83 tables**; guard triggers keep it
>   append-only (no deletes, messages / tool results / token counts never change; only the answer id is filled in
>   later). `install-db.sh --reset` drops `chatbot` too. Re-runnable.
>
> **Seed history (optional)**
> * `seed-history/`: a deterministic generator (`seed-history.sh`, Python + PyMySQL) that turns a fresh install into twelve
>   months of trading - meetings, races, tote pools and settlements, prize money, members, bills, events, stock, purchasing,
>   supplier and customer invoices, receipts, bank statements and reconciliations - written as the services write it, with
>   every guard trigger on, historic timestamps and realistic users in the audit trail. Money moves only through PENDING
>   outbox events that the services' relays post to the GL. No schema change. See `seed-history/README.md`.

---

# Turf Club ERP — MySQL 8 physical schema (v1.0)

**Target:** MySQL 8.0.34+ / InnoDB / utf8mb4. **Domain databases:** 16. **Tables:** 72. **Audit triggers:** 207 (excluding 3 audit tables). **Version triggers:** 69.

## Installation
Run SQL files in lexical order (`01` through `20`) using a privileged migration account, in a fresh MySQL instance. MySQL `CREATE TABLE IF NOT EXISTS` does **not** migrate an existing table; use versioned migrations for later releases. The `17`/`18` trigger scripts are intended for a one-time initial installation; they are not idempotent. `19` creates a stored procedure and immutability triggers. Set the connection timezone to UTC and populate business venue timezones explicitly.

Example (run in the extracted folder):
```bash
for file in [0-9][0-9]_*.sql; do echo "Applying $file"; mysql --host=localhost --user=root --password < "$file" || exit 1; done
```

## Domain rules implemented
- InnoDB cross-database foreign keys with RESTRICT delete; no cascade deletion of financial, betting, or racing records.
- Audit triggers capture old/new row JSON for inserts/updates/deletes and store actor/request context. Before-update triggers bump optimistic `version_no`.
- Uniqueness, date validity, positive quantities, nonnegative money, valid state enumerations, and some reconciliation arithmetic.
- `financial_gl.post_journal` checks open fiscal period, balanced debit/credit, posting accounts, and entity consistency inside a transaction. Posted GL line changes are blocked.
- Reporting views for race cards, trial balance, stock on hand, AP and AR outstanding.

## Important production gaps — do not go live before closing
1. **Race entry eligibility**: enforce jockey/trainer licensing, medical withdrawal, horse suspension, ownership/assignment effective dates, jockey double-booking, scratch cutoffs, and race scheduling in transactional services/stored procedures.
2. **Wagering compliance**: legal jurisdiction rules, age/KYC/AML, geofencing, self-exclusion, limits, race-result certification, parimutuel calculation, refunds, dead heats, voids, tax withholding, anti-fraud and immutable settlement approval. The tables are foundations, **not a certified wagering engine**.
3. **Ownership allocations**: prevent overlapping periods and require total active shares = 100% using serialized business transactions; CHECK constraints alone cannot enforce cross-row totals.
4. **Hospitality**: prevent overlapping table bookings and over-capacity event bookings using locking transactions; FK does not ensure a reservation table belongs to the same outlet.
5. **Inventory**: enforce no negative stock, lot/location consistency, receipt/PO quantities, inventory valuation and period locks in serialized posting services; view reports movement-derived balances.
6. **AP/AR**: validate invoice lines sum to invoice gross, payment allocations do not exceed invoice balance, matching and approval workflows, tax rules, currency conversion, and subledger-to-GL reconciliation.
7. **GL**: enforce journal header/line immutability for all insert/update/delete paths, period-overlap prevention, posting-rule configuration, fiscal year closing, currency exchange, and reversal workflows. Only the key line update/delete/insert protections and guarded header updates are included.
8. **Audit security**: database administrators and privileged service accounts can alter triggers and audit data. Use least-privilege roles, immutable off-database audit export, signed retention, backups, encryption and alerting. Session variables `@app_actor` and `@request_id` are untrusted unless set by a trusted gateway or DB middleware; use dedicated least-privilege accounts.
9. **MySQL deployment**: test all DDL/triggers/procedures against the exact target MySQL version, enforce grants, use TLS, and apply migrations with CI. This package was statically generated and **not executed against a live MySQL server**.
10. **Concurrency**: use version checks in application UPDATE statements and explicit row locks for high-value financial operations; triggers increment version but do not reject stale writes on their own.

## Design notes
- Separate MySQL *databases* implement logical schemas; MySQL treats `CREATE SCHEMA` and `CREATE DATABASE` as synonyms.
- Monetary values use DECIMAL, never floating point; transaction currency stored with amounts.
- `party` is a common person/organization record reused by membership, owners, jockeys, trainers, suppliers, customers, and employees.
- Audit history JSON may include personal information; restrict audit access and apply retention/legal hold policies.
- Do not expose direct DML on ledger, ticket settlement, or audit tables to application users; expose controlled service/procedure interfaces.

## Counts and build order
- `01_enterprise_core.sql`: 6 tables
- `02_identity_security.sql`: 5 tables
- `03_horse_registry.sql`: 4 tables
- `04_racing_participants.sql`: 3 tables
- `05_racing_operations.sql`: 5 tables
- `06_wagering.sql`: 5 tables
- `07_prizes_settlement.sql`: 3 tables
- `08_membership.sql`: 4 tables
- `09_hospitality.sql`: 8 tables
- `10_inventory.sql`: 5 tables
- `11_procurement.sql`: 6 tables
- `12_financial_gl.sql`: 5 tables
- `13_financial_ap.sql`: 3 tables
- `14_financial_ar.sql`: 3 tables
- `15_treasury.sql`: 4 tables
- `16_audit_compliance.sql`: 3 tables
