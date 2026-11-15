# Seed history - twelve months of Rollingstone Turf Club

A generator that turns a freshly installed database into a club that has been trading for a year: about **65 race
meetings, 440 races, 3,800 runners, 17,000 tote tickets, 7,000 prize-money payments, 190 members, 3,200 restaurant and
bar bills, 220 purchase orders, 270 supplier invoices, 7,000 customer invoices with 6,300 receipts, 13,900 bank
statement lines and 12 completed bank reconciliations** - every row written the way the services write it, every guard
trigger left on, and every amount of money posted to the General Ledger **by the services' own outbox relays**.

It exists to give TurfBot (the agentic chatbot) and the demo videos real data to work on: trends, ageing, outliers,
exceptions and a handful of planted stories.

## Run it

```bash
database/install-db.sh --reset                 # a fresh database - the generator refuses a used one
bash scripts/run-all.sh stop                   # services stopped while the history is written
database/seed-history/seed-history.sh          # about 15-30 minutes end to end
```

The script creates its own Python environment (`database/seed-history/.venv`, PyMySQL + tzdata) and then:

| Step | What happens | Time |
|---|---|---|
| Phase 1 | One simulated day at a time, 365 days, every module (below). Money movements are written only as PENDING rows in `integration.accounting_event_outbox` - about 52,000 of them (58,000 with phase 2). | ~2 min |
| Start services | `scripts/run-all.sh` with a fast relay: `-Dturfclub.outbox.batch-size=500 -Dturfclub.outbox.poll-ms=250 -Dturfclub.ar.import-ms=2000` (passed through `JAVA_TOOL_OPTIONS`). | ~1 min |
| Wait | Each service's OutboxRelay delivers its own events to finance-gl-service (`POST /api/v1/accounting-events`), which turns every event into a posted two-line journal; the AR import (finance-ar-service) takes the receivables into AR. The script prints progress until nothing is pending. | 5-20 min |
| Phase 2 | Customer receipts on the imported invoices (members settle monthly, owners pay fees, five cheques bounce, Blue Ridge Bloodstock stops paying), the year's bank statement lines, and the bank's monthly charges and interest (posted by treasury, like *Post to GL*). | ~1 min |
| Wait | The relays post phase 2. | 1-3 min |
| Phase 3 | A bank reconciliation per month - every statement line matched to its posted GL line on 1100, opening + matched = closing, COMPLETED - then months before last month are SOFT_CLOSED. | < 1 min |
| Checks | `check` (business rules the services enforce in Java) and `report` (counts, outbox status, trial balance). | seconds |

The services stay up afterwards with the fast relay settings; restart them normally when you like
(`bash scripts/run-all.sh stop && bash scripts/run-all.sh`).

**Prerequisites** - Python 3.10+, MySQL (`MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_USER` / `MYSQL_PWD`, defaults
`localhost` / `3306` / `root` / `localroot`), the built jars (`mvn clean install`) and Keycloak with the `turfclub` realm.

### Options

| Option | |
|---|---|
| `--offline` | No services: the outbox is posted and the AR import run **in-process** by `seedgen/offline.py`, a line-by-line port of OutboxRelay, AccountingEventService and ImportService (same AEV journals, same `post_journal` procedure, same AR invoices). Use it when you cannot run the services; ~10 minutes. |
| `--seed N` | Another history. The same seed on a fresh install gives the same history row for row (tickets, results, events, audit trail). |
| `--today YYYY-MM-DD` | Treat that day as the install date. Default: today at the venue (America/Chicago). The window is today - 364 days .. yesterday. |
| `--scale X` | Multiplies the number of horses and members (default 1.0). |

Steps can also be run one by one: `.venv/bin/python seed_history.py phase1 | wait | phase2 | phase3 | check | report | offline-relay`.

## What the year contains

**Go-live (first day of the window)** - two more fiscal periods, GL accounts 4900 Media rights & sponsorship, 5700
Salaries, 5710 Utilities, 5720 Insurance, 5730 Professional & vet services; business calendar; 25 staff; 22 jockeys,
14 trainers, 78 owners (a quarter of them syndicates and bloodstock companies), 8 officials and 3 vets with this year's
licences (licence fees invoiced); three retained jockeys (contract fees); 8 more suppliers, 22 more stock items and
opening stock; ~150 established members whose membership years fall due through the year; 166 horses with owners,
trainers, passports and vaccination certificates (PDFs written to the horse-registry storage root,
`TURFCLUB_STORAGE_ROOT`, default `~/turfclub-data/uploads`) - registration fees invoiced to the main owners; opening
balances (bank, cash floats, stock) by journal.

**Racing (steward, tote, registrar)** - a meeting every Saturday plus summer Sundays, none over Christmas / New Year.
Each meeting follows the services' life cycle: card created four weeks out, prize schedule (PRIZE_SPLIT_1..5) two weeks
out, published a week out, entries over the entry window (RACE_ENTRY_FEE to the main owner), scratchings, declaration
two days out (barrier draw, PURSE_COMMITMENT, officials), pools opened the evening before (online / phone / app bets
overnight), race day: vet and late scratchings, sales by channel up to the off, off (RUNNING, pools closed by
`system:pool-close`), provisional result, stewards' certification (dead heats, disqualifications, pulled-up horses),
post-race drug test, settlement of six pools with the real dividend arithmetic (refunds, breakage, minus pools),
ticket payouts at the windows, prize money calculated, approved and paid (owners by share, 10 % trainer, 10 % jockey).
New horses arrive all year (a juvenile crop in spring), some are sold, change stables, are injured (medical withdrawals
keep them out), retire.

**Club (memberdesk, hospitality)** - renewals raised 30 days ahead, invoiced, paid or waived; lapsed members expire and
are cancelled; new applications, busier in spring; dependents. Paddock Grill and Winners Bar bills every race day and
Wednesday-Sunday evenings, ~30 % charged to member accounts; table reservations with no-shows and cancellations;
monthly members' luncheons, gala dinners, brunches, tastings and jazz nights in the Grandstand Pavilion with bookings,
cancellations, sell-outs and attendance.

**Supply chain and payables (storekeeper, buyer, accountant, tcadmin)** - weekly issues to the barns, kitchen and
cellar; month-end stocktake adjustments; reorders as requisition -> one PO per supplier -> goods receipt (partial
deliveries, damaged goods) -> supplier invoice with three-way match (some billed slightly above the PO price -> price
variance) approved by a second user and posted; utilities, security, vet cover and quarterly insurance invoices; a
payment run every Thursday.

**Finance office** - cash and card takings banked every Monday, payroll on the last working day, media-rights income
monthly and sponsorship quarterly (manual journals), stabling invoices to the owners of horses at the training centre on
the 1st, then phase 2 and 3 above.

**Actors and time** - every action runs as the Keycloak user whose role does it (`registrar`, `steward`, `tote`,
`memberdesk`, `hospitality`, `storekeeper`, `buyer`, `accountant`, `tcadmin`, `coreadmin`) or as the system job
(`system:pool-close`, `system:licence-expiry`, `system:membership-expiry`), at the venue time it would have happened:
`SET TIMESTAMP` makes `created_at`, `updated_at` and the audit trail (`audit_compliance.audit_event`)
historic (~630,000 audit events), and `@app_actor` / `@request_id` are set per action exactly as the services set them. Journals posted by the
relays carry the historic `journal_date` but today's `posted_at` - they really were posted today.

## Stories planted for the chatbot and the videos

Printed at the end of phase 1 (`story: ...`) with the names and numbers your run produced.

| Story | Where to see it |
|---|---|
| Blue Ridge Bloodstock (the biggest owner) has paid nothing for the last four months: ~160 entry fees, registrations and stabling invoices overdue, many over 60 days | AR > Ageing, customer Blue Ridge |
| Blue Ridge moved office in May (new registered address, old one kept, not primary) | Core > Parties |
| Prairie Feed invoices of the last ten weeks are held in a delivery dispute - overdue at year end | AP > Ageing |
| One TrackPro invoice paid half now, half on completion (PART_PAID) | AP > Invoices |
| Five customer cheques bounced (receipt REVERSED, AR_RECEIPT_REVERSAL, returned-cheque bank line), four re-presented | AR > Receipts, Treasury > Statement |
| A Saturday meeting in April cancelled for a storm the morning of racing: every race cancelled after declaration (PURSE_RELEASE), every pool voided and every ticket refunded | Racing > Meetings, Wagering > Pools |
| A race in September abandoned 25 minutes before the off (track) - void pools, refunds | Racing, Wagering |
| A $20 long-shot trifecta in a summer feature race pays thousands; 24 % tax withheld (TICKET_TAX_WITHHELD), paid at the office two days later | Prizes > Ticket payouts |
| A jockey's licence suspended by the stewards for three weeks in June (no rides), then reinstated; an apprentice licensed in April | Participants > Licences |
| A full member suspended in July for six weeks, then reinstated | Membership > Members |
| A wine-tasting evening cancelled for poor take-up (bookings credited) | Hospitality > Events |
| Oats, bourbon and exercise bandages end the year below their reorder points | Inventory > Reorder |
| Dead heats, disqualifications (steward notes), pulled-up horses, short fields with prize money not awarded, minus pools, pools with no winning ticket (all refunded), unclaimed winning tickets | Racing / Wagering / Prizes |
| Membership renewals DUE but not yet invoiced, invoices INVOICED but unpaid, upcoming event bookings | Membership, Hospitality |
| Months before last month SOFT_CLOSED; this month's bank lines and the two demo lines still unreconciled | GL > Periods, Treasury |

### Questions to try in TurfBot

* "Which owners owe us the most, and how old is it?" / "Show Blue Ridge Bloodstock's overdue invoices."
* "What did we pay in prize money last quarter, and to whom?" / "Top five jockeys by wins and earnings this year."
* "Why was the April meeting cancelled and what did it cost us?" / "Which pools were voided?"
* "Biggest tote payout this year - was tax withheld?"
* "Which supplier invoices are overdue?" / "What is below its reorder point?"
* "How did food & beverage sales trend month by month?" / "Which members are suspended or lapsing?"
* "Is the bank reconciled? What is outstanding?"

## Files

```
database/seed-history/
  seed-history.sh        the whole run (phase 1 -> relays -> phase 2 -> relays -> phase 3 -> checks)
  seed_history.py        the steps one by one
  requirements.txt       PyMySQL, tzdata
  seedgen/
    db.py                connection, SET TIMESTAMP / @app_actor per action, DocumentNumberService, AccountingEventPublisher
    clock.py, money.py   venue time, BigDecimal rounding; DividendCalculator and PrizeCalculator ported exactly
    world.py, names.py   the simulated club (people, horses, fees) and invented names
    p1_setup.py          go-live
    p1_horses.py         horse registry and trainer assignments
    p1_racing.py         meetings, entries, races, pools, settlement, payouts, prize money
    p1_club.py           membership and hospitality
    p1_supply.py         inventory, purchasing, payables
    p1_finance.py        banking, payroll, media rights, sponsorship, stabling invoices
    phase1.py            the day-by-day loop (+ licensing year, suspensions, a change of address)
    phase2.py            receipts, bank statements, bank fees
    phase3.py            reconciliations, soft close
    offline.py           --offline: the relays and the AR import in-process
    checks.py            fresh-install guard, waiting for the relays, the report
    validate.py          `check`: business-rule checks over the whole history
```

## Troubleshooting

* **"The database is not freshly installed"** - run `database/install-db.sh --reset` first (the history is generated
  in one go; it is not incremental). `--force` exists but mixes the history with whatever is there.
* **"The services are running"** - stop them for phase 1 (`bash scripts/run-all.sh stop`); their relays and the AR import
  would interleave with the history and the numbering would no longer repeat run to run.
* **The wait shows no progress** - check Keycloak and `logs/finance-gl-service.log`; a relay that cannot get a service
  token retries with back-off. Failed events are listed when the wait ends (GL > Event Monitor shows them too).
* **Interrupted half way** - reinstall and run again; the run is deterministic, so you get the same year.
