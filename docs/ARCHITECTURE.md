# Architecture

## 1. Shape of the system

```mermaid
flowchart LR
    U[Browser<br/>Bootstrap 5 Bright Blue] -- "Auth Code + PKCE (turfclub-web)" --> KC[(Keycloak 26<br/>realm: turfclub)]
    U -- session cookie per service --> CORE[core-service :8101<br/>portal]
    U --> GL[finance-gl :8102]
    U --> OPS[operational services<br/>8103-8111]
    U --> FIN[AP / AR / Treasury<br/>8112-8114]
    OPS -- "outbox -> REST<br/>client credentials (SVC_GL_POST)" --> GL
    FIN -- "client credentials" --> GL
    BOT[LangGraph chatbot :8120] -- "client credentials (SVC_READ)" --> CORE & GL & OPS & FIN
    CORE & GL & OPS & FIN --> DB[(MySQL 8<br/>19 schemas, one instance)]
    DB -- triggers --> AUD[(audit_compliance)]
```

* **One Spring Boot 3.5.9 service per business module**, each with its own Thymeleaf UI *and* a REST API.
* **One Keycloak realm (`turfclub`)** for every service:
  * UIs use the **public client `turfclub-web`** with Authorization Code + **PKCE S256 (enforced by Keycloak)**.
    Spring Security applies PKCE automatically because `client-authentication-method: none`.
  * Service-to-service calls use **confidential clients `svc-<module>`** with the **client-credentials** grant.
  * Every token carries a flat `roles` claim (composites expanded) and audience `turfclub-api`,
    which every resource server validates (`spring.security.oauth2.resourceserver.jwt.audiences`).
* **One MySQL instance, one schema (database) per domain**, with cross-schema foreign keys exactly as you designed.
  Ownership rule: *a service writes only to the schemas it owns*; reads of shared master data
  (party, legal entity, venue, reference data) go through **read-only `@Immutable` entities** in `turfclub-common`.

## 2. Authorisation model

| Realm role | Grants |
|---|---|
| `<MODULE>_VIEW` | GET on every UI page of that module |
| `<MODULE>_MANAGE` | composite of `_VIEW`; any POST/PUT/DELETE in the module |
| `TC_ADMIN` | composite of every `_MANAGE`; security admin and exception resolution in core |
| `TC_AUDITOR` | composite of every `_VIEW`; audit trail access |
| `SVC_GL_POST` | service accounts that may post accounting events to the GL |
| `SVC_READ` | service accounts that may call GET `/api/**` (chatbot, cross-module reads) |

Enforced in `turfclub-common/TurfClubSecurityConfig` from one setting per service: `turfclub.module.code`.
Templates use `${@access.canManage()}` to hide buttons; the filter chain enforces it regardless.

## 3. Audit trail - who did what, from the database itself

Our triggers (`17_audit_triggers.sql`, `18_version_triggers.sql`) read `@app_actor` and `@request_id`.
`ActorAwareDataSource` (common) runs `SET @app_actor = ?, @request_id = ?` on **every connection
borrowed from Hikari**, using the Keycloak `preferred_username` and the `X-Request-Id` of the HTTP request.
A transaction uses one connection, so every row it touches is attributed correctly - including rows
changed by stored procedures and triggers, which Java-side auditing would miss.
Background jobs use `ActorContext.runAs("system:gl-relay", ...)`.

## 4. Optimistic locking that agrees with the triggers

`version_no` is the JPA `@Version`. Hibernate writes `version_no = old + 1 ... WHERE version_no = old`;
the BEFORE UPDATE trigger computes the same `OLD.version_no + 1`, so JPA and MySQL never disagree.
Edit forms carry the version they were rendered with (`AuditableEntity.assertVersion`), so a stale browser
tab gets *"changed by another user"* instead of silently overwriting.

## 5. Accounting events (Stages 2+): transactional outbox

```mermaid
sequenceDiagram
    participant P as procurement-service
    participant DB as MySQL
    participant R as Outbox relay (in P)
    participant KC as Keycloak
    participant GL as finance-gl-service
    P->>DB: BEGIN; insert goods_receipt + lines;<br/>insert integration.accounting_event_outbox (PENDING); COMMIT
    R->>DB: poll PENDING (FOR UPDATE SKIP LOCKED)
    R->>KC: client_credentials (svc-procurement)
    R->>GL: POST /api/v1/accounting-events {PROCUREMENT, GOODS_RECEIVED, GRN-000123, 1250.00}
    GL->>DB: posting_rule lookup -> draft journal -> post_journal (own transaction)
    GL-->>R: 201 {journalId}
    R->>DB: outbox -> POSTED (journal_id)
```
* Business rows and the outbox row commit **atomically** (same MySQL instance, same transaction).
* Idempotent end-to-end: `uq_accounting_event_outbox_2 (entity, module, source_reference)` and the GL's
  `uq_journal_2 (entity, source_module, source_reference)`.
* Failures retry with back-off; after N attempts the event is `FAILED` and a row is raised in
  `audit_compliance.business_exception`, visible in core's *Business Exceptions* queue.
* `financial_gl.posting_rule (entity, source_module, event_code -> debit, credit)` decides the accounts,
  so finance controls the mapping without code changes.

## 6. UI conventions (every module)

* `layout/main.html` from common: gradient navbar, module switcher, sidebar from the service's own
  `fragments/module-menu.html`, flash messages, footer.
* **Tabular grids**: server-side paging/sorting (`@PageableDefault`), filter toolbar, `@urls` helper keeps
  filters when paging/sorting/exporting.
* **Entry & maintenance forms**: hand-written form DTO + mapper per entity, Bean Validation, reference-data
  validation, global DB-error banner (trigger `SIGNAL` messages shown verbatim), record meta footer.
* **Reference (key/value) maintenance**: `/admin/reference-data` in every service, scoped to its module;
  core administers all modules.
* **Excel export**: every grid has `/export` with the same filters and sort, streamed with SXSSF.
* **Pickers**: `<input data-lookup="/lookup/parties?type=PERSON" data-target="partyId">` typeahead.

## 7. Conventions that keep 14 services consistent

* DDL is owned by `/database` - Hibernate only **validates** (`ddl-auto: validate`).
* No Lombok, explicit getters/setters, `open-in-view: false`, JOIN FETCH / `@EntityGraph` for grids.
* MySQL `ENUM` and `CHAR(n)` columns map to `String` with `@JdbcTypeCode(SqlTypes.CHAR)` (that is how
  Connector/J reports them, so validation passes); allowed values live in Java enums used by forms.
* Unique session cookie per service (`TC_<MODULE>_SID`) - all services share `localhost`.
* Package `com.rollingstone.turfclub.<module>`; `@SpringBootApplication(scanBasePackages = "com.rollingstone.turfclub")`.

## 8. Adding the next module (template for Stages 2-8)

1. `pom.xml` module + dependency on `turfclub-common`.
2. `application.yml`: port, `TC_<CODE>_SID` cookie, datasource default schema, `turfclub.module.*`.
3. Entities for the owned schema(s), repositories, services, form DTOs, controllers, templates.
4. `templates/fragments/module-menu.html` for the sidebar.
5. Operational modules: write `accounting_event_outbox` rows inside the business transaction.
6. Raise `turfclub.deployed-stage` in `turfclub-defaults.properties`.

## Stage 3 additions

* **Cross-module reads, not writes.** racing-participants-service references horses through the read-only
  `HorseRef` (common) and never updates `horse_registry`; it only takes `SELECT ... FOR UPDATE` on the horse row
  to serialise trainer changes with horse-registry-service's own status / ownership changes.
* **Fees live in data.** Each module reads its amount from `reference_data.fee_schedule` (`FeeService`) and
  publishes the accounting event through the outbox in the same transaction as the business change; the
  GL turns it into a journal via the posting rule. Change a fee or an account mapping without a deployment.
* **Documents on disk, integrity in the database.** Files go to `turfclub.storage-root/<module>/<id>/`, the
  SHA-256 goes to `horse_document.sha256`; the relative path is stored so the folder can move. Point
  `TURFCLUB_STORAGE_ROOT` at shared storage when running more than one instance.
* **Scheduled jobs** (licence expiry) run under a named system actor (`system:licence-expiry`) so the audit
  trail shows who changed the row.

## Stage 4 additions

* **Synchronous service-to-service reads.** racing-operations-service asks the owning services instead of reading
  their tables: `GET horse /api/v1/horses/{id}/eligibility|ownership`, `GET participants /api/v1/licences/check`,
  `/api/v1/horses/{id}/trainer`. `ServiceApiClient` (common) attaches the cached `svc-racing` client-credentials token
  and resolves base URLs from the module registry; failures surface as user-readable messages ("Horse Registry is not
  reachable ..."). Rules stay where the data lives - eligibility is defined once, in the horse registry.
* **Race times are venue local time** (`race.scheduled_start`); cut-offs compare with the venue clock
  (`venue.timezone_name`). Audit / withdrawal timestamps stay UTC.
* **No time-zone conversion of `LocalDateTime`.** JDBC URLs carry `connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true
  &preserveInstants=false` and `hibernate.jdbc.time_zone` is not set: a value is stored exactly as entered and read back
  unchanged, whatever the JVM time zone. (With conversion on, a 13:00 race read back as 07:00 on a Chicago JVM.)
* **Concurrency:** every entry, declaration, start and result change locks the race row (`SELECT ... FOR UPDATE`),
  so saddlecloth numbers, field size and status transitions are serialised; triggers back the cross-race rules.

## Stage 5 additions

* **Settle on what the owner certifies.** wagering and prizes read races, runners and results through read-only refs
  (`RaceRef`, `RaceMeetingRef`, `RaceEntryRef`, `RaceResultRef` in common) for screens and joins, but settlement asks
  racing-operations-service (`GET /api/v1/races/{id}`) and only proceeds when the race is OFFICIAL. Prize splits ask
  horse-registry-service for the owners in force on race day.
* **One write back across services, by API.** prizes-settlement-service pays a winning ticket by calling
  `POST wagering /api/v1/tickets/{id}/paid` (allowed for WAGERING_MANAGE or the `svc-prizes` service account, configurable),
  then records its own payout. The call is idempotent, so a retry after a failure is safe.
* **Pari-mutuel arithmetic is pure code** (`DividendCalculator`, `PrizeCalculator`) - no I/O, so it can be unit-tested
  and reviewed apart from the services. Dividends are per 1.00 stake, stake included, rounded down to the cent.
* **Accounting without double counting.** The purse is expensed when the race is declared (RACING / PURSE_COMMITMENT,
  Dr 5100 / Cr 2300). Approving prize money posts only the difference (PRIZE_AWARD or PRIZE_UNAWARDED) and the
  withholding; paying moves 2300 to the bank. On the tote side: handle Dr 1110 / Cr 2210, settlement moves the pool
  liability to takeout revenue (4100) and dividends payable (2200), breakage to 4100, refunds and payouts out of 1110.
* **Concurrency:** sales, suspend / close / void and settlement lock the pool row (`SELECT ... FOR UPDATE`); payouts and
  awards lock their own rows. The auto-close job runs every 30 s under `system:pool-close`, one transaction per pool.
* **Idempotent sales.** Every sale carries an idempotency key (the window form generates one per form); repeating a
  request with the same key returns the ticket already sold (HTTP 200 instead of 201).

## Stage 6 additions

* **Standing is decided where the membership lives.** hospitality-service shows members through the read-only `MemberRef`
  (membership.club_member) but asks `GET membership /api/v1/members/standing?memberId=|partyId=` before a reservation,
  an event booking or a member-account charge. The same call resolves a dependent to the member's account.
* **Locks per resource:** reservations lock the outlet row (tables and capacity checked together), event bookings lock
  the event row (capacity, SOLD_OUT), POS lines lock the order; triggers back each rule in the database.
* **Tax and prices are data.** Sales tax rates are fee-schedule rows per TAX_CODE; an event's price per attendee is the
  fee `HOSPITALITY / EVENT_<event code>`, kept by the event form. Lines copy price and tax when entered, so a later
  price change never alters an open bill.
* **Venue local time** for reservations, bills and events (like race times); nightly jobs run in UTC under named system
  actors (`system:membership-expiry`).
* **Tender** is not a column of `pos_order`; it decides which event codes the payment posts (cash / card vs member
  account) and appears in the GL description.

## Stage 7 additions

* **Stock moves only through inventory-service.** procurement-service never writes `inventory.*`; posting a goods
  receipt calls `POST inventory /api/v1/receipts` per accepted line and a reversal `POST /api/v1/supplier-returns`
  (client credentials `svc-procurement`, allowed by `turfclub.inventory.receipt-client`). Both are idempotent on
  (`GOODS_RECEIPT_LINE`, line id): if the procurement transaction fails after the stock was booked, posting again gets
  200 "repeated" and nothing doubles.
* **Remote calls first, local writes after.** The receipt posting locks only procurement rows (receipt, order lines -
  never joined to the item, because `FOR UPDATE` would then lock `inventory.inventory_item` and wait on inventory-service,
  which locks the same item to book the stock). Inventory serialises all movements of an item with `SELECT ... FOR UPDATE`
  on the item row, so the no-negative-stock check cannot be raced.
* **One GL class per item category** (reference data ITEM_CATEGORY_CLASS, maintained on the category screen) decides
  the event code suffix: FEED -> base code (1300 / 5300), FNB -> `_FNB` (1310 / 5200), STORES -> `_STORES` (1320 / 5500).
  A goods receipt with items of several classes publishes one event per class; the shared `InventoryGlClasses`
  bean resolves it the same way in both services.
* **Who posts what:** manual movements post from inventory (STOCK_ISSUE / STOCK_GAIN / STOCK_ADJUSTMENT / STOCK_RETURN;
  transfers post nothing); receipts and supplier returns raised by purchasing post from procurement
  (GOODS_RECEIVED / GOODS_RETURNED, party = supplier) - never twice.
* **Segregation of duties:** the user who raised a purchase order cannot approve it (`turfclub.procurement.separate-approver`).

## Stage 8 additions

* **Account overrides on events.** `publisher.publish(..., debitAccountCode, creditAccountCode)` names the account that
  replaces the posting rule's account on that side; the rule still decides the other side and that the event is allowed
  at all. finance-gl-service accepts only active posting accounts of the event's entity. AP expense lines, AR revenue
  lines and the bank side of payments / receipts / bank charges use it - one rule per event type instead of one per account.
* **AR is the one receivables sub-ledger without coupling the modules to it.** Modules keep posting their own events
  (MEMBERSHIP_FEE, RACE_ENTRY_FEE, POS_MEMBER_CHARGE ...). finance-ar-service reads the POSTED ones listed in reference
  domain AR_IMPORT_EVENT once a minute and builds `accounted_by_source` invoices (receivable = the rule's debit account,
  so receipts in AR credit 1200 or 1210 correctly). Settlement / cancellation events made in the module are applied as
  receipts / credits; `ar_import` (unique per outbox event) makes the import idempotent and lists the exceptions.
* **Three-way match in AP**: received value comes from procurement's order lines (read-only view), invoiced value from
  other approved invoices; posting clears GRNI only up to what is open, the excess is price variance.
* **Treasury reconciles against the GL itself**: candidates are posted journal lines on the bank's GL account (read-only
  view of `financial_gl.journal_line`) with the same amount within MATCH_WINDOW_DAYS; GL lines on no statement are the
  outstanding items, so GL balance - outstanding = statement closing balance.
* **Segregation of duties** in AP like purchasing: the user who entered an invoice cannot approve it (`turfclub.ap.separate-approver`).

