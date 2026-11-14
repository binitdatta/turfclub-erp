# Delivery roadmap

Each stage ships as **one zip with folder paths** containing the new modules plus any changed shared
files; fixes made in earlier stages are always carried forward. Every module gets the same building
blocks: entry forms, tabular grids with filter/sort/paging, key/value maintenance, Excel export, REST API.

| Stage | Services (port) | Status |
|---|---|---|
| 1 | Foundation + **core-service** (8101) | **Delivered** |
| 2 | **finance-gl-service** (8102) + outbox relay in common | **Delivered** |
| 3 | **horse-registry-service** (8103), **racing-participants-service** (8104) | **Delivered** |
| 4 | **racing-operations-service** (8105) | **Delivered** |
| 5 | **wagering-service** (8106), **prizes-settlement-service** (8107) | **Delivered** |
| 6 | **membership-service** (8108), **hospitality-service** (8109) | **Delivered** |
| 7 | **inventory-service** (8110), **procurement-service** (8111) | **Delivered** |
| 8 | **finance-ap-service** (8112), **finance-ar-service** (8113), **treasury-service** (8114) | **Delivered** |
| 9 | **Python 3.12 LangGraph chatbot** (8120) | Next |

GL comes second, before the operational modules, because every operational module generates accounting
entries; building the posting API first means each later module is complete the day it lands.

---

## Stage 1 - Foundation + Enterprise Core (delivered)
* Schema fixed and verified on MySQL 8.0.46; extensions: `reference_data`, `integration` outbox, seed data.
* Keycloak realm: 32 roles with composites, PKCE web client, 15 service accounts, 11 test users - verified on 26.8.1.
* `turfclub-common`: security, actor-aware audit DataSource, Excel export, reference data, lookups, layout.
* core-service: legal entities, venues, parties + addresses, employees, business calendar, security register
  (users / roles / permissions / matrix / entity-scoped assignments), audit trail with diff, security events,
  business-exception queue, REST API.

## Stage 2 - General Ledger (delivered)
* Chart of accounts (tree with parent accounts, posting vs. header accounts), fiscal periods
  (OPEN / SOFT_CLOSED / CLOSED with period-overlap check), posting-rule maintenance.
* Manual journal entry: master-detail form, live debit/credit balance, save draft, **post** via
  `financial_gl.post_journal` on its own connection (the procedure issues its own `START TRANSACTION` - see
  SCHEMA-REVIEW), reversal via the new `reverse_journal` procedure (`23_gl_controls.sql`).
* `POST /api/v1/accounting-events` (client credentials, `SVC_GL_POST`) -> posting rule -> journal -> post; idempotent.
* Outbox relay + retry/back-off + business exception on failure, packaged in `turfclub-common`.
* Trial balance (`v_trial_balance`), account ledger drill-down, journal listing - all exportable.
* Seed chart of accounts for a turf club (wagering handle, takeout revenue, purse expense, F&B, feed inventory, GRNI...),
  fiscal periods 2026-2027 and posting rules for every event code the later stages will send.
* Accounting-events monitor (all modules' outbox) with retry; document numbering service for every module.

## Stage 3 - Horse Registry + Jockeys / Owners / Trainers (delivered)
* Horse registration (registration no, breed / colour / country from reference data), sire / dam pickers with
  pedigree rules (sire HORSE/COLT, dam MARE/FILLY, both foaled earlier, no cycles), 3-generation pedigree chart,
  offspring list, status lifecycle PENDING -> ACTIVE <-> SUSPENDED -> RETIRED / DECEASED.
* Ownership structures: complete set of shares from an effective date, exactly 100 %, horse row locked with
  `SELECT ... FOR UPDATE`, previous shares closed the day before, same-day structure replaced; history and
  ownership register; database guard triggers back the rules.
* Documents: upload to `turfclub.storage-root`, SHA-256 on upload, re-verify, download, expiry with 30-day alerts,
  documents register. Medical records with vet picker, notes, withdrawal-until and "clear to race".
* Race eligibility (`GET /api/v1/horses/{id}/eligibility?date=`): ACTIVE, ownership 100 %, no running withdrawal.
* Licences (jockey / trainer / owner / official) per issuing authority, one active licence per type and person,
  suspend / reinstate / revoke / renew, nightly expiry job + "Run expiry now", expiring-soon screen.
* Trainer assignments (licensed trainers only, change-of-trainer ends the previous assignment, horse row lock),
  jockey contracts (licensed jockeys, no overlap per entity, base fee immutable once accrued).
* Fee schedule maintenance (`/admin/fees`, every service) with seeded fees.
* Accounting events: `HORSE_REGISTRATION_FEE` (first activation), `LICENCE_FEE` (new active licence),
  `JOCKEY_CONTRACT_FEE` (contract with base fee > 0).

## Stage 4 - Race Operations (delivered)
* Race meetings only on open business-calendar days, one live meeting per venue and day; PLANNED -> OPEN (card
  published) -> COMPLETED / CANCELLED (races cancelled, declared purses released).
* Races (number, start in venue local time - unique per meeting, distance, surface, purse) and the live race card.
* Entries checked live over the other services' APIs with the `svc-racing` token: horse eligible on race day (ACTIVE,
  100 % owned, no medical withdrawal), trainer = horse's trainer on race day with a valid TRAINER licence, jockey with a
  valid JOCKEY licence and at least 20 minutes between rides, one run per horse per race day, field size limit.
  Saddlecloth numbers assigned; `RACE_ENTRY_FEE` charged to the main owner. Read-only `entry-check` API.
* Rider / weight changes, scratchings with a cut-off (60 min before the start), declaration re-checking every runner,
  barrier draw, `PURSE_COMMITMENT`; race officials need a valid OFFICIAL licence, a STEWARD is required to start and
  to certify; provisional and certified results (dead heats as 1, 1, 3), official results locked by trigger.
* Reports: race card (`v_race_card`) and results with Excel export, printable race card; API for Stage 5.

## Stage 5 - Wagering + Prizes & Settlement (delivered)
* Pools per race and bet type (WIN, PLACE, SHOW, EXACTA, QUINELLA, TRIFECTA) with takeout from the fee schedule;
  OPEN <-> SUSPENDED, closed automatically at the off (race RUNNING or start passed, venue time), voided with refunds
  when the race is cancelled.
* Ticket sales from the window or `POST /api/v1/tickets` (tote users or authorised sales-channel service accounts):
  idempotency key, runners from the race (none scratched), MIN_STAKE, WAGER_CHANNEL; `WAGER_HANDLE` per ticket.
* Settlement on the certified result only (racing API): scratch refunds, takeout, net pool, dividends per 1.00 with
  dead heats (net shared between winning combinations; PLACE / SHOW share the profit), breakage to the cent,
  minimum dividend 1.00 (minus pool), "no winning ticket" refunds; `TAKEOUT_REVENUE`, `DIVIDENDS_DECLARED`,
  `BREAKAGE` / `MINUS_POOL`, `WAGER_REFUND`. Settlements and dividends locked by trigger.
* Prize schedules generated from the purse (PRIZE_SPLIT_n), fixed once awarded. Prize awards from the certified result:
  dead heats share the positions they cover, jockey / trainer percentages, owners by ownership share on race day
  (horse registry API), withholding; approval posts only the difference to the purse already expensed at declaration
  (`PRIZE_AWARD` / `PRIZE_UNAWARDED`) plus `TAX_WITHHELD`; payment posts `PRIZE_PAYMENT`.
* Ticket payouts raised from wagering's winning tickets, withholding on large winnings (threshold + odds), winner
  identification, approve, pay (wagering marks the ticket PAID): `TICKET_PAYOUT`, `TICKET_TAX_WITHHELD`.
* Stays a business/settlement system - not a certified tote engine (see Our README, gap 2).

## Stage 6 - Club Membership + Restaurants, Reservations & Events (delivered)
* Plans (annual fee, guests per visit), applications (one membership per party, MBR-yyyy-nnnnnn), activation invoicing
  the first year (`MEMBERSHIP_FEE`), suspend / reinstate / cancel, plan change from the next renewal, dependents with
  access end dates, nightly expiry job.
* Renewals: bulk "generate renewals due" (RENEWAL_LEAD_DAYS before expiry), invoice (`MEMBERSHIP_FEE`, extends the
  membership, reactivates an EXPIRED member), waive, mark paid (`MEMBERSHIP_RECEIPT`); periods never overlap (trigger).
  AR invoices for renewals arrive with Stage 8.
* Member standing API (member or dependent, good standing today) used by hospitality before bookings and charges.
* Outlets with tables and menus (sales tax per TAX_CODE from TAX_RATE_*); reservations under an outlet lock: table
  given or the smallest free one that fits, no double booking (trigger), outlet capacity, members in good standing.
* POS bills: lines with price and tax copied at entry, submit / reopen / pay / void; CASH / CARD post `POS_SALE` +
  `POS_SALES_TAX`, member account posts `POS_MEMBER_CHARGE` + `POS_MEMBER_TAX`.
* Club events with price per attendee (fee schedule), publish / sold-out / complete / cancel; bookings hold places
  under an event lock (and trigger), members limited to 1 + plan guests, confirm charges `EVENT_BOOKING`, cancelling
  a confirmed booking posts `EVENT_BOOKING_CANCEL`.

## Stage 7 - Inventory Control + Purchasing (delivered)
* Categories with a GL class (FEED 1300 / 5300, FNB 1310 / 5200, STORES 1320 / 5500 - reference data
  ITEM_CATEGORY_CLASS), items (SKU / unit fixed once stock moved), locations per venue, lots with cost and expiry.
* Stock movement ledger (immutable): issue, transfer, count gain / loss, return to supplier; receipts only from goods
  receipts. Every movement locks the item row; no negative stock per location and lot (service and trigger).
  Valued at lot cost, else standard cost (receipts at the order price).
* Stock on hand (from `v_stock_on_hand`, valued at standard cost), reorder report (suggests ordering back up to twice
  the reorder point), movement register - all with export.
* Suppliers PENDING / ACTIVE / BLOCKED; requisitions with lines (new table `purchase_requisition_line`), also filled
  straight from inventory's reorder report; DRAFT -> SUBMITTED -> APPROVED / REJECTED; an approved requisition becomes
  a DRAFT purchase order for one supplier and CLOSES.
* Purchase orders PO-yyyy-nnnnnn: lines while DRAFT, approve (not by the user who raised it), send, cancel until goods
  arrive. Goods receipts GRN-yyyy-nnnnnn: drafted for everything outstanding, received / accepted / location per line,
  post (stock in through inventory's idempotent receipts API, PO line received qty, PART_RECEIVED / RECEIVED),
  reverse (stock back to the supplier, quantities and status rolled back).
* Accounting events per GL class: `GOODS_RECEIVED[_FNB|_STORES]` (Dr inventory / Cr 2110 goods received not invoiced),
  `GOODS_RETURNED*`, `STOCK_ISSUE*`, `STOCK_GAIN*`, `STOCK_ADJUSTMENT*`, `STOCK_RETURN*`.

## Stage 8 - Accounts Payable, Accounts Receivable, Treasury (delivered)
* Accounting events may name their own debit / credit account (GL checks it is an active posting account): AP lines
  post to their expense accounts, AR lines to their revenue accounts, payments and receipts to the bank's GL account.
* AP: supplier invoices against a purchase order (lines drafted from received, not yet invoiced value) or to expense
  accounts; lines (amount + tax) = gross; three-way match with MATCH_TOLERANCE_PCT; approval by a second user; posting
  clears 2110 GRNI up to the received value, the rest is price variance (5610), tax to 5650; payments (execute now or
  scheduled, reverse) never above the open balance; payment run; AP ageing; sub-ledger vs GL 2100.
* AR: customer invoices with revenue lines and sales tax (ARI-yyyy-nnnnnn), receipts (cleared or pending cheque,
  reverse), AR ageing, customer balance API; the module receivables (membership fees, entry / registration / licence
  fees, member charges, event bookings) are taken over from their posted events every minute - receivable account from
  the posting rule, settlements and cancellations made in the module applied automatically, exceptions listed;
  sub-ledger vs GL 1200 / 1210.
* Treasury: bank accounts on their GL cash accounts, statement upload (CSV / XLSX) or manual lines, bank charges and
  interest posted from the statement, reconciliation per statement (auto-match by amount and date window, manual match,
  outstanding GL items, opening + matched = closing), cash position.

## Stage 9 - LangGraph chatbot (Python 3.12)
* Flask app factory + blueprints, Keycloak PKCE login (stateless signed `state`), LangGraph agent on Claude.
* Tools call each service's `/api/v1` with `svc-chatbot` client credentials, filtered by the signed-in
  user's realm roles, so the bot never reveals data the user could not open in the UI.
* Example questions: "Race card for Saturday", "Outstanding payables for Prairie Feed", "Items below reorder point",
  "Who changed Blue Ridge Bloodstock's address last week?".
