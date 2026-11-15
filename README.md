# Rollingstone Turf Club ERP — Stage 9 (TurfBot: LangGraph assistant on the Anthropic Messages API)

Enterprise system for a year-round turf club: racing, horse registry, jockeys/owners/trainers,
wagering, prize distribution, club membership, restaurants/reservations/events, inventory,
purchasing and an integrated finance suite (GL, AP, AR, Treasury).

**Stack:** Spring Boot 3.5.9 · Java 21 · MySQL 8 (your 16-schema design + 3 extension schemas) ·
Keycloak 26 (one shared realm, PKCE for UIs, client credentials between services) ·
Thymeleaf + Bootstrap 5.3 "Bright Blue" theme · Apache POI Excel export.
**TurfBot** (Stage 9): Python 3.12 · Flask · LangGraph · Claude via the Anthropic Messages API - answers questions
from live ERP data, limited to the modules the signed-in user's Keycloak roles allow.

See [`docs/ROADMAP.md`](docs/ROADMAP.md) for all stages, [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
for the design and [`docs/SCHEMA-REVIEW.md`](docs/SCHEMA-REVIEW.md) for what was found and fixed in the schema.

---

## What is delivered

| Folder | Contents |
|---|---|
| `chatbot/` | **8120 (new) - TurfBot.** Flask app factory with blueprints `auth` (Keycloak PKCE, stateless signed state, JWKS-verified ID token, single sign-out), `chat` (streaming chat over SSE, conversations, Excel export of any lookup) and `admin` (`/usage`: cost by day / user / model, prompt-cache hit rate, lookups by tool, denied / failed calls, transcripts, Excel). LangGraph agent on Claude (`langchain-anthropic`) with 56 read-only tools over the services' `/api/v1` as `svc-chatbot`, offered only for the modules the user's roles open (audit tools for TC_AUDITOR / TC_ADMIN); prompt caching of tools + system prompt; token and cost accounting per call; tests with a local fake Messages API. See `chatbot/README.md`. |
| `database/` | Your scripts `sql/01..20` (one fix in `03`), `21` extensions, `22` seed, `23` GL controls, `24` GL seed, `25` Stage 3, `26` Stage 4, `27` Stage 5, `28` Stage 6, `29` Stage 7, **`31_stage9.sql`** (schema `chatbot`: conversations, messages, tool calls, LLM usage, append-only guards), `30_stage8.sql` (GL account overrides on accounting events, bank account on AP payments / AR receipts, source reference and receivable account on AR invoices, new table `ar_import`; reference domain AR_IMPORT_EVENT; GL accounts 4700 / 4800 / 5610 / 5620 / 5650; 8 AP / AR / treasury posting rules; settings; guard triggers on invoices, lines, payments, receipts, bank accounts, statement lines and reconciliations; demo bank account with two statement lines, a draft supplier invoice and a draft customer invoice). |
| `keycloak/` | `turfclub-realm.json` - unchanged; already has the `svc-chatbot` client (SVC_READ) and redirect URI `http://localhost:8120/*` on `turfclub-web`. |
| `turfclub-common/` | **Stage 9:** `deployed-stage=9`. **Stage 8 added** optional `debitAccountCode` / `creditAccountCode` on accounting events (`AccountingEventPublisher.publish(..., debit, credit)`, relay, contract), read-only `GlAccountRef` / `BankAccountRef`, `GlBalanceReader` (GL balances and a document's events for the sub-ledger checks), the shared `eventsTable` fragment, finance status badges, `deployed-stage=8`. **Stage 7 added** `InventoryGlClasses` (bean `inventoryClasses`: category -> GL class -> event code), purchasing / movement status badges and `deployed-stage=7`. **Stage 6 added** membership / reservation / POS / event status badges and `deployed-stage=6`. **Stage 5 added** read-only `RaceRef` / `RaceMeetingRef` / `RaceEntryRef` / `RaceResultRef`, `VenueRef.localNow()`, `ServiceApiClient.post(...)`, warning flash messages, ticket / settlement badges, `deployed-stage=5`. **Stage 4 added** `ServiceApiClient` (calls another service's API with this service's client-credentials token, URL from the module registry), `deployed-stage=4`, race status badges and print styles. **Stage 3 added** `HorseRef` + `/lookup/horses` picker, `fees/` (fee schedule entity, `FeeService`, `/admin/fees` screens in every service), `LookupService.defaultEntity()`, `turfclub.storage-root`, `deployed-stage=3`, new status badges and pedigree styles. |
| `core-service/` | **8101.** **New audit API** for TurfBot: `GET /api/v1/audit-events` (schema / table / record / actor / dates) and `GET /api/v1/parties/{id}/audit` (the party and its addresses), changed fields only - readable by TC_AUDITOR / TC_ADMIN and the clients in `turfclub.core.audit-api-clients` (default `service-account-svc-chatbot`), nobody else. |
| `finance-gl-service/` | **8102.** **Changed:** an accounting event may name the GL account that replaces its posting rule's debit or credit account (active posting account of the same entity). |
| `horse-registry-service/` | **8103.** Dashboard, horse register, registration form with sire/dam pickers, horse record (overview, ownership, documents, medical tabs), status lifecycle, pedigree chart, ownership structure entry, ownership register, documents register (upload / download / SHA-256 verify / expiry), medical register with withdrawals, REST API incl. race eligibility. |
| `racing-participants-service/` | **8104.** Dashboard, Jockeys / Trainers / Owners / Officials, all licences, expiring licences + expiry job, licence entry / suspend / reinstate / revoke / renew, trainer assignments (assign / change / end), jockey contracts, participant profile, REST API incl. licence check. |
| `racing-operations-service/` | **8105.** Dashboard, race meetings (only on open calendar days), race maintenance, live race card per meeting + printable card, entries with live checks against horse registry and participants, rider / weight changes, scratchings with cut-off, declaration with barrier draw, race officials (OFFICIAL licence), start, provisional and certified results, race-card and results reports, REST API incl. `entry-check`. |
| `wagering-service/` | **8106.** Dashboard, race board (pools, runners, totals per race), open / suspend / resume / close / void pools (auto-close at the off, auto-void on a cancelled race), sales window with idempotent tickets, ticket register and ticket page, settlement on the certified result with declared dividends (dead heats, scratch refunds, breakage, minus pools), pool and settlement reports with export, REST API incl. `POST /api/v1/tickets`. |
| `prizes-settlement-service/` | **8107.** Dashboard, races with prize schedules (generate from the purse, edit until awarded), prize money calculated from the certified result (dead heats, jockey / trainer shares, owners by ownership share on race day), approve and pay, prize award register, ticket payouts from wagering's winning tickets with withholding, winner identification, approve, pay at the window, REST API. |
| `membership-service/` | **8108.** Dashboard (expiring, renewals due), membership plans, applications, member page (activate - first year invoiced, suspend / reinstate / cancel, change plan, dependents, membership years with invoice / waive / paid / delete), renewals register with "generate renewals due" and "invoice all due", nightly expiry job, REST API incl. member standing. |
| `hospitality-service/` | **8109.** Dashboard (today's reservations, covers, open bills, sales, events), outlets with tables and menus maintained inline, reservations (auto table assignment, capacity, member standing, confirm / seat / complete / cancel / no-show), POS bills (lines with sales tax, submit / reopen / pay by cash, card or member account / void), club events with price and capacity, bookings (hold, confirm and charge, attended, cancel), exports, REST API. |
| `inventory-service/` | **8110.** Dashboard (stock value, below reorder, today's movements), items with stock by location, lots and latest movements, categories with GL class and stock locations maintained inline, stock on hand, reorder report, movement ledger, movement form (issue / transfer / count gain or loss / return to supplier), exports, REST API incl. the receipts / supplier-returns API used by purchasing. |
| `procurement-service/` | **8111.** **Fixed:** a goods receipt with items of several GL classes (and its reversal) gave every event the same source reference - the outbox refused the second; references are now `GRN-...-FEED`, `GRN-...-R-FEED`. Dashboard (to approve, open orders, value still to receive), suppliers (activate / block), requisitions with lines - also straight from the reorder report - submit / approve / reject / order from a supplier, purchase orders (lines, approve by a second user, send, cancel), goods receipts (draft everything outstanding, received / accepted / location per line, post into stock, reverse), exports, REST API. |
| `finance-ap-service/` | **8112 (new).** Dashboard (to approve, open, overdue, scheduled payments, sub-ledger vs GL 2100), supplier invoices (from a purchase order - lines drafted from what was received and not invoiced - or expense lines to any account), three-way match with tolerance, approve by a second user, post (GRNI / price variance / expense / tax events), payments out of a bank account (execute now or schedule, reverse), payment run, AP ageing, exports, REST API. |
| `finance-ar-service/` | **8113 (new).** Dashboard (open, overdue, cheques not cleared, import exceptions, sub-ledger vs GL 1200 / 1210), customer invoices with revenue lines and sales tax, post, receipts into a bank account (cleared or pending cheque, reverse), **module receivables**: every minute the posted membership fees, entry / registration / licence fees, member charges and event bookings become AR invoices (payments and cancellations made in the module settle them), AR ageing, exports, REST API. |
| `treasury-service/` | **8114 (new).** Cash position, bank accounts (one GL cash account each), statement upload (CSV / XLSX) and manual lines, bank charges / interest posted to the GL from the statement, reconciliation per statement (auto-match by amount and date window, manual match, outstanding GL items, complete), exports, REST API. |
| `scripts/` | `run-all.sh` (start/stop all fourteen jars **and TurfBot** when `chatbot/.venv` exists), `smoke-test.sh`, `-stage2` ... `-stage8`, **`smoke-test-stage9.sh`**. |

## 1. Database

**Upgrading your Stage 8 database** (keeps your data) — apply only the new script (re-runnable):
```bash
cd database
mysql -uroot -plocalroot < sql/31_stage9.sql
```
Expected last line: `Stage 9 applied  4  7` (chatbot tables, append-only guards).

From Stage 7, apply `30_stage8.sql` first - expected `Stage 8 applied  1  1  1  12  2` (bank accounts, AP invoices, AR invoices, AP / AR / treasury rules, override columns).
Demo: *Lakeside Commercial Bank - operating ****4821* on GL 1100 with two statement lines (a 15.00 fee, 3.42 interest),
Lakeshore's DRAFT invoice LB-88412 (450.00 linen hire, account 5500), DRAFT customer invoice ARI-yyyy-000001 to
Blue Ridge Bloodstock (stabling 1,200.00 + farrier 150.00, account 4800).

**Fresh install** (drops and recreates everything): `./install-db.sh --reset` → `Done. Table count: 83`.

**Twelve months of history (optional, for TurfBot and the videos)** — on a fresh install, with the services stopped:
`database/seed-history/seed-history.sh` writes a year of racing, wagering, prizes, membership, hospitality, inventory,
purchasing, AP, AR and treasury activity, starts the services with a fast outbox relay so *they* post the ~58,000
accounting events to the GL, then adds receipts, bank statements and monthly reconciliations. `--offline` does the
posting in-process when the services cannot run. See `database/seed-history/README.md`.

## 2. Keycloak

Nothing to change. Test users (password `Passw0rd!`):

| User | Realm roles | Use it to see |
|---|---|---|
| `registrar` | HORSE_MANAGE, PARTICIPANT_MANAGE, CORE_VIEW | the normal Stage 3 user - registers horses, owners, licences |
| `tcadmin` | TC_ADMIN | everything |
| `auditor` | TC_AUDITOR | read-only (all forms disabled, exports allowed) |
| `steward` | RACING_MANAGE, HORSE_VIEW, PARTICIPANT_VIEW, CORE_VIEW | race operations (declare, start, results) |
| `tote` | WAGERING_MANAGE, PRIZE_MANAGE, RACING_VIEW, CORE_VIEW | the Stage 5 user - pools, tickets, settlement, prizes, payouts |
| `memberdesk` | MEMBERSHIP_MANAGE, HOSPITALITY_VIEW, CORE_VIEW | the Stage 6 membership user |
| `hospitality` | HOSPITALITY_MANAGE, MEMBERSHIP_VIEW, INVENTORY_VIEW, CORE_VIEW | the Stage 6 restaurants & events user |
| `storekeeper` | INVENTORY_MANAGE, PROCUREMENT_VIEW, CORE_VIEW | the Stage 7 stores user - items, movements, counts |
| `buyer` | PROCUREMENT_MANAGE, INVENTORY_VIEW, CORE_VIEW | the Stage 7 purchasing user - requisitions, orders, receipts |
| `accountant` | GL / AP / AR / TREASURY | the Stage 8 finance user - invoices, payments, receipts, bank reconciliation, and the GL journals |

Service accounts `svc-wagering` / `svc-wagering-secret` and `svc-prizes` / `svc-prizes-secret` carry
`SVC_GL_POST` + `SVC_READ` (outbox relay and calls to the other services' APIs). `svc-wagering` may also sell tickets
through the API (`WAGER_SALES_CLIENTS`); `svc-prizes` may report tickets as paid (`WAGER_PAYMENT_CLIENT`); `svc-procurement`
books goods receipts into stock through inventory's API (`INVENTORY_RECEIPT_CLIENT`); `svc-ap`, `svc-ar` and `svc-treasury` relay their events to the GL. **Change every secret and password before any shared deployment.**

## 3. Build and run

```bash
bash scripts/run-all.sh stop          # stop the Stage 8 jars first (they hold ports 8101-8114)
mvn clean install                     # turfclub-common + 14 services (core-service has the new audit API)

cd chatbot                            # TurfBot, once
python3.12 -m venv .venv
.venv/bin/pip install -r requirements.txt
cp .env.example .env                  # set ANTHROPIC_API_KEY (and ANTHROPIC_MODEL if you use another model)
cd ..

bash scripts/run-all.sh               # starts the fourteen services and TurfBot (:8120); logs in logs/*.log
```
Or one terminal per service:
```bash
java -jar core-service/target/core-service-1.0.0-SNAPSHOT.jar                                   # :8101
java -jar finance-gl-service/target/finance-gl-service-1.0.0-SNAPSHOT.jar                       # :8102
java -jar horse-registry-service/target/horse-registry-service-1.0.0-SNAPSHOT.jar               # :8103
java -jar racing-participants-service/target/racing-participants-service-1.0.0-SNAPSHOT.jar     # :8104
java -jar racing-operations-service/target/racing-operations-service-1.0.0-SNAPSHOT.jar         # :8105
java -jar wagering-service/target/wagering-service-1.0.0-SNAPSHOT.jar                           # :8106
java -jar prizes-settlement-service/target/prizes-settlement-service-1.0.0-SNAPSHOT.jar         # :8107
java -jar membership-service/target/membership-service-1.0.0-SNAPSHOT.jar                       # :8108
java -jar hospitality-service/target/hospitality-service-1.0.0-SNAPSHOT.jar                     # :8109
java -jar inventory-service/target/inventory-service-1.0.0-SNAPSHOT.jar                         # :8110
java -jar procurement-service/target/procurement-service-1.0.0-SNAPSHOT.jar                     # :8111
java -jar finance-ap-service/target/finance-ap-service-1.0.0-SNAPSHOT.jar                       # :8112
java -jar finance-ar-service/target/finance-ar-service-1.0.0-SNAPSHOT.jar                       # :8113
java -jar treasury-service/target/treasury-service-1.0.0-SNAPSHOT.jar                           # :8114
```
Overrides (as `--NAME=value` or env vars): `MYSQL_HOST`, `MYSQL_PORT`, `MYSQL_USER`, `MYSQL_PASSWORD`,
`KEYCLOAK_ISSUER`, `GL_URL`, `SVC_CLIENT_SECRET`, `JPA_DDL_AUTO`, `HORSE_PORT`, `PARTICIPANT_PORT`,
`TURFCLUB_STORAGE_ROOT` (uploads; default `~/turfclub-data/uploads`), `MAX_UPLOAD_SIZE` (default `20MB`),
`LICENCE_EXPIRY_CRON` (default `0 5 1 * * *`, UTC), `RACING_PORT`, `SCRATCH_CUTOFF_MINUTES` (60), `JOCKEY_GAP_MINUTES` (20),
`MAX_RUNNERS` (14), `MIN_RUNNERS` (2), `WAGERING_PORT`, `PRIZE_PORT`, `POOL_AUTO_CLOSE_MS` (30000), `WAGER_SALES_CLIENTS`,
`WAGER_PAYMENT_CLIENT`, `MEMBERSHIP_PORT`, `HOSPITALITY_PORT`, `MEMBERSHIP_EXPIRY_CRON` (default `0 15 1 * * *`, UTC), `INVENTORY_PORT`, `PROCUREMENT_PORT`, `INVENTORY_RECEIPT_CLIENT`, `PROCUREMENT_SEPARATE_APPROVER` (default `true`), `AP_PORT`, `AR_PORT`, `TREASURY_PORT`, `AP_SEPARATE_APPROVER` (default `true`), `AR_IMPORT_MS` (default `60000`), `TREASURY_MAX_STATEMENT_LINES` (5000). Services find each other's APIs through the module registry (`TURFCLUB_MODULES_<n>_URL` to override).

## 4. Verify

```bash
bash scripts/smoke-test.sh           # Stage 1 - 8 passed
bash scripts/smoke-test-stage2.sh    # Stage 2 - 8 passed
bash scripts/smoke-test-stage3.sh    # Stage 3 - 17 passed (needs GL, horse and participants running)
bash scripts/smoke-test-stage4.sh    # Stage 4 - 14 passed (needs GL, horse, participants and racing running)
bash scripts/smoke-test-stage5.sh    # Stage 5 - 19 passed (needs GL, racing, wagering and prizes running)
bash scripts/smoke-test-stage6.sh    # Stage 6 - 17 passed (needs GL, membership and hospitality running)
bash scripts/smoke-test-stage7.sh    # Stage 7 - 23 passed (needs GL, inventory and procurement running)
bash scripts/smoke-test-stage8.sh    # Stage 8 - 20 passed, 22 with membership running (needs GL, AP, AR and treasury)
bash scripts/smoke-test-stage9.sh    # Stage 9 - 13 passed + one per running module (needs core and TurfBot)
(cd chatbot && .venv/bin/python -m pytest -q)   # TurfBot - 35 passed (MySQL, no API key needed)
```
The Stage 5 smoke test sells one 2.00 WIN ticket (channel TELEPHONE) on the next race taking bets each time it runs.
Stage 4 smoke test: health · 401 · meetings and race card API · **live entry checks across services** (Midnight Rose +
Sofia accepted for R2 with the trainer resolved by participants; Thunder Road refused in R1 - one run per race day;
Hannah refused as jockey - no JOCKEY licence; a PENDING horse refused by the horse registry) · three database guards ·
RACING outbox event relayed and posted.
Stage 3 smoke test: both health checks · 401 without token · horse list / pedigree / 100 % ownership via API ·
eligibility (Thunder Road yes, a temporary PENDING horse no) · licence check (Sofia yes, Hannah as jockey no) · current
trainer · participant summary · three database guards refuse bad rows · HORSE and PARTICIPANT outbox events
relayed by their own services and posted in the GL.

### Stage 9 walk-through - TurfBot http://localhost:8120
1. Sign in as `steward` → *Race card for Saturday* (no racing that day: TurfBot names the next meeting) → *Race card for 2026-11-07*.
   The lookups appear as chips (rows, ms, Excel download of the full rows); the answer streams in below.
2. Sign out, sign in as `accountant` → *Outstanding payables for Prairie Feed*, *What does Blue Ridge Bloodstock owe us?*,
   *What is our cash position?*. Then *Race card for Saturday* → racing is not in the accountant's roles.
3. `storekeeper` → *Items below reorder point*. `auditor` → *Who changed Blue Ridge Bloodstock's address last week?*
   (change an address in the core portal first to have something to find).
4. As `auditor` or `tcadmin` open **Usage & audit**: cost per day / user, prompt-cache hit rate (the second question
   in a session reads the tools and instructions from the cache), every lookup with arguments and status, any transcript.

### Stage 8 walk-through - AP http://localhost:8112, AR http://localhost:8113, treasury http://localhost:8114 (`accountant`, second approver `tcadmin`)
1. Purchasing first: receive PO-yyyy-000001 (Stage 7 walk-through step 3, e.g. 55 bags of oats accepted) so there is something to invoice.
2. AP → **Enter an invoice**: PRAIRIE, PO-yyyy-000001, number *PF-2201*, copy PO lines → one line for the received oats at the
   order price. Add the shavings line by hand at 10 % above → **Approve** → refused (over the received value + 2 %). Remove it →
   **Approve** as `accountant` refused (you entered it) → `tcadmin` approves → **Post to the GL** → AP_INVOICE_POSTED clears 2110.
3. On the invoice: **Pay** from Lakeside, execute now → AP_PAYMENT (Dr 2100 / Cr 1100), invoice PAID. Seeded LB-88412 (entered by the seed
   script, so `accountant` may approve it): **Approve** → **Post** → AP_INVOICE_EXPENSE debits 5500.
4. AR → ARI-yyyy-000001 → **Post to the GL** (Dr 1210 / Cr 4800) → record 1,000.00 into Lakeside → PART_PAID; record a pending
   cheque for the rest, then **clear** it → PAID. **Module receivables**: membership fees and member charges posted since
   Stage 6 appear as invoices within a minute (receivable 1200).
5. Treasury → the bank account → upload a CSV (`date,reference,amount,description`, e.g. the AP payment and AR receipts) →
   **Reconciliations** → start one for today with the statement closing balance → **Auto-match** → the fee line has no GL line →
   **Post bank charge** → after a few seconds match it → **Complete** when the difference is 0.
6. AP / AR dashboards: sub-ledger vs GL; GL (`accountant`) → Accounting Events: every event POSTED, overrides visible in the journals.

### Stage 7 walk-through - inventory http://localhost:8110 (`storekeeper`), purchasing http://localhost:8111 (`buyer`, approve as `tcadmin`)
1. Inventory → **Reorder Report**: oats, shavings, ribeye, beer at or below the reorder point.
2. Purchasing → **Requisition from reorder report** (requested by Marcus Bell) → lines filled → **Submit** → **Approve** →
   *Order this requisition* from LAKESHORE → DRAFT purchase order → **Approve** as `buyer` is refused (you raised it) →
   sign in as `tcadmin` → **Approve** → **Mark sent**.
3. Open PO-yyyy-000001 (SENT, PRAIRIE) → *Receive goods* (received by Marcus Bell, into FEED-BARN) → draft receipt →
   change the oats line to received 60 / accepted 55 → **Post into stock** → PO PART_RECEIVED, 5 oats still outstanding.
4. Inventory → oats → stock rose by 55 at FEED-BARN; **Issue** 10 bags → STOCK_ISSUE; KITCHEN ribeye count loss of 1 →
   STOCK_ADJUSTMENT_FNB; transfer beer CELLAR → KITCHEN (no GL).
5. Purchasing → the receipt → **Reverse (return to supplier)** → stock goes back out, PO returns to SENT.
6. GL (`accountant`) → Accounting Events: GOODS_RECEIVED, STOCK_ISSUE, STOCK_ADJUSTMENT_FNB, GOODS_RETURNED - POSTED
   (Dr 1300 Feed inventory / Cr 2110 Goods received not invoiced for the receipt).

### Stage 6 walk-through - membership http://localhost:8108 (`memberdesk`), hospitality http://localhost:8109 (`hospitality`)
1. Membership → **Members** → Grace Lindqvist (APPLIED) → **Activate** → first year invoiced (MEMBERSHIP_FEE); add a dependent.
2. **Renewals** → **Generate renewals due** → Oliver Grant's next year (DUE) → **Invoice all due** → mark one paid.
3. Hospitality → **Reservations** → new: Paddock Grill tomorrow 19:00, party 4, member Evelyn → table T3 chosen; a second
   party of 4 at 19:30 takes T4. Suspend Oliver in Membership and try to book him → refused (not in good standing).
4. Open the reservation → **Seat** → **Open bill** → add steak, wine → **Submit bill** → pay by MEMBER_ACCOUNT.
5. **Club Events** → the luncheon → book Evelyn for 5 → refused (FULL allows 3 guests); for 4 → places held → **Confirm** (4 x 85.00).
6. GL (`accountant`) → Accounting Events: MEMBERSHIP_FEE, MEMBERSHIP_RECEIPT, POS_MEMBER_CHARGE, POS_MEMBER_TAX, EVENT_BOOKING - POSTED.

### Stage 5 walk-through - wagering http://localhost:8106 and prizes http://localhost:8107 (`tote`), racing 8105 (`steward`)
1. Wagering → **Race Board** → *Rollingstone Tote Trial* (Sunday): six OPEN pools, three runners → **Sell ticket** a few
   times (WIN on 2, PLACE on 1, EXACTA 2-1, TRIFECTA 2-1-3 ...).
2. Racing (`steward`) → that meeting → R1 → **Declare field** → **Start race** → **Enter results** (e.g. Midnight Rose 1,
   Northern Star 2, Thunder Road 3) → **Save & certify**. The pools close on their own within 30 s of the start.
3. Wagering → the race → **Settle race** → dividends per 1.00 appear; tickets become WON / LOST.
4. Prizes → **Races** → the race → **Calculate** → owner / jockey / trainer lines (Midnight Rose's owners 60 / 40) →
   **Approve** → **Pay all approved**. **Load winning tickets** → approve / pay each payout.
5. GL (`accountant`) → Accounting Events: WAGER_HANDLE per ticket, TAKEOUT_REVENUE, DIVIDENDS_DECLARED, BREAKAGE (when there is any),
   PRIZE_UNAWARDED (purse not fully awarded - a three-runner field), PRIZE_PAYMENT, TICKET_PAYOUT - all POSTED.

### Stage 4 walk-through - http://localhost:8105 (sign in as `steward`, or `tcadmin`)
1. **Race Meetings** → the demo meeting `MAIN-yyyymmdd` (PLANNED): three races, Thunder Road already in R3.
2. **Open race** R2 → *Enter a horse*: Midnight Rose, jockey *Sofia*, trainer blank → accepted with saddlecloth 1;
   *"Entry fee 150.00 USD charged to Blue Ridge Bloodstock LLC (ENT-n)"* - the trainer was looked up in Participants.
3. Same form: Thunder Road → refused *"already runs in R3 ... (one run per race day)"*; Northern Star with jockey
   *Hannah* → refused *"holds no valid JOCKEY licence"*. Then Northern Star with jockey *Declan* → accepted.
4. Meeting page → **Publish card** (OPEN). R2 → **Declare field** → draw numbers appear; *"PURSE_COMMITMENT 40000.00
   USD sent to the GL (PURSE-n)"*. Declaring R3 (one runner) is refused: *"needs at least 2 runners"*.
5. R2 → *Race officials*: Priya Raman as STEWARD (she holds an OFFICIAL licence); Hannah is refused.
6. **Start race** → **Enter results**: Midnight Rose 1, `1:36.210`; Northern Star 2, `1:36.950` → *Save provisional* →
   *Save & certify* → R2 OFFICIAL; the result can no longer be changed (database trigger). **Results** → Export.
7. Cancel R1 and R3 (R3's runner is scratched) → meeting **Complete meeting**. **Print card** gives the printable card;
   **Race Card** report → Export.
8. GL (8102, `accountant`) → Accounting Events: two RACE_ENTRY_FEE and one PURSE_COMMITMENT posted
   (Dr 5100 Purse & prize money expense / Cr 2300 Prize money payable).

### Stage 3 walk-through (sign in as `registrar`)

**Horse Registry — http://localhost:8103**
1. **Horses** → open **Silver Belle** (PENDING) → **Activate** → refused: *"Ownership in force today totals 0 %"*.
2. **Ownership** tab → **Set ownership structure**: Blue Ridge Bloodstock 70, Evelyn Hart 25 → total shows 95 in red →
   Save → *"Shares must total exactly 100 %"*. Change Evelyn to 30 → Save.
3. **Activate** again → *"PENDING -> ACTIVE. Registration fee 500.00 USD sent to the GL (HREG-RSTC-H-0004)"*.
   In the GL (as `accountant`) **Accounting Events** shows it POSTED within a few seconds; the journal is
   Dr 1210 Accounts receivable - other / Cr 4500 Race entry & registration fees, party Blue Ridge Bloodstock (largest share).
4. **Register horse**: registration no *RSTC-H-0005*, name *Storm Chaser*, sex FILLY, foaled 1 Jan 2014, sire picker →
   type *nor* (only HORSE/COLT are offered) → Northern Star, dam → Silver Belle → Save → refused: *"Sire Northern Star
   was foaled on 2015-03-10 - a parent must be foaled before the horse"*. Change the foaling date to 2024-03-01 → saved as PENDING.
5. Open **Thunder Road** → **Pedigree**: Northern Star / Midnight Rose as parents, unknown grandparents shown dashed;
   Northern Star's record lists Thunder Road (and now Storm Chaser) as offspring.
6. **Documents** tab → upload a PDF as Passport with an expiry in 2 weeks → SHA-256 shown, **EXPIRING** badge;
   click the shield → *"verified - checksum matches"*. **Documents** menu → *Expiring in 30 days* lists it → Export.
7. Midnight Rose → **Medical** tab → Add record: Treatment, vet *Okafor*, withdrawn until tomorrow 18:00 (UTC) → the horse
   shows **WITHDRAWN** and *"Not eligible to race today"*; **Medical Records** → *Withdrawn now* lists it. Back on the
   Medical tab, the green *clear to race* button ends the withdrawal.
8. Midnight Rose → **Ownership** → new structure effective next month 50/50 → history shows the 60/40 rows ending the day before.

**Participants — http://localhost:8104**
1. **Expiring Licences** → Declan O'Rourke's NJC licence (ends 2026-11-15) → **Renew** → holder, type and authority
   pre-filled, valid from 2026-11-16 → enter a new licence no (e.g. *NJC-55102-R1*) → Save → ACTIVE, and
   *"Licence fee 250.00 USD sent to the GL (LIC-n)"* (Dr 1210 / Cr 4600 Licence fees).
2. **New licence**: Hannah Whitfield, JOCKEY, any number → saves (different type). Try another TRAINER licence for her
   with overlapping dates → *"already holds an active trainer licence"*.
3. Open Hannah's new JOCKEY licence → **Suspend** → **Reinstate**; **Revoke** is final.
4. **Trainer Assignments** → **Assign / change trainer**: horse Northern Star, trainer picker lists licensed trainers only →
   pick Hannah → *"already trains"*. Give Declan a TRAINER licence first (as in step 2), then assign him to Northern Star
   from next week → Hannah's assignment ends the day before.
5. **Jockey Contracts** → New: Sofia Marquez, RSTC, base fee 12,000 → *"Base fee 12000.00 USD accrued to the GL (JCT-n)"*
   (Dr 5400 Jockey fees / Cr 2100 Accounts payable). The saved contract is read-only except **End contract**.
6. Click any name → participant profile with licences, horses in training and contracts.
7. **Fee Schedule** (Administration) → change *LICENCE_OWNER* to 175 → the next owner licence charges 175.

Every grid has **Export** (current filter and sort → .xlsx). The core portal (8101) audit trail shows each change
with the Keycloak user; scheduled expiry runs as `system:licence-expiry`.

## Ports (all stages)

| Port | Service | Stage | | Port | Service | Stage |
|---|---|---|---|---|---|---|
| 8080 | Keycloak | 1 | | 8108 | membership-service | 6 |
| 8101 | core-service (portal) | 1 | | 8109 | hospitality-service | 6 |
| 8102 | finance-gl-service | 2 | | 8110 | inventory-service | 7 |
| 8103 | horse-registry-service | 3 | | 8111 | procurement-service | 7 |
| 8104 | racing-participants-service | 3 | | 8112 | finance-ap-service | **8** |
| 8105 | racing-operations-service | 4 | | 8113 | finance-ar-service | **8** |
| 8106 | wagering-service | 5 | | 8114 | treasury-service | **8** |
| 8107 | prizes-settlement-service | 5 | | 8120 | LangGraph chatbot (Python) | 9 |

## Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `Schema-validation: wrong column type ...` at startup | Send me the full line. Workaround while diagnosing: `--JPA_DDL_AUTO=none`. |
| `Schema-validation: missing table [reference_data.fee_schedule]` | `25_stage3.sql` not applied. Core and GL validate it too (shared `FeeSchedule` entity), so apply it before restarting them. |
| `Unable to resolve the Configuration with the provided Issuer` | Keycloak not reachable at `KEYCLOAK_ISSUER`, or realm not imported. |
| Upload fails with *Maximum upload size exceeded* | File larger than `MAX_UPLOAD_SIZE` (20 MB). |
| *Could not store the file* | `TURFCLUB_STORAGE_ROOT` not writable by the user running the jar. |
| Fee event stays PENDING in GL → Accounting Events | The service's relay can't reach the GL (`GL_URL`) or the GL is down; it retries with back-off. |
| Activation says *No active HORSE / REGISTRATION_FEE fee* | Fee missing or inactive under Fee Schedule - the horse is still activated, nothing is charged. |
| Entry refused: *Horse Registry is not reachable at http://localhost:8103* | Race operations checks entries live - start horse-registry-service (and racing-participants-service for trainers / licences). |
| Race times shifted by 5-6 hours (13:00 shows as 07:00) | A service still has `hibernate.jdbc.time_zone` or lacks `preserveInstants=false` in its JDBC URL - all fourteen `application.yml` files carry the Stage 4 settings. |
| Settle / Calculate refused: *... is DECLARED in race operations* | Pools and prize money settle on the certified result only - the stewards must certify the race first. |
| *Race Operations is not reachable at http://localhost:8105* in wagering or prizes | Start racing-operations-service; prizes also needs horse-registry-service (owners) and wagering-service (winning tickets). |
| *Wagering has no winning ticket for ...* | Settle the race's pools in Wagering before loading payouts. |
| Reservation / booking refused: *... not in good standing* | The member is APPLIED, SUSPENDED, EXPIRED or past the expiry date in Membership - activate or renew there. |
| *Club Membership is not reachable at http://localhost:8108* in hospitality | Start membership-service - member checks are made live. |
| *No table for N is free ...* | Every fitting table is booked for that time - pick another time, or a table manually after freeing one. |
| Approve payout refused: *identify the winner first* | Tax is withheld (winnings above TICKET_WITHHOLDING_THRESHOLD at 300x odds) - pick the winner on the payout page. |
| *... is not an open business day at MAIN* | Open the day under Core > Business Calendar (calendar seed covers Oct-Nov 2026). |
| Scratch refused: *The scratch deadline was ...* | Within `SCRATCH_CUTOFF_MINUTES` of the start (venue local time). |
| Goods receipt post fails: *Inventory Control is not reachable at http://localhost:8110* | Start inventory-service - stock is booked there. Posting again later is safe (the receipts API is idempotent). |
| Post refused: *... over-receipt* / *only N outstanding* | Another receipt was posted for the same order line meanwhile - lower the accepted quantity. |
| Reverse refused: *Not enough stock at the location* | The goods were already issued or moved - return what is left with a RETURN movement in Inventory instead. |
| Approve refused: *You raised PO-... - another buyer must approve it* | Segregation of duties - approve as another user (`tcadmin`), or set `PROCUREMENT_SEPARATE_APPROVER=false` for a single-user lab. |
| Requisition from reorder report: *Inventory Control is not reachable* | Start inventory-service (the reorder list comes from its API). |
| Event FAILED in GL: *Account 5620 does not exist / is not an active posting account* | The override account named by AP / AR / treasury is missing or inactive in the chart of accounts - fix it under GL > Accounts; the relay retries. |
| AP approve refused: *... is invoiced at X but only Y has been received* | Three-way match: receive the goods first (Purchasing), or the invoice is above the order price - beyond MATCH_TOLERANCE_PCT (Admin > Fees, AP). |
| AP approve refused: *You entered this invoice* | Segregation of duties - approve as another user (`tcadmin`) or set `AP_SEPARATE_APPROVER=false` for a single-user lab. |
| AR import shows SKIPPED | The event had no party, its invoice was not found, or a settlement / credit was more than the open balance - settle it by hand in AR. |
| Reconciliation will not complete | Every statement line up to the statement date must be matched, and opening + matched must equal the closing balance (difference shown on the page). |
| Statement upload: *date not understood* | Use yyyy-mm-dd or mm/dd/yyyy in the first column; amounts negative for money out. |
| Logging into one service logs you out of another | Each service has its own session cookie (`TC_CORE_SID`, `TC_GL_SID`, `TC_HORSE_SID`, `TC_PARTICIPANT_SID`, `TC_RACING_SID`, `TC_WAGERING_SID`, `TC_PRIZE_SID`, `TC_MEMBERSHIP_SID`, `TC_HOSPITALITY_SID`, `TC_INVENTORY_SID`, `TC_PROCUREMENT_SID`, `TC_AP_SID`, `TC_AR_SID`, `TC_TREASURY_SID`). |
| `Access denied` after a role change | Roles are read from the token — sign out and back in. |
| TurfBot: *ANTHROPIC_API_KEY is not set* / *The Anthropic API key was rejected* | Put a valid key in `chatbot/.env` and restart TurfBot. |
| TurfBot: *The model '...' is not available to this API key* | Set `ANTHROPIC_MODEL` in `chatbot/.env` to a model your key can use. |
| TurfBot: *rate limit* / *overloaded* | Anthropic-side limits; wait and ask again (retries: `ANTHROPIC_MAX_RETRIES`). |
| TurfBot lookup chip: *The ... service is not running* | Start that service - TurfBot reads live data only. |
| TurfBot lookup chip: *refused the chatbot's service account (HTTP 403)* on the audit tools | core-service not rebuilt with Stage 9 (audit API), or `turfclub.core.audit-api-clients` does not list `service-account-svc-chatbot`. |
| TurfBot sign-in: *Invalid parameter: redirect_uri* | `turfclub-web` in Keycloak lacks `http://localhost:8120/*` (re-import the realm) or `CHATBOT_BASE_URL` differs from the browser URL. |
| TurfBot sign-in: *took longer than 10 minutes* / *not issued by TurfBot* | The signed state expired or `FLASK_SECRET_KEY` changed between /login and /callback - sign in again. |
