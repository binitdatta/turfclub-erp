"""Read tools of the AI Raceday Steward's Aide (service account ai-steward-aide: SVC_READ + SVC_ENTRY_SCRATCH)."""
from __future__ import annotations

from ...platform.tools import DATE, ID, ToolContext, Toolbox, as_date, as_int, upper

TOOLS = Toolbox("steward_aide")


@TOOLS.tool("race_card", "RACING", "The race card of a meeting: every race with its runners (saddlecloth, horse, jockey, "
            "trainer, weight, status) and officials.", {"meeting_id": ID}, ("meeting_id",))
def race_card(ctx: ToolContext, meeting_id):
    return ctx.get("RACING", f"/meetings/{as_int(meeting_id, 'meeting_id', True)}/race-card")


@TOOLS.tool("runner_checks", "RACING", "The ERP's pre-race checks for every live runner of a race (horse eligibility, "
            "jockey and trainer licences, double bookings), with the scratch deadline.", {"race_id": ID}, ("race_id",))
def runner_checks(ctx: ToolContext, race_id):
    return ctx.get("RACING", f"/races/{as_int(race_id, 'race_id', True)}/runner-checks")


@TOOLS.tool("horse_details", "HORSE", "A horse in the registry: status, passport, owners in force and any running medical "
            "(vet) withdrawal with its dates.", {"horse_id": ID}, ("horse_id",))
def horse_details(ctx: ToolContext, horse_id):
    return ctx.get("HORSE", f"/horses/{as_int(horse_id, 'horse_id', True)}")


@TOOLS.tool("horse_eligibility", "HORSE", "May the horse race on a given day, and if not, why.",
            {"horse_id": ID, "date": DATE}, ("horse_id", "date"))
def horse_eligibility(ctx: ToolContext, horse_id, date):
    return ctx.get("HORSE", f"/horses/{as_int(horse_id, 'horse_id', True)}/eligibility", date=as_date(date, "date"))


@TOOLS.tool("licence_check", "PARTICIPANT", "Does a jockey or trainer hold a valid licence on a given day.",
            {"party_id": ID, "type": {"type": "string", "enum": ["JOCKEY", "TRAINER"]}, "date": DATE},
            ("party_id", "type", "date"))
def licence_check(ctx: ToolContext, party_id, type, date):  # noqa: A002 - the tool argument is called type
    return ctx.get("PARTICIPANT", "/licences/check", partyId=as_int(party_id, "party_id", True), type=upper(type),
                   date=as_date(date, "date"))


@TOOLS.tool("participant", "PARTICIPANT", "A jockey or trainer: licences (with validity dates and status), contracts and "
            "horses in training.", {"party_id": ID}, ("party_id",))
def participant(ctx: ToolContext, party_id):
    return ctx.get("PARTICIPANT", f"/participants/{as_int(party_id, 'party_id', True)}")
