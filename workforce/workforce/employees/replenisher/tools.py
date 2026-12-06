"""Read tools of the AI Stores Replenisher (service account ai-replenisher: SVC_READ + SVC_REQUISITION_CREATE)."""
from __future__ import annotations


"""
=============================================================================
FUNCTIONAL AND TECHNICAL DOCUMENTATION
Module: workforce/employees/replenisher/tools.py
AI Employee: Rex - AI Stores Replenisher
Component: AI Investigation Toolbox
Purpose: Provide Controlled, Read-Only ERP Business Investigation Tools
=============================================================================

1. MODULE PURPOSE
-----------------------------------------------------------------------------
This module defines the ERP investigation tools available to Rex,
the AI Stores Replenisher for the Turf Club.

Rex is responsible for investigating inventory shortages and proposing
purchase requisitions for supplies needed to support Turf Club operations.

Unlike a conventional reorder-point batch program, Rex can investigate
business information across several ERP domains before recommending
replenishment quantities.

These domains include:

    INVENTORY:
        Stock availability, item details, reorder points, and costs.

    PROCUREMENT:
        Previous purchase prices, suppliers, open requisitions,
        and purchase order information.

    RACING:
        Upcoming racing meetings that may affect demand for
        stable supplies, hospitality, and other inventory.

    HOSPITALITY:
        Upcoming club functions, dinners, and events that may
        increase demand for food, beverages, and consumables.

The module exposes these investigation capabilities through a
registered Toolbox.

The shared Enterprise AI Workforce Engine can make these tools
available to Anthropic Claude during Rex's investigation phase.

IMPORTANT ARCHITECTURAL DISTINCTION:

    Claude determines which available investigation tools to request.

    The Python tool functions determine which ERP endpoints are called.

    The ERP resource servers enforce the underlying access permissions.

    Rex's deterministic plan() function ultimately validates
    the proposed replenishment action.

    Claude does not obtain unrestricted access to the ERP.


2. POSITION IN THE ENTERPRISE AGENTIC AI ARCHITECTURE
-----------------------------------------------------------------------------
The tools.py module participates in the following conceptual workflow:

    Workforce Scheduler / Execution Request
                  |
                  v
          Rex.prepare(ctx)
                  |
                  v
        ERP Inventory Facts
                  |
                  v
       LangGraph Workforce Engine
                  |
                  v
      Anthropic Claude Investigation
                  |
                  v
       Registered Toolbox (TOOLS)
                  |
          +-------+-------+
          |               |
          v               v
    Inventory Tools   Business Context Tools
          |               |
          v               v
      INVENTORY       PROCUREMENT
                     RACING
                     HOSPITALITY
          |               |
          +-------+-------+
                  |
                  v
         ERP API Responses
                  |
                  v
        Claude Business Reasoning
                  |
                  v
        Structured AI Proposal
                  |
                  v
        Rex.plan(ctx, facts, proposal)
                  |
                  v
       Deterministic Policy Validation
                  |
          +-------+-------+
          |       |       |
         AUTO  APPROVAL  SKIP
          |       |
          v       v
       Execute  Buyer Review
          |
          v
       Procurement REST API

The tools in this module are part of the investigation stage.

They are not the transaction-execution mechanism.


3. AUTHENTICATION AND SECURITY CONTEXT
-----------------------------------------------------------------------------
The intended technical identity is:

    Keycloak OAuth Client:
        ai-replenisher

The module description identifies the associated roles:

    SVC_READ
    SVC_REQUISITION_CREATE

The investigation tools exclusively invoke ctx.get(),
which is used to retrieve information from ERP REST endpoints.

They do not invoke POST, PUT, PATCH, or DELETE operations.

CONCEPTUAL AUTHENTICATED REQUEST:

    Anthropic Claude
            |
            v
    Workforce Tool Dispatcher
            |
            v
    Python Tool Function
            |
            v
    ToolContext.get(...)
            |
            v
    Authenticated ERP API Client
            |
            v
    Spring Boot Resource Server
            |
            v
    OAuth Token Validation
            |
            v
    ERP Authorization
            |
            v
    Read-Only Business Data

IMPORTANT:

    Declaring an ERP module in @TOOLS.tool does not
    independently grant Keycloak roles.

    The service account must be configured with the
    necessary permissions.

    The Spring Boot ERP services remain responsible
    for enforcing endpoint authorization.

    The SVC_REQUISITION_CREATE capability is used
    separately by Rex's execute() operation.

    It is not exercised by the read-only tools here.


4. PYTHON IMPORTS AND SHARED TOOL INFRASTRUCTURE
-----------------------------------------------------------------------------
The module imports:

    from __future__ import annotations

    from datetime import date, datetime, timedelta

    from ...platform.tools import (
        ID,
        ToolContext,
        Toolbox,
        as_int,
        matches,
        s
    )

FUTURE ANNOTATIONS:

    from __future__ import annotations

    Enables postponed evaluation of annotations,
    allowing type expressions to be handled without
    requiring immediate runtime resolution.

DATE UTILITIES:

    date:
        Represents a calendar date.

    datetime:
        Parses date and timestamp values.

    timedelta:
        Represents a number of days added to a date.

TOOLBOX:

    Provides the registration mechanism for
    model-accessible Python tools.

TOOLCONTEXT:

    Represents the context passed to a tool,
    including ERP access and the business date
    used by the tool implementations.

ID:

    Reusable parameter schema for ERP identifiers.

as_int:

    Shared integer-conversion and validation helper.

matches:

    Shared text-matching helper used to filter records.

s:

    Shared schema-construction helper for describing
    tool input parameters.

The exact implementations of these shared helpers
reside in platform/tools.py.


5. TOOLBOX REGISTRATION
-----------------------------------------------------------------------------
The module declares:

    TOOLS = Toolbox("replenisher")

This creates a Toolbox associated with Rex's
employee identifier:

    replenisher

The toolbox acts as a registry of the investigation
functions available to the AI Workforce framework.

Each tool is registered using the decorator:

    @TOOLS.tool(...)

The decorator supplies metadata such as:

    - Public tool name.
    - ERP module.
    - Human-readable tool description.
    - Input parameter schema.
    - Required input parameters.

EXAMPLE:

    @TOOLS.tool(
        "stock_on_hand",
        "INVENTORY",
        "Quantity and value on hand ...",
        {"item": s("string", "SKU or description fragment")},
        ("item",)
    )

The decorator associates a Python function
with the model-facing tool definition.

IMPORTANT PYTHON CONCEPT:

    A decorator executes during module loading
    to register or wrap the associated function.

    However, the decorated business function is
    invoked later when the tool dispatcher calls it.

    The decorator does not itself perform the
    ERP request shown inside the function.


6. OPEN PROCUREMENT STATUS CONSTANTS
-----------------------------------------------------------------------------
The module defines:

    OPEN_PO_STATUSES = (
        "DRAFT",
        "APPROVED",
        "SENT",
        "PART_RECEIVED"
    )

    OPEN_REQ_STATUSES = (
        "DRAFT",
        "SUBMITTED",
        "APPROVED"
    )

OPEN_PO_STATUSES:

    Identifies purchase order statuses treated
    as open by Rex's procurement coverage logic.

    DRAFT:
        Purchase order under preparation.

    APPROVED:
        Purchase order approved.

    SENT:
        Purchase order sent to the supplier.

    PART_RECEIVED:
        Purchase order partially received.

OPEN_REQ_STATUSES:

    Identifies requisition statuses treated
    as open by Rex's procurement logic.

    DRAFT:
        Requisition under preparation.

    SUBMITTED:
        Requisition submitted into the process.

    APPROVED:
        Requisition approved.

BUSINESS SIGNIFICANCE:

    Rex must avoid requesting quantities already
    covered by existing procurement commitments.

    The covered_quantities() function in employee.py
    uses these status constants to calculate:

        - Quantities on open requisitions.
        - Quantities outstanding on open purchase orders.

    Those values contribute to determining the
    net uncovered replenishment requirement.

IMPORTANT:

    OPEN_PO_STATUSES is not directly used by
    the tool functions defined in this module.

    It is exported for use by employee.py.


=============================================================================
TOOL 1: stock_on_hand(ctx, item)
=============================================================================

7. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
This tool retrieves stock information for inventory
items matching a supplied SKU or description fragment.

It helps Rex determine:

    - Which inventory items match a search.
    - Where matching stock records are located.
    - What quantities and values are available,
      according to the ERP response.

MODEL-FACING TOOL NAME:

    stock_on_hand

ERP MODULE:

    INVENTORY

ERP ENDPOINT:

    GET /stock

REQUIRED PARAMETER:

    item:
        A SKU or description fragment.

EXAMPLE MODEL TOOL ARGUMENTS:

    {
        "item": "HORSE-FEED"
    }

FUNCTION OPERATION:

    1. Call INVENTORY /stock.

    2. Iterate through the returned stock records.

    3. Compare the supplied search value against
       each record's SKU and description.

    4. Return matching records.

RELEVANT PYTHON EXPRESSION:

    matches(
        item,
        r.get("sku"),
        r.get("description")
    )

The shared matches() helper determines whether
a record matches the requested text.

EXAMPLE USAGE:

    stock_on_hand(ctx, "HORSE-FEED")

POSSIBLE BUSINESS INTERPRETATION:

    Rex can examine whether horse feed stock is
    concentrated in a particular location before
    recommending additional purchases.

IMPORTANT:

    The tool returns existing ERP records.

    It does not calculate aggregate stock totals
    or modify inventory.

    The exact response structure depends on
    the INVENTORY /stock endpoint.


=============================================================================
TOOL 2: item_details(ctx, item_id)
=============================================================================

8. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
This tool retrieves detailed ERP master data
for a single inventory item.

MODEL-FACING TOOL NAME:

    item_details

ERP MODULE:

    INVENTORY

ERP ENDPOINT:

    GET /items/{item_id}

REQUIRED PARAMETER:

    item_id:
        ERP inventory item identifier.

BUSINESS INFORMATION:

    The tool description identifies item details such as:

        - SKU.
        - Description.
        - Category.
        - Unit of measure.
        - Standard cost.
        - Reorder point.
        - Active flag.

EXAMPLE MODEL TOOL ARGUMENTS:

    {
        "item_id": 101
    }

FUNCTION OPERATION:

    1. Receive the requested inventory item ID.

    2. Convert and validate it using as_int().

    3. Build the item-specific REST resource path.

    4. Retrieve the item through ToolContext.get().

RELEVANT PYTHON EXPRESSION:

    as_int(item_id, "item_id", True)

This delegates integer conversion and validation
to the shared helper.

EXAMPLE USAGE:

    item_details(ctx, 101)

CONCEPTUAL ENDPOINT:

    GET /items/101

BUSINESS EXAMPLE:

    Claude investigates an item with SKU
    HORSE-FEED-001.

    It needs the ERP reorder point, unit
    of measure, and standard cost.

    This tool retrieves the item's master record.

IMPORTANT:

    The tool returns ERP item information.

    It does not update item master data.

    Invalid identifiers are handled according
    to the shared as_int() implementation.


=============================================================================
TOOL 3: price_history(ctx, sku, orders_to_scan=25)
=============================================================================

9. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
This tool investigates recent purchase order
pricing for a specified inventory SKU.

Its purpose is to help Rex estimate a realistic
unit purchasing cost rather than relying only
on the ERP's standard cost.

MODEL-FACING TOOL NAME:

    price_history

ERP MODULE:

    PROCUREMENT

ERP ENDPOINTS:

    GET /purchase-orders

    GET /purchase-orders/{id}

INPUT PARAMETERS:

    sku:
        Required inventory SKU.

    orders_to_scan:
        Optional number of purchase orders to inspect.

DEFAULT:

    25

MAXIMUM:

    60

MINIMUM EFFECTIVE SCAN LIMIT:

    1

EXAMPLE MODEL TOOL ARGUMENTS:

    {
        "sku": "HORSE-FEED-001",
        "orders_to_scan": 30
    }

FUNCTION OPERATION:

    1. Validate and constrain orders_to_scan.

    2. Retrieve the purchase order list.

    3. Select up to the configured number of orders.

    4. Retrieve each selected purchase order's details.

    5. Examine its purchase order lines.

    6. Compare each line SKU with the requested SKU.

    7. Collect matching purchase history entries.

    8. Return the matching purchase information.

SCAN LIMIT FORMULA:

    limit = max(
        1,
        min(
            as_int(orders_to_scan, "orders_to_scan") or 25,
            60
        )
    )

This enforces a limit between 1 and 60
after the shared integer conversion and fallback.

EXAMPLES:

    orders_to_scan = 10
        Effective limit = 10

    orders_to_scan = 100
        Effective limit = 60

    orders_to_scan = 0
        Effective limit = 25

    orders_to_scan = None
        Effective limit = 25

SKU COMPARISON:

    str(line.get("sku", "")).upper()
        ==
    str(sku).strip().upper()

This performs case-insensitive equality
after trimming whitespace from the requested SKU.

The stored line SKU is not independently stripped.

RETURN STRUCTURE:

    {
        "sku": requested_sku,
        "ordersScanned": configured_limit,
        "purchases": [
            {
                "poNumber": ...,
                "orderedOn": ...,
                "supplier": ...,
                "status": ...,
                "orderedQty": ...,
                "unitPrice": ...
            }
        ]
    }

BUSINESS EXAMPLE:

    ERP standard unit cost:
        $18.50

    Recent purchase order prices:
        $18.75
        $19.00
        $18.90

    Rex can use this historical information
    when evaluating an appropriate estimated
    unit cost for the proposed requisition.

IMPORTANT IMPLEMENTATION DETAILS:

    - The tool only scans the first N purchase
      orders returned by the ERP endpoint.

    - The "newest first" description relies on
      the ERP returning the orders in that sequence.
      The Python function does not sort them.

    - ordersScanned contains the selected limit,
      not necessarily the actual number of purchase
      orders returned and inspected.

    - The function does not calculate an average,
      weighted average, or preferred supplier price.

    - It does not filter purchase orders by status.

    - It does not create purchase orders or
      change purchase prices.


=============================================================================
TOOL 4: list_suppliers(ctx, query=None)
=============================================================================

10. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
This tool retrieves supplier information from
the Procurement ERP module.

It allows Rex to investigate suppliers associated
with the club's purchasing operations.

MODEL-FACING TOOL NAME:

    list_suppliers

ERP MODULE:

    PROCUREMENT

ERP ENDPOINT:

    GET /suppliers

OPTIONAL PARAMETER:

    query:
        Supplier code or name search text.

EXAMPLE MODEL TOOL ARGUMENTS:

    {
        "query": "FEED"
    }

FUNCTION OPERATION:

    1. Retrieve the supplier list.

    2. Iterate through supplier records.

    3. Match the optional query against
       supplier code and supplier name.

    4. Return matching supplier records.

EXAMPLE USAGE:

    list_suppliers(ctx, "FEED")

    list_suppliers(ctx)

When no query is provided, the matching behavior
depends on the shared matches() helper.

The tool description indicates that the filter
is optional.

BUSINESS PURPOSE:

    Help Rex investigate potential suppliers,
    payment terms, and supplier status information
    available in the ERP response.

IMPORTANT:

    This tool does not rank suppliers.

    It does not select a winning supplier.

    It does not create supplier records.

    It does not issue purchase orders.


=============================================================================
TOOL 5: open_requisitions(ctx)
=============================================================================

11. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
This tool retrieves purchase requisitions
in the statuses Rex considers open.

MODEL-FACING TOOL NAME:

    open_requisitions

ERP MODULE:

    PROCUREMENT

ERP ENDPOINT:

    GET /requisitions

REQUIRED PARAMETERS:

    None.

BUSINESS PURPOSE:

    Help Rex investigate goods that have already
    entered the procurement requisition process.

This is important for avoiding duplicate
replenishment recommendations.

FUNCTION OPERATION:

    1. Create an empty output list.

    2. Iterate through OPEN_REQ_STATUSES.

    3. Retrieve requisitions in each status.

    4. Extend the output list with the results.

    5. Return the combined list.

OPEN STATUSES:

    DRAFT
    SUBMITTED
    APPROVED

CONCEPTUAL HTTP CALLS:

    GET /requisitions?status=DRAFT

    GET /requisitions?status=SUBMITTED

    GET /requisitions?status=APPROVED

EXAMPLE USAGE:

    open_requisitions(ctx)

The tool returns the combined requisition
records from these three status queries.

BUSINESS EXAMPLE:

    Rex detects that 100 bags of horse feed
    are required.

    An existing submitted requisition already
    requests 40 bags.

    Rex should consider that existing request
    when determining uncovered demand.

IMPORTANT:

    This tool provides investigation data.

    The separate covered_quantities() function
    performs deterministic aggregation of
    procurement coverage.

    The function does not separately retrieve
    individual requisition details; whether
    returned requisitions include their lines
    depends on the list endpoint response.

    No explicit deduplication or sorting is performed.

    It does not modify or approve requisitions.


=============================================================================
TOOL 6: upcoming_race_meetings(ctx, days=21)
=============================================================================

12. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
This tool retrieves upcoming race meetings
within a configurable calendar-day window.

It supplies future operational demand context
for Rex's replenishment investigation.

MODEL-FACING TOOL NAME:

    upcoming_race_meetings

ERP MODULE:

    RACING

ERP ENDPOINT:

    GET /meetings

OPTIONAL PARAMETER:

    days:
        Number of days ahead to investigate.

DEFAULT:

    21 days

ALLOWED EFFECTIVE RANGE:

    1 through 60 days

FUNCTION OPERATION:

    1. Read the requested days value.

    2. Convert it using as_int().

    3. Apply the default and range limits.

    4. Use ctx.today as the beginning date.

    5. Calculate the ending date.

    6. Call the RACING meetings endpoint
       with from and to parameters.

DATE FORMULA:

    Start Date:

        ctx.today

    End Date:

        ctx.today + timedelta(days=n)

EXAMPLE:

    ctx.today = date(2026, 12, 1)

    days = 21

    Start:
        2026-12-01

    End:
        2026-12-22

CONCEPTUAL HTTP CALL:

    GET /meetings?from=2026-12-01&to=2026-12-22

EXAMPLE USAGE:

    upcoming_race_meetings(ctx)

    upcoming_race_meetings(ctx, 14)

BUSINESS EXAMPLE:

    Rex identifies multiple race meetings
    scheduled during the next two weeks.

    These meetings may increase demand for:

        - Horse feed and stable supplies.
        - Food and beverage inventory.
        - Cleaning consumables.
        - Hospitality-related supplies.

    Claude can consider these future activities
    when recommending replenishment quantities.

IMPORTANT:

    The tool retrieves upcoming meetings.

    It does not forecast consumption quantities.

    It does not modify the racing schedule.

    The ERP endpoint determines the precise
    interpretation of the from/to date boundaries.

    The function uses calendar-day arithmetic,
    not business-day scheduling.


=============================================================================
TOOL 7: upcoming_club_events(ctx, days=21)
=============================================================================

13. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
This tool retrieves upcoming hospitality events
within a configurable calendar-day window.

It helps Rex understand future inventory demand
associated with Turf Club activities.

MODEL-FACING TOOL NAME:

    upcoming_club_events

ERP MODULE:

    HOSPITALITY

ERP ENDPOINT:

    GET /events

OPTIONAL PARAMETER:

    days:
        Number of days ahead to investigate.

DEFAULT:

    21 days

ALLOWED EFFECTIVE RANGE:

    1 through 60 days

BUSINESS CONTEXT:

    Upcoming club activities may include:

        - Member dinners.
        - Banquets.
        - Corporate functions.
        - Hospitality events.
        - Other scheduled club gatherings.

These events can influence demand for food,
beverages, cleaning supplies, and other stock.

FUNCTION OPERATION:

    1. Validate the requested days value.

    2. Determine the final calendar-day window.

    3. Retrieve hospitality event records.

    4. Read each event's startAt value.

    5. Convert startAt into a date using _day().

    6. Retain events within the requested window.

    7. Return the matching event records.

DATE WINDOW:

    ctx.today <= event_start <= end

This means both the beginning and ending
dates are included.

EXAMPLE:

    ctx.today = date(2026, 12, 1)

    days = 21

    End date:
        2026-12-22

    An event starting on 2026-12-10:
        Included.

    An event starting on 2026-12-25:
        Excluded.

    An event without a usable startAt:
        Excluded.

EXAMPLE USAGE:

    upcoming_club_events(ctx)

    upcoming_club_events(ctx, 30)

BUSINESS EXAMPLE:

    Rex identifies a large club dinner
    scheduled for the following weekend.

    Claude can investigate the event context
    before estimating additional requirements
    for kitchen and hospitality inventory.

IMPORTANT:

    The Python function retrieves the full
    event list and filters it locally.

    It does not pass the calculated dates
    as query parameters to the ERP endpoint.

    The tool does not predict quantities
    or generate event-specific purchase orders.

    The returned records retain their original
    ERP response structure.


=============================================================================
INTERNAL HELPER: _day(value) -> date | None
=============================================================================

14. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
The _day() helper converts an ERP event date
or timestamp into a Python date object.

It is used by upcoming_club_events() to determine
whether an event falls within the requested
calendar-day window.

FUNCTION SIGNATURE:

    def _day(value) -> date | None:

RETURN TYPE:

    date | None

The function returns:

    date:
        When a usable date is extracted.

    None:
        When the input is missing, empty,
        or cannot be interpreted by its parsers.

PROCESSING STEPS:

    STEP 1:

        if not value:
            return None

        Reject missing or falsey values.

    STEP 2:

        datetime.fromisoformat(str(value)).date()

        Attempt to parse the complete input
        as an ISO-compatible datetime.

    STEP 3:

        date.fromisoformat(str(value)[:10])

        If datetime parsing raises ValueError,
        try parsing the first ten characters
        as an ISO date.

    STEP 4:

        return None

        If both parsing attempts raise
        ValueError, return None.

EXAMPLE CALLS:

    _day("2026-12-10")

        date(2026, 12, 10)

    _day("2026-12-10T18:30:00")

        date(2026, 12, 10)

    _day(None)

        None

    _day("INVALID")

        None

BUSINESS PURPOSE:

    Normalize event start dates for
    consistent date-window comparisons.

IMPORTANT:

    The helper does not query ERP data.

    It does not convert timestamps into
    the Turf Club's local timezone.

    For offset-bearing timestamps, .date()
    extracts the calendar date represented
    by the parsed timestamp.

    The helper is internal and is not
    registered as a Claude investigation tool.


15. COMPLETE BUSINESS INVESTIGATION EXAMPLE
-----------------------------------------------------------------------------
Assume Rex is investigating a shortage
of horse feed ahead of several race meetings.

INITIAL ERP INVENTORY FACTS:

    SKU:
        HORSE-FEED-001

    On-hand quantity:
        35 bags

    ERP reorder point:
        50 bags

    ERP suggested quantity:
        100 bags

    Existing procurement coverage:
        60 bags

    Net uncovered requirement:
        40 bags

STEP 1 - INSPECT INVENTORY

    Tool:

        stock_on_hand

    Arguments:

        {"item": "HORSE-FEED-001"}

    Purpose:

        Inspect matching stock records
        and their locations.

STEP 2 - INSPECT ITEM MASTER DATA

    Tool:

        item_details

    Arguments:

        {"item_id": 101}

    Purpose:

        Confirm unit of measure,
        standard cost, and reorder point.

STEP 3 - INVESTIGATE RECENT PRICES

    Tool:

        price_history

    Arguments:

        {
            "sku": "HORSE-FEED-001",
            "orders_to_scan": 25
        }

    Purpose:

        Examine recent purchase order prices
        for the same inventory item.

STEP 4 - INVESTIGATE SUPPLIERS

    Tool:

        list_suppliers

    Arguments:

        {"query": "FEED"}

    Purpose:

        Retrieve potentially relevant
        supplier records.

STEP 5 - CHECK OPEN REQUISITIONS

    Tool:

        open_requisitions

    Arguments:

        {}

    Purpose:

        Review existing requisition activity.

STEP 6 - INVESTIGATE UPCOMING RACES

    Tool:

        upcoming_race_meetings

    Arguments:

        {"days": 21}

    Purpose:

        Understand upcoming racing demand.

STEP 7 - INVESTIGATE CLUB EVENTS

    Tool:

        upcoming_club_events

    Arguments:

        {"days": 21}

    Purpose:

        Understand scheduled hospitality demand.

STEP 8 - PRODUCE A STRUCTURED PROPOSAL

    After investigating the available business data,
    Claude may propose a replenishment quantity,
    estimated cost, needed-by date, and explanation.

STEP 9 - APPLY DETERMINISTIC VALIDATION

    Rex.plan() validates the structured proposal
    against the authoritative worklist and
    configured procurement policies.

STEP 10 - GOVERNED EXECUTION

    The Workforce Engine determines whether
    the action can execute automatically
    or requires buyer approval.

IMPORTANT:

    This sequence is an illustrative investigation.

    The model is not required by tools.py to
    invoke every tool in this order.

    Tool selection and invocation are managed
    by the shared model orchestration framework.


16. FUNCTIONAL RESPONSIBILITY MATRIX
-----------------------------------------------------------------------------
Tool / Component         ERP Module     Business Responsibility
-----------------------------------------------------------------------------
stock_on_hand            INVENTORY      Find matching stock records
                                        and quantities.

item_details             INVENTORY      Retrieve item master data.

price_history            PROCUREMENT    Investigate historical
                                        purchase order prices.

list_suppliers           PROCUREMENT    Find supplier records.

open_requisitions        PROCUREMENT    Retrieve open requisitions.

upcoming_race_meetings   RACING         Investigate future
                                        racing activities.

upcoming_club_events     HOSPITALITY    Investigate future
                                        hospitality activities.

_day                    Internal       Normalize event dates.

OPEN_PO_STATUSES         Shared         Define open PO statuses
                                        used by employee.py.

OPEN_REQ_STATUSES        Shared         Define open requisition
                                        statuses.

TOOLS                    Workforce      Register the available
                                        model-facing tools.


17. TECHNICAL CHARACTERISTICS AND LIMITATIONS
-----------------------------------------------------------------------------
A. READ-ONLY INVESTIGATION

    All seven registered tools use ctx.get().

B. NO DIRECT TRANSACTION EXECUTION

    None of these tools creates requisitions
    or purchase orders.

C. TOOLBOX REGISTRATION

    Tools are registered under "replenisher".

D. SHARED API CONTEXT

    ERP requests use the supplied ToolContext.

E. KEYCLOAK AUTHORIZATION

    Effective API access depends on the actual
    service-account permissions and resource servers.

F. REUSABLE INPUT SCHEMAS

    Tool parameters are described using ID and s().

G. INTEGER VALIDATION

    Numeric parameters use the shared as_int() helper.

H. CONFIGURABLE SEARCH WINDOWS

    Racing and Hospitality investigations support
    lookahead periods from 1 to 60 days.

I. PURCHASE HISTORY SCAN LIMIT

    price_history inspects at most the first
    60 purchase orders returned by the ERP.

J. NO LOCAL API ERROR HANDLING

    These functions generally allow API errors
    to propagate to the shared tool framework.

K. NO WRITE AUTHORIZATION DECISIONS

    Tool execution does not determine whether
    a proposed requisition is authorized.

L. NO DETERMINISTIC REPLENISHMENT PLANNING

    The investigation tools retrieve facts.

    Rex.plan() applies the deterministic
    quantity, pricing, and approval rules.

M. NO INVENTORY FORECASTING IMPLEMENTATION

    The tools expose racing and hospitality
    information, but do not calculate
    demand forecasts themselves.

N. RESPONSE SHAPES

    Several tools return ERP records without
    converting them into a new response schema.

    Their returned fields therefore depend
    on the corresponding ERP endpoints.

O. LOCAL FILTERING

    stock_on_hand, list_suppliers, and
    upcoming_club_events perform filtering
    after retrieving endpoint results.

P. REQUEST LIMITS

    The functions do not implement explicit
    API pagination loops.

    Completeness depends on the data returned
    by the ERP client and its endpoints.

Q. DATE NORMALIZATION

    _day() extracts calendar dates but does
    not perform timezone normalization.

R. NO TOOL RESULT PERSISTENCE

    This module does not independently write
    tool responses to the Workforce database.


18. RELATIONSHIP TO employee.py
-----------------------------------------------------------------------------
The Employee manifest in employee.py includes:

    toolbox=TOOLS

This connects the registered tools in tools.py
to Rex's Employee configuration.

The relationship is:

    tools.py:

        Defines available ERP investigation tools.

    prompt.md:

        Provides Rex's business reasoning instructions.

    employee.py / PROPOSAL_SCHEMA:

        Defines the expected structured AI proposal.

    employee.py / prepare():

        Builds authoritative replenishment facts.

    employee.py / plan():

        Validates the AI proposal and applies
        deterministic procurement policies.

    employee.py / execute():

        Performs authorized requisition creation.

    employee.py / edit_fields():

        Defines editable buyer approval fields.

    employee.py / apply_edits():

        Processes buyer-modified quantities.

ARCHITECTURAL BENEFIT:

    Separating ERP read tools from business
    planning and transaction execution reduces
    coupling between AI investigation and
    authoritative ERP state changes.


19. ENTERPRISE AGENTIC AI DESIGN PRINCIPLES
-----------------------------------------------------------------------------
PRINCIPLE 1 - LEAST PRIVILEGE

    Give AI investigation tools only the
    access needed to retrieve business facts.

PRINCIPLE 2 - CONTROLLED TOOL ACCESS

    Expose explicitly registered operations
    rather than unrestricted ERP access.

PRINCIPLE 3 - BUSINESS CONTEXT

    Combine inventory shortages with relevant
    racing and hospitality demand signals.

PRINCIPLE 4 - DETERMINISTIC ENFORCEMENT

    Never rely solely on an LLM to enforce
    quantity, price, or spending limits.

PRINCIPLE 5 - IDENTITY SEPARATION

    Distinguish the Keycloak service account
    from the ERP business requester party.

PRINCIPLE 6 - HUMAN ACCOUNTABILITY

    Route policy exceptions through authorized
    buyer approval rather than allowing the
    model to override financial controls.

PRINCIPLE 7 - SYSTEM-OF-RECORD AUTHORITY

    ERP services remain authoritative for
    inventory, procurement, and business data.

PRINCIPLE 8 - SEPARATION OF CONCERNS

    Investigation:
        tools.py

    Business reasoning instructions:
        prompt.md

    Structured proposal contract:
        PROPOSAL_SCHEMA

    Policy validation:
        plan()

    Transaction execution:
        execute()


20. FUNCTIONAL SUMMARY
-----------------------------------------------------------------------------
tools.py defines Rex's seven registered,
read-only business investigation tools.

These capabilities allow Rex to examine:

    - Where inventory is available.
    - Which inventory items require replenishment.
    - What the club historically paid for supplies.
    - Which supplier records are available.
    - What requisitions are already in progress.
    - Which race meetings are approaching.
    - Which hospitality events are scheduled.

The resulting business context supports
Anthropic Claude's replenishment analysis.

The module does not authorize or execute
purchase requisitions.

BUSINESS BENEFIT:

    Rex can formulate replenishment proposals
    using cross-functional ERP information
    rather than relying exclusively on
    inventory reorder-point calculations.

TECHNICAL BENEFIT:

    The Toolbox provides a reusable,
    declarative interface between
    Anthropic Claude and authenticated
    enterprise ERP read operations.

ENTERPRISE AGENTIC AI DESIGN PRINCIPLE:

    An enterprise AI employee should investigate
    business conditions through controlled tools,
    propose actions using structured outputs,
    and rely on deterministic application logic
    and authorized workflows to perform
    business transactions.

=============================================================================
"""


from datetime import date, datetime, timedelta

from ...platform.tools import ID, ToolContext, Toolbox, as_int, matches, s

TOOLS = Toolbox("replenisher")

OPEN_PO_STATUSES = ("DRAFT", "APPROVED", "SENT", "PART_RECEIVED")
OPEN_REQ_STATUSES = ("DRAFT", "SUBMITTED", "APPROVED")


@TOOLS.tool("stock_on_hand", "INVENTORY",
            "Quantity and value on hand of an item at every stock location. Use it to see where the stock sits.",
            {"item": s("string", "SKU or description fragment")}, ("item",))
def stock_on_hand(ctx: ToolContext, item):
    return [r for r in ctx.get("INVENTORY", "/stock") if matches(item, r.get("sku"), r.get("description"))]


@TOOLS.tool("item_details", "INVENTORY", "One stock item by id: SKU, description, category, unit, standard cost, reorder "
            "point, active flag.", {"item_id": ID}, ("item_id",))
def item_details(ctx: ToolContext, item_id):
    return ctx.get("INVENTORY", f"/items/{as_int(item_id, 'item_id', True)}")


@TOOLS.tool("price_history", "PROCUREMENT",
            "What the club recently paid for an item: the unit price, supplier and date on the latest purchase orders "
            "that contain it (newest first). Use it to set a realistic estimated unit cost.",
            {"sku": s("string", "The item's SKU"), "orders_to_scan": s("integer", "How many recent purchase orders to "
                                                                        "scan (default 25, max 60)")}, ("sku",))
def price_history(ctx: ToolContext, sku, orders_to_scan=25):
    limit = max(1, min(as_int(orders_to_scan, "orders_to_scan") or 25, 60))
    found = []
    for po in ctx.get("PROCUREMENT", "/purchase-orders")[:limit]:
        detail = ctx.get("PROCUREMENT", f"/purchase-orders/{po['id']}")
        for line in detail.get("lines") or []:
            if str(line.get("sku", "")).upper() == str(sku).strip().upper():
                found.append({"poNumber": detail.get("poNumber"), "orderedOn": detail.get("orderedOn"),
                              "supplier": detail.get("supplierName"), "status": detail.get("status"),
                              "orderedQty": line.get("orderedQty"), "unitPrice": line.get("unitPrice")})
    return {"sku": sku, "ordersScanned": limit, "purchases": found}


@TOOLS.tool("list_suppliers", "PROCUREMENT", "Suppliers with code, payment terms and status. Optional text filter.",
            {"query": s("string", "Filter on supplier code or name")})
def list_suppliers(ctx: ToolContext, query=None):
    return [x for x in ctx.get("PROCUREMENT", "/suppliers") if matches(query, x.get("code"), x.get("name"))]


@TOOLS.tool("open_requisitions", "PROCUREMENT",
            "Requisitions not yet ordered (DRAFT, SUBMITTED, APPROVED) with their lines - what is already being requested.")
def open_requisitions(ctx: ToolContext):
    out = []
    for status in OPEN_REQ_STATUSES:
        out.extend(ctx.get("PROCUREMENT", "/requisitions", status=status))
    return out


@TOOLS.tool("upcoming_race_meetings", "RACING",
            "Race meetings in the next days (default 21) - racedays drive bar, kitchen and stable consumption.",
            {"days": s("integer", "How many days ahead (1-60, default 21)")})
def upcoming_race_meetings(ctx: ToolContext, days=21):
    n = max(1, min(as_int(days, "days") or 21, 60))
    return ctx.get("RACING", "/meetings", **{"from": ctx.today.isoformat(), "to": (ctx.today + timedelta(days=n)).isoformat()})


@TOOLS.tool("upcoming_club_events", "HOSPITALITY",
            "Club events (functions, dinners) starting in the next days (default 21) with places booked.",
            {"days": s("integer", "How many days ahead (1-60, default 21)")})
def upcoming_club_events(ctx: ToolContext, days=21):
    n = max(1, min(as_int(days, "days") or 21, 60))
    end = ctx.today + timedelta(days=n)
    out = []
    for e in ctx.get("HOSPITALITY", "/events"):
        start = _day(e.get("startAt"))
        if start is not None and ctx.today <= start <= end:
            out.append(e)
    return out


def _day(value) -> date | None:
    if not value:
        return None
    try:
        return datetime.fromisoformat(str(value)).date()
    except ValueError:
        try:
            return date.fromisoformat(str(value)[:10])
        except ValueError:
            return None
