"""Read tools of the AI Licensing Officer (service account ai-licensing: SVC_READ only - it changes nothing in the ERP)."""
from __future__ import annotations

from ...platform.tools import DATE, ID, ToolContext, Toolbox, as_date, as_int, upper

TOOLS = Toolbox("licensing")


@TOOLS.tool("participant", "PARTICIPANT", "A jockey, trainer or owner: every licence (type, number, validity, status), "
            "jockey contracts and horses in training.", {"party_id": ID}, ("party_id",))
def participant(ctx: ToolContext, party_id):
    return ctx.get("PARTICIPANT", f"/participants/{as_int(party_id, 'party_id', True)}")


@TOOLS.tool("licence_check", "PARTICIPANT", "Does the person hold a valid licence of a type on a given day.",
            {"party_id": ID, "type": {"type": "string", "enum": ["JOCKEY", "TRAINER", "OWNER"]}, "date": DATE},
            ("party_id", "type", "date"))
def licence_check(ctx: ToolContext, party_id, type, date):  # noqa: A002 - the tool argument is called type
    return ctx.get("PARTICIPANT", "/licences/check", partyId=as_int(party_id, "party_id", True), type=upper(type),
                   date=as_date(date, "date"))


@TOOLS.tool("race_card", "RACING", "The race card of a meeting: races, runners, jockeys and trainers.",
            {"meeting_id": ID}, ("meeting_id",))
def race_card(ctx: ToolContext, meeting_id):
    return ctx.get("RACING", f"/meetings/{as_int(meeting_id, 'meeting_id', True)}/race-card")


@TOOLS.tool("party_details", "CORE", "The person in the party register: e-mail, phone, status.", {"party_id": ID}, ("party_id",))
def party_details(ctx: ToolContext, party_id):
    return ctx.get("CORE", f"/parties/{as_int(party_id, 'party_id', True)}")
