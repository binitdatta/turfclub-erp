# Schema review (turf_club_erp_mysql8_v1)

The uploaded package says it was *"statically generated and not executed against a live MySQL server"*.
Stage 1 executed it on **MySQL 8.0.46** from an empty instance.

## Fixed in Stage 1

| # | Finding | Effect | Fix |
|---|---|---|---|
| 1 | `03_horse_registry.sql`: `chk_horse_1 CHECK (sire_id <> id)` / `chk_horse_2 CHECK (dam_id <> id)` | **ERROR 3818** - MySQL forbids CHECK constraints on AUTO_INCREMENT columns. `horse` was never created, so `04`, `05`, `06`, `07`, `17`, `18`, `20` all failed (7 of 20 scripts). | CHECKs removed; `21_turfclub_extensions.sql` adds `trg_horse_pedigree_guard_ins/upd` (self-sire/dam and sire = dam are rejected). Verified: both rules raise SQLSTATE 45000. |

After the fix all 22 scripts apply cleanly: **75 tables** (72 + `ref_domain`, `ref_value`, `accounting_event_outbox`),
207 + 8 audit triggers, 69 + 3 version triggers.

## Verified behaviour the application relies on

| Check | Result |
|---|---|
| JPA-style optimistic update (`SET version_no = old+1 ... WHERE version_no = old`) with the version trigger | 1 row, version 2; stale repeat updates 0 rows |
| `@app_actor` / `@request_id` captured by audit triggers | audit_event shows the session user and request id |
| `post_journal` on a balanced draft | POSTED; `v_trial_balance` correct |
| Bulk update (primary-address flag) through the version trigger | version incremented, `updated_by` = session actor |

## Found in Stage 1 - fixed in Stage 2 (`23_gl_controls.sql`)

| # | Finding | Evidence | Plan |
|---|---|---|---|
| 2 | **Fixed (application)** `post_journal` issues its own `START TRANSACTION` / `COMMIT`. In MySQL that **implicitly commits any transaction already open on the connection**. | A row inserted before `CALL post_journal` survived `ROLLBACK`. | The GL service calls the procedure on a dedicated connection outside any Spring transaction (`Propagation.NOT_SUPPORTED`) and never mixes it with other writes. |
| 3 | **Fixed** `trg_journal_posted_guard` blocks any status change once POSTED - including POSTED -> REVERSED. | `UPDATE ... SET status='REVERSED'` -> *"Posted journals are immutable"*. | Guard recreated: allows exactly POSTED -> REVERSED once a POSTED journal with `reversal_of_id = OLD.id` exists; new procedure `reverse_journal` creates, posts and links the mirror journal atomically. Verified: reversal posts, original REVERSED, double reversal and closed-period reversal rejected, posted-journal edits still blocked. |

## Our README's production gaps -> where they are closed

| Gap | Stage |
|---|---|
| 1 Race-entry eligibility | 4 |
| 2 Wagering compliance (partial - business rules, not tote certification) | 5 |
| 3 Ownership 100 % / no overlap | 3 |
| 4 Hospitality overlap & capacity | 6 |
| 5 Inventory no-negative / PO quantities | **7** (closed) |
| 6 AP/AR line totals, allocations, matching | **8** (closed) |
| 7 GL immutability, period overlap, reversals | 2 |
| 8 Audit security - session vars set only by the trusted DataSource wrapper; least-privilege DB users per service | 1 (wrapper) / ops runbook in 9 |
| 10 Concurrency - version checks in every UPDATE (JPA `@Version` + form version) | 1 onward |

## Found and fixed in Stage 2

| # | Finding | Fix (verified on MySQL 8.0.46) |
|---|---|---|
| 4 | `v_trial_balance` only included `status = 'POSTED'`. After a reversal the original becomes REVERSED, so the view showed the reversal alone and the trial balance was wrong. | View recreated with `status IN ('POSTED','REVERSED')`: original + reversal net to zero. The GL service's trial balance uses the same rule. |
| 5 | Fiscal periods could overlap within an entity (README gap 7). | `trg_fiscal_period_overlap_ins/upd` raise *"Fiscal period overlaps an existing period"*. |
| 6 | No document numbering. | `integration.document_sequence` + `DocumentNumberService` (`JNL-2026-000001`, `AEV-...`, `REV-...`; later PO, GRN, invoices). Numbers are taken in a short separate transaction, so a rolled-back transaction leaves a gap - fine for internal documents, not for statutory invoice numbering (Stage 8 will use a gap-free variant). |

## Found and fixed in Stage 3 (`25_stage3.sql`)

| # | Finding | Fix (verified on MySQL 8.0.46) |
|---|---|---|
| 7 | `horse_ownership` only checks 0 < share <= 100 per row - shares in force could total more than 100 % and one owner could hold overlapping rows (README gap 3). | Application writes whole structures under a horse row lock; `trg_horse_ownership_guard_ins/upd` refuse a row whose owner overlaps itself or that would push the shares in force over its period above 100 %. Verified: 60/40 + 5 % refused; close-then-insert and same-day replace sequences accepted. |
| 8 | `horse_trainer_assignment` allowed two trainers for the same horse at the same time. | `trg_horse_trainer_assignment_overlap_ins/upd`. Change of trainer = end current assignment, then insert. |
| 9 | `jockey_contract` had no end >= start check and allowed overlapping contracts per jockey and entity. | `trg_jockey_contract_overlap_ins/upd` (both rules). |
| 10 | `participant_license` allowed several ACTIVE licences of the same type for one party over the same dates. | `trg_participant_license_overlap_ins/upd` (only ACTIVE rows compete, so suspended / expired history stays). |
| 11 | No place to keep fee amounts (registration fee, licence fees). | `reference_data.fee_schedule` with audit + version triggers; unique per entity, module and fee code. |

Notes for the application layer (no schema change needed):
* `horse_medical_record.notes` is `TEXT`; mapped with `columnDefinition = "TEXT"` so Hibernate's schema validation matches.
* `horse.status` and `participant_license.status` are ENUMs, mapped as `CHAR` strings like every other ENUM.
* Verified with Hibernate `hbm2ddl=validate` against the live schema: 20 entities, 39 repository queries.

## Found and fixed in Stage 4 (`26_stage4.sql`)

| # | Finding | Fix (verified on MySQL 8.0.46) |
|---|---|---|
| 12 | `race_meeting` is unique on (venue, meeting_code) only - two meetings at one venue on the same day were possible with different codes. | `trg_race_meeting_day_ins/upd`: one non-cancelled meeting per venue and day (a cancelled meeting can be replaced). |
| 13 | Two races of a meeting could share a start time. | `trg_race_start_ins/upd`. |
| 14 | `race_entry` is unique per race only - a horse could be entered in two races on the same day; horse / race of an entry could be re-pointed and scratched entries reinstated. | `trg_race_entry_one_run_ins/upd`. |
| 15 | `race_result` stayed editable after the result was official (settlement in Stage 5 depends on it). | `trg_race_result_official_upd/del`: rows with `official_at` set are immutable. |
| 16 | No posting rules for purse accounting. | `RACING / PURSE_COMMITMENT` (Dr 5100 / Cr 2300) and `PURSE_RELEASE` (reverse) plus the RACING `ENTRY_FEE`. |

Mapping notes: `race.race_no`, `race_entry.saddlecloth_no / draw_no`, `race_result.finish_position` are SMALLINT UNSIGNED
(`Short`); `race.distance_m`, `race_result.finish_time_ms` INT UNSIGNED (`Integer`); `race_result.steward_notes` TEXT.
`v_race_card` is mapped read-only. All 26 entities pass Hibernate `validate` against the live schema.

## Found and fixed in Stage 5 (`27_stage5.sql`)

| # | Finding | Fix (verified on MySQL 8.0.46) |
|---|---|---|
| 17 | `wager_ticket` could be inserted into a closed / settled pool, in another currency, and stake / pool / number changed after the sale; tickets could be deleted. | `trg_wager_ticket_guard_ins/upd/del`: only into an OPEN pool in its currency, sold fields immutable, status moves only forward (WON -> PAID), no deletes. |
| 18 | `ticket_selection` accepted a runner of another race (FK only checks the entry exists) or a scratched runner. | `trg_ticket_selection_guard_ins`; selections immutable (`_upd/_del`). |
| 19 | `pool_settlement` / `winning_dividend` were editable after dividends were declared. | `trg_pool_settlement_guard_*`, `trg_winning_dividend_guard_*`: immutable. |
| 20 | `betting_pool` race / bet type could be re-pointed and a SETTLED / VOID pool reopened; takeout changed after sales. | `trg_betting_pool_guard_upd`. |
| 21 | `prize_award` could reference a provisional result; amounts editable after approval. | `trg_prize_award_guard_ins/upd/del`: official result only, amounts fixed once APPROVED, PAID / REVERSED final, only CALCULATED rows deletable. |
| 22 | `prize_schedule` editable after prize money was awarded. | `trg_prize_schedule_guard_*`. |
| 23 | `ticket_payout` could be raised for a ticket that did not win; amounts editable after approval. | `trg_ticket_payout_guard_ins/upd/del`: WON tickets only, amounts fixed once APPROVED, PAID / CANCELLED final, no deletes. |
| 24 | No posting rules to move the pool liability into dividends payable, for breakage / minus pools, refunds, prize payments, tote withholding; the seeded `PRIZE_AWARD` rule would expense the purse a second time. | WAGERING `DIVIDENDS_DECLARED`, `BREAKAGE`, `MINUS_POOL`, `WAGER_REFUND`; PRIZE `PRIZE_UNAWARDED`, `PRIZE_PAYMENT`, `TICKET_PAYOUT`, `TICKET_TAX_WITHHELD`. Prize approval posts `PRIZE_AWARD` only for awards above the committed purse. |

Mapping notes: `ticket_selection.leg_no / selection_order` and `prize_schedule.finish_position` are SMALLINT UNSIGNED
(`Short`); `betting_pool.takeout_pct` DECIMAL(6,3). prizes-settlement-service maps `wagering.wager_ticket` and
`betting_pool` read-only. 27 entities (incl. the racing refs) pass Hibernate `validate`; 43 Stage 5 repository queries run.

## Found and fixed in Stage 6 (`28_stage6.sql`)

| # | Finding | Fix (verified on MySQL 8.0.46) |
|---|---|---|
| 25 | `membership_renewal` is unique on (member, period_start) only - overlapping years and edits after invoicing were possible; status could move backwards. | `trg_membership_renewal_guard_ins/upd/del`: no overlap, amounts fixed once invoiced, DUE -> INVOICED -> PAID / DUE -> WAIVED, only DUE deletable. |
| 26 | A member could be listed as their own dependent; member / dependent could be re-pointed; a cancelled membership reopened. | `trg_member_dependent_guard_*`, `trg_club_member_guard_upd`. |
| 27 | `reservation` allowed a table of another outlet, a party larger than the table, and two live bookings of one table at the same time. | `trg_reservation_guard_ins/upd`. |
| 28 | `pos_order_line` could reference another outlet's menu item and change after the bill was paid. | `trg_pos_order_line_guard_*`, `trg_pos_order_guard_upd`. |
| 29 | `event_booking` had no capacity check; `club_event.capacity` could drop below the seats booked. | `trg_event_booking_guard_ins/upd`, `trg_club_event_guard_upd`. |
| 30 | No posting rules for membership receipts, sales tax, member-account charges or event-booking cancellations. | MEMBERSHIP `MEMBERSHIP_RECEIPT`; HOSPITALITY `POS_SALES_TAX`, `POS_MEMBER_CHARGE`, `POS_MEMBER_TAX`, `EVENT_BOOKING_CANCEL`. |

Mapping notes: `membership_plan.max_guests`, `dining_table.seat_count`, `reservation.party_size` SMALLINT UNSIGNED (`Short`);
`outlet.capacity`, `club_event.capacity`, `event_booking.attendees` INT UNSIGNED (`Integer`); `pos_order_line.quantity`
DECIMAL(12,3). `club_event.status` / `event_booking.status` are VARCHAR (reference data CLUB_EVENT_STATUS /
EVENT_BOOKING_STATUS). 40 entities pass Hibernate `validate`; 55 Stage 6 repository queries parse.

## Found and fixed in Stage 7 (`29_stage7.sql`)

| # | Finding | Fix (verified on MySQL 8.0.46) |
|---|---|---|
| 31 | `purchase_requisition` had no lines - a requisition could not say what is needed, so it could never become an order. | New table `procurement.purchase_requisition_line` (line no, item, quantity, estimated cost, needed by) with audit and version triggers; lines only while the requisition is DRAFT. Table count 78. |
| 32 | `stock_movement` accepted any combination of from / to locations, a lot of another item, receipts of inactive items, negative stock, and could be updated or deleted. | `trg_stock_movement_guard_ins/upd/del`: locations fit the type, lot belongs to the item, inactive items not taken into stock, no negative stock at the source (per lot when given), ledger immutable. |
| 33 | SKU / unit of an item and item / number / cost of a lot could change after stock moved, rewriting history. | `trg_inventory_item_guard_upd`, `trg_stock_lot_guard_upd`. |
| 34 | Requisition and purchase-order status could jump anywhere; POs to PENDING / BLOCKED suppliers; lines changed after approval; cancel after goods were received. | `trg_purchase_requisition_guard_upd`, `trg_purchase_order_guard_ins/upd`, `trg_purchase_order_line_guard_*`: status flows, ACTIVE supplier, lines (except received qty) only while DRAFT, no cancel with POSTED receipts. |
| 35 | Goods receipts against unsent / closed orders, lines of another order, edits after posting. | `trg_goods_receipt_guard_ins/upd`, `trg_goods_receipt_line_guard_*`: SENT / PART_RECEIVED orders only, DRAFT -> POSTED -> REVERSED, line must belong to the receipt's order, lines only while DRAFT. |
| 36 | The seeded rules put every receipt, issue and adjustment on the feed accounts (1300 / 5300), and nothing reversed a receipt. | Reference domains INVENTORY_GL_CLASS / ITEM_CATEGORY_CLASS; 15 rules `GOODS_RECEIVED_FNB/_STORES`, `GOODS_RETURNED[_FNB/_STORES]`, `STOCK_ISSUE_*`, `STOCK_ADJUSTMENT_*`, `STOCK_GAIN[_*]`, `STOCK_RETURN[_*]`. |

Mapping notes: `purchase_order_line.line_no`, `purchase_requisition_line.line_no` and `supplier.payment_terms_days` are
SMALLINT UNSIGNED (`Short`); quantities DECIMAL(18,3), costs / prices DECIMAL(18,4). procurement-service maps
`inventory.inventory_item`, `item_category` and `stock_location` read-only. 20 entities pass Hibernate `validate`;
48 Stage 7 repository queries parse.

## Found and fixed in Stage 8 (`30_stage8.sql`)

| # | Finding | Fix (verified on MySQL 8.0.46) |
|---|---|---|
| 37 | Invoice lines were never checked against the gross amount; invoices, lines and amounts could change after approval / posting; status could jump. | `trg_ap_invoice_guard_*`, `trg_ar_invoice_guard_*`: lines (amount + tax) = gross on approval / posting, fixed once out of DRAFT, status flows; lines only while DRAFT (`trg_*_invoice_line_guard_*`). |
| 38 | Payments / receipts could exceed the invoice, be raised on unposted invoices, be edited or deleted. | `trg_ap_payment_guard_*`, `trg_ar_receipt_guard_*`: open balance (non-reversed total) never exceeded, POSTED / PART_PAID invoices only, amount fixed, PENDING -> EXECUTED / CLEARED -> REVERSED, no deletes. |
| 39 | An AP line could reference a PO line of another order; a supplier invoice could name another supplier's order or a PENDING supplier. | `trg_ap_invoice_guard_ins`, `trg_ap_invoice_line_guard_ins`. |
| 40 | `ap_payment` / `ar_receipt` did not say which bank account the money moved through, so treasury could not reconcile them. | `bank_account_id` (FK `treasury.bank_account`) on both. |
| 41 | `ar_invoice` had no link to the document it bills and no receivable account - module receivables (1200 members, 1210 other) could not be kept in AR. | `source_reference` (unique per entity and module), `receivable_account_id`, `accounted_by_source`; `ar_receipt.accounted_by_source`; new table `ar_import` (one row per taken-over event). Table count 79. |
| 42 | Bank statement lines and reconciliations had no state rules: amounts editable, a line matched twice, a journal line used twice, several open statements, completed statements editable. | `trg_bank_transaction_guard_*`, `trg_bank_reconciliation_guard_*`, `trg_bank_reconciliation_line_guard_*`, `trg_bank_account_guard_*` (one bank account per GL cash account). |
| 43 | An accounting event could only use its posting rule's two accounts. | `accounting_event_outbox.debit_account_code / credit_account_code`; finance-gl-service applies them after checking the account. |
| 44 | Stage 7 code: a goods receipt with several GL classes, and its reversal, reused one source reference - the outbox's unique key refused the second event. | References carry the class: `GRN-...-FEED`, reversal `GRN-...-R-FEED` (procurement-service). |

Mapping notes: `ap_invoice_line.line_no` / `ar_invoice_line.line_no` / `journal_line.line_no` SMALLINT UNSIGNED (`Short`);
journal amounts DECIMAL(19,4), sub-ledger amounts DECIMAL(18,2), reconciliation balances DECIMAL(19,2). The finance
services map procurement, inventory and GL tables read-only (`ApSupplierRef`, `ApPurchaseOrderLineRef`, `GlAccountRef`,
`BankAccountRef`, `TrJournalLineRef`). 22 entities pass Hibernate `validate`; 63 Stage 8 repository queries parse.

