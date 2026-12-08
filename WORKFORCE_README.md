# AI Workforce - Repeatable Demo Guide

A step-by-step script for demonstrating the Rollingstone Turf Club's **AI employees** - and for giving the same demo
again tomorrow, next week or five times in one afternoon. One command resets everything:

```
bash scripts/reset-workforce-demo.sh
```

It empties the AI Workforce history and puts **fresh work, dated relative to today,** in front of every AI employee.
Then you walk through the acts below. Each act takes 3 to 5 minutes; the whole demo about 45 minutes, or pick the acts
you need.

---

## 1. The cast

| AI employee | Job | Works on its own | Asks a person | Approver (sign in as) |
|---|---|---|---|---|
| **Nova** - AI Raceday Steward's Aide | Pre-race compliance checks on every runner | Notices to trainers | Every scratching | `steward` |
| **Lena** - AI Licensing Officer | Keeps licences from lapsing | Renewal reminders | Urgent notices to people engaged after their licence ends | `registrar` |
| **Ava** - AI Accounts Payable Clerk | Reviews draft supplier invoices (three-way match) | Approves clean invoices up to $2,500; queries suppliers | Anything above $2,500, off-PO lines, possible duplicates | `accountant` |
| **Theo** - AI Treasury Reconciler | Matches bank statement lines to the GL | Single-candidate matches up to $5,000; bank charges up to $100 | Several candidates, big amounts, far-apart dates | `accountant` |
| **Iris** - AI Membership Officer | Renewals | Renewal reminders | Every suspension | `memberdesk` |
| **Felix** - AI Events Coordinator | Event bookings | Briefings for the hospitality team | Every message to members | `hospitality` |
| Rex - AI Stores Replenisher | Low stock -> requisitions | Small requisitions | Big ones | `buyer` |
| Cleo - AI Collections Officer | Overdue receivables | Reminders, second notices | Final notices, account holds | `accountant` |

Every person's password is **`Passw0rd!`**. `tcadmin` can see and do everything; `auditor` can see everything and decide
nothing. Lena and Felix have **read-only** service accounts - they write letters but cannot change the ERP.

**The story in one sentence:** code finds the work and keeps it safe; Claude investigates and proposes; a person
approves what matters; code carries it out as the employee's own Keycloak service account - and every step is recorded.

---

## 2. One-time setup (already done if the six employees are installed)

- [ ] The ERP services, Keycloak (8080), MySQL and the AI Workforce (8121) run: `bash scripts/run-all.sh`
- [ ] `workforce/.env` has your `ANTHROPIC_API_KEY`
- [ ] Keycloak knows all eight AI clients: `cd workforce && .venv/bin/python scripts/keycloak_setup.py` (prints 8 `token ... OK`)
- [ ] The smoke test passes: `bash scripts/smoke-test-workforce.sh` (`passed 42, failed 0`)
- [ ] `WORKFORCE_README.md`, `scripts/reset-workforce-demo.sh` and `database/sql/33_workforce_demo.sql` are in turfclub-erp

---

## 3. Before every demo: reset (one command, about 10 seconds)

The ERP services and Keycloak must be running. From the turfclub-erp folder:

```
bash scripts/reset-workforce-demo.sh
```

Expected output:

```
stopped the workforce app
saved the workforce history: logs/workforce-history-20261127-074005.sql
emptied the workforce schema (runs, approvals, letters, cool-downs)
DEMO BATCH 7 staged: race day 2026-11-28, PO-WFD-007, invoices PF-5021..PF-5023, bank lines *-007 (cents .92), Daniel Okoro MBR-2021-D007, events EVT-WFD007-GALA / -JAZZ
started the workforce app (pid 12345) - :8121 -> 200

Ready. Open http://localhost:8121/employees and follow WORKFORCE_README.md from Act 1.
```

**Write the DEMO BATCH line down** - it names the race day, the invoice numbers and the codes you will see on screen.

### What the reset does

| Step | Effect |
|---|---|
| Stops the workforce app only | ERP services, TurfBot and Keycloak keep running |
| Saves, then empties the `workforce` schema | All runs, approvals, letters and cool-downs start from zero; the old history is kept in `logs/workforce-history-<time>.sql` |
| Retires the previous demo's ERP rows | Old demo race meeting cancelled, old vet withdrawal ended, old demo invoices voided, old demo reconciliation and statement lines removed, old Daniel Okoro membership cancelled and his fee closed, old demo events cancelled |
| Stages a fresh batch | See the table below - everything is dated from today |
| Lets Rex and Cleo work again | Requisitions Rex raised that are still SUBMITTED are rejected; accounts Cleo put on hold are lifted |
| Starts the workforce app | And waits until `:8121/health` answers 200 |

Every row the reset creates has `created_by = workforce-demo`; it never deletes your real data. In the ERP's own audit
the reset appears as the actor `workforce-demo`.

### What each AI employee will find

| Employee | The staged work | What should happen |
|---|---|---|
| Nova | Race meeting **MAIN-<race day>-D<n>** tomorrow (the day after if tomorrow already has a meeting): race 1 *Lakeshore Handicap* 15:00 - #1 **Northern Star** (vet withdrawal until 5 days after race day), #2 **Midnight Rose** ridden by **Declan O'Rourke** (jockey licence lapsed 12 days ago), #3 Thunder Road (clean) | Notices to trainer Hannah Whitfield (automatic); a **scratching of Northern Star** for the steward |
| Lena | Declan's lapsed jockey licence (he rides tomorrow); Hannah Whitfield's trainer licence ending in 25 days | Routine reminder to Hannah (automatic); **urgent notice to Declan** for the registrar |
| Ava | PO **PO-WFD-n** from Prairie Feed & Bedding, and three DRAFT invoices: **$860.00** (clean), **$4,200.00** (clean), **$516.00** against $430.00 received | $860 **approved automatically**; $4,200 **for the AP manager**; $516 **query to the supplier** (automatic) |
| Theo | OPEN reconciliation on **Prairie State Bank - club receipts ****7302** with four statement lines: card settlement (1 GL candidate), cheque (2 candidates), monthly fee (none), incoming transfer "ref D OKORO MEMBERSHIP" (none) | Card settlement **matched automatically**; fee **sent to the GL automatically**; the **cheque match for the treasury manager**; the transfer left for treasury |
| Iris | **Charlotte Ainsworth** (full member since 2019) expires in 21 days; **Daniel Okoro**'s $900 renewal invoiced 46 days ago, still unpaid in AR | Reminder to Charlotte (automatic); **suspension of Daniel** for the membership manager |
| Felix | **Members' Gala Dinner** in 2 days, 104 of 120 booked, $145; **Jazz on the Lawn** in 9 days, 40 of 200 booked, $35 | Briefing to the hospitality team (automatic); **promotion to members** for the hospitality manager |

Seed data of the ERP can add a little more - for example Oliver Grant's lapsed membership, owners' licences that end
on 31 December, or the Raceday Members' Luncheon. That is real work too; the AI employees handle it the same way.

> **Claude decides, policy guards.** What the AI recommends can vary a little from run to run - that is the point of
> using a model. What cannot vary is the policy in code: a scratching, a suspension or a message to all members
> *always* waits for a person, a failed three-way match is *never* approved, a bank match is *only ever* to one of the
> ERP's own candidates.

---

## 4. Set the stage (2 minutes)

1. Open three browser windows: a **normal** one for the presenter (`tcadmin`), and **private / incognito** windows for
   the approvers - the workforce app and the ERP share one Keycloak session per browser, so one window = one person.
   Signing out (top right) and in again works too.
2. Open **http://localhost:8121/** - the public landing page. Show the roster and the security model: one Keycloak
   client per AI employee, `SVC_READ` plus at most one write role, enforced by the ERP itself.
3. Sign in as **`tcadmin`** and open **http://localhost:8121/employees** - eight cards, Lena and Felix marked
   **read only**. Each card shows the schedule, what it does on its own and who approves.

**Say:** "These are digital employees. Each has a job description, its own login with the least privilege it needs, a
schedule, and a manager who approves what matters. Today we watch six of them do a morning's work."

---

## Act 1 - Nova, the AI Raceday Steward's Aide (sign in as `steward`)

1. In a private window, open **http://localhost:8121/employees/steward_aide** and sign in as **`steward`**.
2. Click **Run now**. The run page opens and refreshes itself until the run is done (20-60 seconds).
3. On the run page, walk down the cards:
   - **Worklist (prepared by code from the ERP)** - code read tomorrow's race card and the ERP's own pre-race checks.
     Two runners fail: Northern Star (*Northern Star: Medical withdrawal until ...*) and Midnight Rose (*Declan
     O'Rourke holds no valid JOCKEY licence on ...*). This step costs nothing - no model call happens when the worklist
     is empty.
   - **Lookups (the data Claude saw)** - Claude checked the horse's vet record and the jockey's licences itself.
   - **Claude's proposal** - its recommendation per runner, with reasons.
   - **Letters** - the notices to trainer Hannah Whitfield, sent on their own. Open one: the race, runner, problems and
     scratch deadline come from the ERP; only the personal paragraph is Claude's.
   - **Approvals** - **Scratch #1 Northern Star** waits for a steward.
4. Click the approval (or open **Inbox**). The task page shows *What Nova proposes*, the evidence and the controls.
   Optionally change the reason, then click **Approve**.
5. The run continues by itself and shows **Actions on the ERP**: the scratch, done as
   `service-account-ai-steward-aide`.
6. Prove it in the ERP: **http://localhost:8105/meetings** -> the meeting from the DEMO BATCH line -> race 1:
   Northern Star is **SCRATCHED**.

**Say:** "Nova may notify trainers on her own, but she cannot take a horse out of a race. Only a steward can - and the
ERP itself refuses the scratch to anyone without `SVC_ENTRY_SCRATCH`, which only Nova's account holds."

*If Claude recommended a notice instead of a scratching for Northern Star*, there is no scratch approval - show its
reasoning in the proposal. Policy still proposes the scratch on its own if the problem is open 3 hours before the
deadline. (Reset and run again to show the usual path.)

---

## Act 2 - Lena, the AI Licensing Officer (sign in as `registrar`)

1. Sign in as **`registrar`**, open **http://localhost:8121/employees/licensing**, click **Run now**.
2. On the run page:
   - **Worklist** - licences ending in the next 45 days (or already ended), cross-checked against the race cards:
     Declan O'Rourke is **engaged for Midnight Rose tomorrow** although his licence ended 12 days ago.
   - **Letters** - the routine renewal reminder to Hannah Whitfield went out on its own.
   - **Approvals** - **Urgent notice: Declan O'Rourke** waits for the registrar. Open it: it lists the runner he is
     engaged for.
3. **Approve** it. The letter is sent and recorded - and nothing changes in the ERP: Lena's account can only read.
4. Optional, to connect the acts: in **http://localhost:8104/licences** add a new jockey licence for Declan O'Rourke
   starting today (*New licence*, as `registrar`), then run **Nova** again - Midnight Rose now passes the checks.
   (The next reset sets his licence back to lapsed.)

**Say:** "Lena is read-only by design. Her value is that nobody forgets - and that urgent letters go through the
registrar, because they tell a jockey he cannot ride."

---

## Act 3 - Ava, the AI Accounts Payable Clerk (sign in as `accountant`)

1. Sign in as **`accountant`**, open **http://localhost:8121/employees/ap_clerk**, click **Run now**.
2. On the run page:
   - **Worklist** - each DRAFT invoice with the ERP's own three-way match (received vs invoiced elsewhere vs this
     invoice, with the 2% tolerance) and possible duplicates.
   - **Actions on the ERP** - the **$860.00** invoice was **approved automatically**: clean match, within the
     $2,500 limit, every line on the PO, no duplicate.
   - **Letters** - the **query to Prairie Feed** about the **$516.00** invoice: only $430.00 was received.
   - **Approvals** - the **$4,200.00** invoice waits (*above the $2,500.00 auto-approval limit*). The seed invoice
     LB-88412 from Lakeshore may wait too (*not on a purchase order*).
3. Open the $4,200 approval: the task page shows the match table line by line. **Approve** it.
4. Prove it: **http://localhost:8112/invoices** - the two invoices are **APPROVED**, the $516 one is still **DRAFT**.
   Approval does not pay anything: an AP user still posts and pays.

**Say:** "Ava cannot approve an invoice whose match fails - not because the prompt says so, but because the policy in
code turns it into a query, and the ERP would refuse it anyway."

---

## Act 4 - Theo, the AI Treasury Reconciler (still `accountant`)

1. Open **http://localhost:8121/employees/reconciler**, click **Run now**.
2. On the run page:
   - **Worklist** - four unmatched statement lines, each with the GL lines the ERP offers (same amount, within 5 days,
     not used elsewhere).
   - **Actions on the ERP** - the **card settlement matched automatically** (one candidate) and the **monthly fee sent
     to the GL** (a bank charge under $100).
   - **Approvals** - the **cheque**: two GL payments have exactly the same amount. Claude looked at both journals
     (**Lookups**) and picked the prize-money cheque by its number - a person confirms.
   - The **incoming transfer** has no GL entry and was left for treasury.
3. **Approve** the cheque match.
4. Prove it: **http://localhost:8114/reconciliations** -> *Prairie State Bank - club receipts*: two lines matched,
   the fee waiting for the GL to post it. **Completing** the reconciliation stays a person's job.

**Say:** "When two payments look identical, Theo does the detective work and then asks. He never forces a match -
he can only choose from what the ERP itself offers."

---

## Act 5 - Iris, the AI Membership Officer (sign in as `memberdesk`)

1. Sign in as **`memberdesk`**, open **http://localhost:8121/employees/membership**, click **Run now**.
2. On the run page:
   - **Letters** - the personal renewal reminder to **Charlotte Ainsworth** (and any seed members due).
   - **Approvals** - **Suspend Daniel Okoro - renewal unpaid**: invoice AR-MEM-WFD-n, $900.00, 40 days overdue, 45
     days into the new season. Iris checked AR herself - she never proposes a suspension when AR shows the fee paid.
3. Choose one of two endings:
   - **Approve** -> the ERP sets the membership to **SUSPENDED** as `service-account-ai-membership` and the notice goes
     to Daniel. Prove it: **http://localhost:8108/members**.
   - **Reject** with the reason *"Payment received by transfer - see the treasury reconciliation"* (remember Theo's
     unidentified transfer *ref D OKORO MEMBERSHIP*?). Nothing changes, and Iris will not propose it again for 14 days.

**Say:** "This is why the person stays in the loop: the membership desk can see what one AI employee alone cannot."

---

## Act 6 - Felix, the AI Events Coordinator (sign in as `hospitality`)

1. Sign in as **`hospitality`**, open **http://localhost:8121/employees/events**, click **Run now**.
2. On the run page:
   - **Letters** - the **briefing for the Members' Gala Dinner** went to the hospitality team: 104 of 120 booked,
     whether a race meeting is on that day, the outlet reservations that day.
   - **Approvals** - **Promotion to members: Jazz on the Lawn** (40 of 200, 20% booked, 9 days to go).
3. Open the task, **edit the subject or text** (the date, price and places left stay from the ERP), then **Approve**.
   The **Decision and outcome** card shows the version as approved.

**Say:** "Felix drafts; a person publishes. A message to every member is never sent by a machine alone - and if the
draft quotes any price but the event's, it is flagged."

---

## Act 7 (optional) - Rex and Cleo

- **Cleo** (`accountant`) - **http://localhost:8121/employees/collections**, **Run now**: reminders and second notices
  go out on their own; final notices and account holds wait for the AR manager. Daniel Okoro's overdue renewal fee is
  on her list too - two AI employees, one customer, each within its own job.
- **Rex** (`buyer`) works only when stock is below its reorder point and not already covered. If his card says
  *Nothing to do*, issue bar or feed stock in **http://localhost:8110** until an item drops below reorder, then
  **Run now**. See `workforce/README.md`.

---

## Act 8 - Proof and cost (`auditor` or `tcadmin`)

1. **http://localhost:8121/activity** - *Letters sent* and *What people (and the engine) did*: every run, decision,
   switch on/off - append-only; the database refuses to change or delete it.
2. Open any run: the **Timeline** shows every step of the LangGraph graph; **Lookups** shows each tool call with the
   exact data Claude saw (click one for the JSON); **Messages API calls** shows tokens and cost.
3. **http://localhost:8121/usage** - cost per employee, cache savings, and the **Excel** export.
4. **http://localhost:8121/api-calls** - *the gut of the system*: every HTTP call the AI employees made to the Claude
   Messages API, exactly as it travelled. Open a run of Nova or Rex and click **API call #...** next to a model round,
   then walk the audience through the numbered cards:
   * **1 - The HTTP request**: `POST .../v1/messages`, the headers (`anthropic-version`, the redacted API key).
   * **2 - Anatomy**: the settings (`model`, `max_tokens`, `stream`), the system prompt (the employee's `prompt.md`,
     marked for prompt caching), the tools Claude may call, and the conversation - the green rows are what is new
     since the previous call. *"The API is stateless: every call sends the whole conversation again."*
   * **3 - The body**: *Readable* shows every value in full, *Raw bytes as sent* is the one line of JSON on the wire.
   * **4/5 - The response**: the `request-id`, the rate-limit headers, and each streamed event (`message_start`,
     `content_block_delta`, ... `message_delta` with the stop reason and token usage).
   * **6 - The assembled message**: `stop_reason: tool_use` - Claude asked for a tool; *Next call* shows the tool
     result going back in the following request.
   * **As curl** replays the same request from a terminal; **Exchange .json** downloads the whole call.
5. **Everything on the wire** - the first card of every run page. Every HTTP call of the run, Claude, ERP and Keycloak,
   in the order it went out. Walk the audience down it for a Rex run:
   * **Keycloak** first: Rex's service account (`ai-replenisher`) gets a token (client credentials). Open it: the token's
     claims show the roles - `SVC_READ`, `SVC_REQUISITION_CREATE`.
   * **prepare() - building the worklist**: a dozen ERP reads (stock below reorder, open requisitions, open orders) -
     plain code, no AI. *"If this finds nothing, Claude is never called."*
   * **Claude round 1** - the only AI so far. Claude answers with `tool_use` blocks.
   * **tool price_history / upcoming_race_meetings** - the Python tools turn Claude's request into ERP calls. Open one:
     *Why this call was made* links back to the Claude call that asked and forward to the one that got the answer.
   * **Claude round 2** - Claude's `submit_proposal`.
   * **executor: requisition** - the `POST /api/v1/requisitions` that `plan()` allowed (or that a buyer approved), with
     the body that was sent and the ERP's answer.
   * The closing line of the card says it: only the rows marked with the stars involve AI.
5. In the ERP, every row an AI employee changed carries its service account (`service-account-ai-ap-clerk`, ...) as
   `updated_by`, and the ERP's own audit trail (`audit_compliance.audit_event`) records it - the ERP knows exactly
   which AI employee did what, independently of the workforce app.

**Say:** "Least privilege, a person where it matters, and proof of everything - the three things an auditor asks."

---

## Act 9 - 24/7: nobody clicks Run now

Runs by hand are for the demo. In production the employees work by themselves:

- **Schedules** (club time) - Nova daily 07:00, Theo weekdays 06:45, Felix daily 07:50, Lena weekdays 08:20,
  Ava weekdays 08:15 and 14:15, Iris weekdays 08:40, Rex daily 06:30, Cleo weekdays 09:05.
- **Watches** - Rex every 15 minutes, Nova every 30, Theo every 60: code checks the ERP and starts a run **only when
  the worklist has changed** - no change, no model call, no cost.
- **Escalation and expiry** - an approval nobody decides moves to `TC_ADMIN` (after 60 minutes for Nova, 8 hours for
  Ava, Theo, Lena and Felix, 24 hours for Iris) and expires later.

To show a watch live: set `STEWARD_AIDE_WATCH_MINUTES=2` in `workforce/.env`, reset, then renew Declan's licence (Act 2,
step 4) and wait two minutes - Nova starts a run by herself (the run's trigger shows **WATCH**). Remove the line again
afterwards.

Watches first fire one interval after the app starts, so after a reset no watch runs for at least 15 minutes. The
schedules are early-morning times: if your demo runs across one of them (for example 07:50 for Felix), that employee
starts by itself - its card then shows a run with trigger **SCHEDULE**. That is the 24/7 story happening live: open
that run instead of clicking **Run now** (a second run would find the work already done).

---

## 5. Demo again

```
bash scripts/reset-workforce-demo.sh
```

and start again at **4. Set the stage**. Each reset is a new DEMO BATCH with new invoice numbers, a new race meeting and
amounts that differ by a few cents - so nothing from an earlier demo can get in the way.

To stage new ERP work **but keep the workforce history** (for example to show the Usage page across demos):

```
KEEP_HISTORY=1 bash scripts/reset-workforce-demo.sh
```

Charlotte's reminder and the licence reminders may then be skipped as *reminded recently* - that is the cool-down
working, not a fault.

---

## 6. Troubleshooting

| You see | Cause | Do |
|---|---|---|
| Run status **NOTHING_TO_DO** | The worklist was empty - e.g. you already ran that employee since the reset | Reset, or carry on: it is a nice proof that no work = no cost |
| Run status **FAILED**, error mentions `ANTHROPIC_API_KEY` or HTTP 401 | Missing or wrong key in `workforce/.env` | Fix the key, reset |
| Run **FAILED**, *service is not running or not reachable* | An ERP service is down | `bash scripts/run-all.sh` (it starts what is missing), then **Run now** again |
| Run **FAILED**, *HTTP 403* on a write | The Keycloak client lacks its role | `cd workforce && .venv/bin/python scripts/keycloak_setup.py` |
| No approval in your **Inbox** | Signed in as the wrong person (the inbox shows only what *you* may decide) | Check the table in **1. The cast**; *Waiting for someone else* shows the rest |
| The scratch fails: *scratch deadline was ...* | The race day passed the cut-off (60 minutes before the start) | Reset - the reset always stages a race in the future |
| Reset: *race meetings are already on tomorrow and the day after* | Two real meetings in a row (e.g. the seeded meetings on 5 and 6 December) | Nova's demo race needs a free day within 2 days - run the reset again a day later; nothing was changed (the reset rolls back completely) |
| Reset: *no fiscal period covers the demo dates* | Past the seeded fiscal periods (December 2027) | Add fiscal periods in the GL |
| Reset: *something still answers on :8121* | The workforce app runs outside `run-all.sh` (e.g. from PyCharm) | Stop it there, reset again |
| Reset: *cannot connect to MySQL* | Different MySQL credentials | `MYSQL_USER=... MYSQL_PWD=... bash scripts/reset-workforce-demo.sh` |
| The workforce log | `logs/workforce.log` | `tail -50 logs/workforce.log` |

---

## 7. Files

| File | What it is |
|---|---|
| `WORKFORCE_README.md` | This guide |
| `scripts/reset-workforce-demo.sh` | The reset: stop, save and empty the workforce history, stage, start |
| `database/sql/33_workforce_demo.sql` | The staging procedure; can also be run on its own: `mysql -uroot -p < database/sql/33_workforce_demo.sql` |
| `workforce/README.md` | How the AI Workforce is built: engine, policies, security, settings, the wire capture |
| `database/sql/34_workforce_api_capture.sql` | The `api_exchange` table behind **API calls**; the reset re-applies it |
| `database/sql/35_workforce_http_capture.sql` | The `http_exchange` table: every ERP and Keycloak call of a run; the reset re-applies it |
