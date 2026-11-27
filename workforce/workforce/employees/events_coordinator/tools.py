"""Read tools of the AI Events Coordinator (service account ai-events: SVC_READ only - it changes nothing in the ERP)."""
from __future__ import annotations

from datetime import timedelta

from ...platform.tools import DATE, ToolContext, Toolbox, as_date, as_int

TOOLS = Toolbox("events")


@TOOLS.tool("upcoming_events", "HOSPITALITY", "Every upcoming club event: outlet, start, capacity, places booked and left, "
            "price, status.", {}, ())
def upcoming_events(ctx: ToolContext):
    return ctx.get("HOSPITALITY", "/events")


@TOOLS.tool("reservations_on", "HOSPITALITY", "Restaurant and bar reservations on a day (outlet, table, time, party size).",
            {"date": DATE}, ("date",))
def reservations_on(ctx: ToolContext, date):
    return ctx.get("HOSPITALITY", "/reservations", date=as_date(date, "date"))


@TOOLS.tool("outlets", "HOSPITALITY", "The club's restaurants, bars and function rooms with their seating capacity.", {}, ())
def outlets(ctx: ToolContext):
    return ctx.get("HOSPITALITY", "/outlets")


@TOOLS.tool("race_meetings", "RACING", "Race meetings in the next days (date, venue, status) - racedays bring the crowds.",
            {"days": {"type": "integer", "description": "How many days ahead (default 21)"}}, ())
def race_meetings(ctx: ToolContext, days=None):
    n = as_int(days, "days") or 21
    return ctx.get("RACING", "/meetings", **{"from": ctx.today.isoformat(), "to": (ctx.today + timedelta(days=max(1, min(n, 90)))).isoformat()})


@TOOLS.tool("stock_below_reorder", "INVENTORY", "Bar, kitchen and feed items at or below their reorder point - relevant to a "
            "busy event.", {}, ())
def stock_below_reorder(ctx: ToolContext):
    return ctx.get("INVENTORY", "/stock/below-reorder")
