# Rollingstone Turf Club ERP - Stage 10: the AI Workforce (port 8121)

AI employees that work on the ERP around the clock, each with its own Keycloak service account and least-privilege
roles, and that hand anything the policy reserves for a person to the right manager's inbox - then carry out the
decision. Same conventions as TurfBot (`chatbot/`): Python 3.12, Flask app factory and blueprints, PKCE sign-in,
LangGraph + ChatAnthropic, PyMySQL, append-only audit tables, a usage and cost dashboard, the same light theme.

| AI employee | Works | May change (and nothing else) | Asks a person |
|---|---|---|---|
| **Rex - AI Stores Replenisher** (`ai-replenisher`) | daily 06:30 + watches stock every 15 min | `POST /api/v1/requisitions` (role `SVC_REQUISITION_CREATE`) | buyer (`PROCUREMENT_MANAGE`) above $750, odd quantities or prices |
| **Cleo - AI Collections Officer** (`ai-collections`) | weekdays 09:05 | `POST /api/v1/parties/{id}/status` (role `SVC_ACCOUNT_HOLD`) + letters | AR manager (`AR_MANAGE`) for final notices and account holds |
| **Nova - AI Raceday Steward's Aide** (`ai-steward-aide`) | daily 07:00 + watches the race cards every 30 min | `POST /api/v1/races/{raceId}/entries/{entryId}/scratch` (role `SVC_ENTRY_SCRATCH`) + trainer notices | steward (`RACING_MANAGE`) for every scratching |
| **Ava - AI Accounts Payable Clerk** (`ai-ap-clerk`) | weekdays 08:15 and 14:15 | `POST /api/v1/invoices/{id}/status` APPROVE (role `SVC_AP_INVOICE_STATUS`) + supplier queries | AP manager (`AP_MANAGE`) above $2,500, non-PO lines, possible duplicates |
| **Theo - AI Treasury Reconciler** (`ai-reconciler`) | weekdays 06:45 + watches statements every 60 min | `POST /api/v1/reconciliations/{id}/matches`, `POST /api/v1/bank-transactions/{id}/post-to-gl` (role `SVC_BANK_RECON`) | treasury manager (`TREASURY_MANAGE`) for several candidates, above $5,000, bank charges above $100 |
| **Iris - AI Membership Officer** (`ai-membership`) | weekdays 08:40 | `POST /api/v1/members/{id}/suspend` (role `SVC_MEMBER_SUSPEND`) + renewal reminders | membership manager (`MEMBERSHIP_MANAGE`) for every suspension |
| **Lena - AI Licensing Officer** (`ai-licensing`) | weekdays 08:20 | nothing - `SVC_READ` only; licence reminders | registrar (`PARTICIPANT_MANAGE`) for urgent notices to people engaged after their licence ends |
| **Felix - AI Events Coordinator** (`ai-events`) | daily 07:50 | nothing - `SVC_READ` only; team briefings and member promotions | hospitality manager (`HOSPITALITY_MANAGE`) for every message to members |

Every schedule, limit and interval is a setting: `<CODE>_<KEY>` in `.env`, e.g. `AP_CLERK_AUTO_LIMIT=1000`,
`STEWARD_AIDE_WATCH_MINUTES=15`, `RECONCILER_CRON=0 7 * * 1-5`, `EVENTS_MEMBERS_EMAIL=members@yourclub.example`. The
employee pages show the values in force.

## How a run works

```
prepare (code, no LLM) -> agent <-> tools (Claude + read tools) -> submit_proposal
   -> plan (code: AUTO / APPROVAL / SKIP) -> execute_auto (ERP as the employee)
   -> request_approvals -> await_approval [interrupt(), checkpointed in MySQL] -> apply_decisions -> report
```

* Nothing to do = no model call, no cost.
* The model only has read tools and `submit_proposal`. The policy in `employees/<name>/employee.py` validates the
  proposal against the ERP's own figures; the executor writes as the employee's service account; the ERP enforces the role.
* A paused run survives restarts; whichever process records the decision resumes it (MySQL named lock per run).
* Approvals escalate to TC_ADMIN, expire, are decided once (SQL + trigger), and can be edited before approval.

## Layout

```
workforce/
  run.py, wsgi.py, requirements.txt, .env.example
  scripts/keycloak_setup.py        adds the AI clients + roles to an existing realm (idempotent)
  workforce/
    __init__.py                    create_app()
    worker.py                      python -m workforce.worker   (stand-alone 24/7 scheduler)
    config.py, db.py
    app/        auth (PKCE), home (landing), inbox (/inbox, /tasks/<id>), employees, activity (/activity, /runs/<id>),
                usage (/usage + Excel), templates/, static/ (workforce.css + turfbot-theme.css, img/architecture.png)
    engine/     graph.py (the LangGraph), runner.py (start / resume, checkpointer, locks), scheduler.py (APScheduler,
                leader election, escalation, sweeper), store.py, executor.py, usage.py
    platform/   keycloak.py, api.py (GET + POST per service account), tools.py (Toolbox), mailer.py
    employees/  base.py, common.py (money, inbox / cool-down lookups, the letter pattern) and one folder per employee:
                replenisher/, collections_officer/, steward_aide/, ap_clerk/, reconciler/, membership_officer/,
                licensing_officer/, events_coordinator/  (employee.py, tools.py, prompt.md)
  tests/        67 tests: policies, the graph on MySQL with a fake Messages API and a fake ERP, every page
```

ERP changes in this stage: `procurement-service` `RequisitionApiController` (GET/POST `/api/v1/requisitions`) and
`RequisitionService.createSubmitted`; `core-service` `POST /api/v1/parties/{id}/status` and `PartyService.changeStatus`;
`finance-ar-service` `GET /api/v1/ageing/rows`; `keycloak/generate_realm.py` (roles, clients, 8121 redirect);
`database/sql/32_workforce.sql`; `scripts/run-all.sh`; `scripts/smoke-test-workforce.sh`.

ERP changes for the six later employees (thin REST controllers over the existing service methods, so every rule of
the screens applies): `racing-operations-service` `StewardsApiController` (GET `/races/{id}/runner-checks`, POST
`.../scratch`); `finance-ap-service` `InvoiceApprovalApiController` (GET `/invoices/{id}/match`, POST
`/invoices/{id}/status`); `treasury-service` `ReconciliationApiController` (GET `/reconciliations`,
`/reconciliations/{id}/worklist`, POST `/reconciliations/{id}/matches`, `/bank-transactions/{id}/post-to-gl`);
`membership-service` `MemberLifecycleApiController` (GET `/members/expiring`, `/renewals`, POST `/members/{id}/suspend`);
`keycloak/generate_realm.py` (six clients, four write roles).

## Run it

```bash
cd turfclub-erp
mysql -uroot -plocalroot < database/sql/32_workforce.sql
mvn -q -pl core-service,procurement-service,finance-ar-service,racing-operations-service,finance-ap-service,treasury-service,membership-service -am clean install -DskipTests
bash scripts/run-all.sh stop && bash scripts/run-all.sh

cd workforce
python3.12 -m venv .venv
.venv/bin/pip install -r requirements.txt
cp .env.example .env          # set ANTHROPIC_API_KEY and FLASK_SECRET_KEY
.venv/bin/python scripts/keycloak_setup.py
.venv/bin/python -m pytest -q
.venv/bin/python run.py       # http://localhost:8121
```

`run-all.sh` starts the workforce too once `workforce/.venv` exists. Then: `bash scripts/smoke-test-workforce.sh`.

Demo users (password `Passw0rd!`): `buyer` decides requisitions, `accountant` decides final notices, holds, invoice
approvals and bank matches, `steward` decides scratchings, `memberdesk` decides suspensions, `registrar` decides urgent
licence notices, `hospitality` decides member promotions, `storekeeper` watches the replenisher, `auditor` sees
everything and decides nothing, `tcadmin` switches employees on/off.

Production: `WORKFORCE_SCHEDULER=off gunicorn -w 2 -k gthread --threads 8 -b 0.0.0.0:8121 wsgi:app` plus
`python -m workforce.worker`. Leaving both schedulers on is safe too - only the leader runs jobs.

## Architecture image

Put your diagram at `workforce/app/static/img/architecture.png`; the landing page shows it in the Architecture section.
