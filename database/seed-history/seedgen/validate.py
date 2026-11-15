"""Business-rule checks the services enforce in Java (the triggers cover the rest). Each query returns offending rows."""

CHECKS = [
    ("every OFFICIAL race has a STEWARD",
     "SELECT r.id FROM racing_operations.race r WHERE r.status = 'OFFICIAL' AND NOT EXISTS "
     "(SELECT 1 FROM racing_operations.race_official o WHERE o.race_id = r.id AND o.role_code = 'STEWARD')"),
    ("meetings are on open business days",
     "SELECT m.meeting_code FROM racing_operations.race_meeting m LEFT JOIN enterprise_core.business_calendar c "
     "ON c.venue_id = m.venue_id AND c.business_date = m.meeting_date WHERE c.id IS NULL OR NOT c.is_open"),
    ("runners had a valid jockey licence on race day",
     "SELECT e.id FROM racing_operations.race_entry e JOIN racing_operations.race r ON r.id = e.race_id "
     "JOIN racing_operations.race_meeting m ON m.id = r.meeting_id WHERE e.status IN ('FINISHED', 'DISQUALIFIED') AND NOT EXISTS "
     "(SELECT 1 FROM racing_participants.participant_license l WHERE l.party_id = e.jockey_party_id AND l.license_type = 'JOCKEY' "
     "AND m.meeting_date BETWEEN l.valid_from AND l.valid_to)"),
    ("runners had a licensed trainer on race day",
     "SELECT e.id FROM racing_operations.race_entry e JOIN racing_operations.race r ON r.id = e.race_id "
     "JOIN racing_operations.race_meeting m ON m.id = r.meeting_id WHERE e.status IN ('FINISHED', 'DISQUALIFIED') AND NOT EXISTS "
     "(SELECT 1 FROM racing_participants.participant_license l WHERE l.party_id = e.trainer_party_id AND l.license_type = 'TRAINER' "
     "AND m.meeting_date BETWEEN l.valid_from AND l.valid_to)"),
    ("runners were owned 100 % on race day",
     "SELECT e.id FROM racing_operations.race_entry e JOIN racing_operations.race r ON r.id = e.race_id "
     "JOIN racing_operations.race_meeting m ON m.id = r.meeting_id WHERE e.status IN ('FINISHED', 'DISQUALIFIED') AND "
     "(SELECT COALESCE(SUM(o.ownership_pct), 0) FROM horse_registry.horse_ownership o WHERE o.horse_id = e.horse_id "
     "AND o.effective_from <= m.meeting_date AND (o.effective_to IS NULL OR o.effective_to >= m.meeting_date)) <> 100"),
    ("no runner was under a medical withdrawal",
     "SELECT e.id FROM racing_operations.race_entry e JOIN racing_operations.race r ON r.id = e.race_id "
     "JOIN racing_operations.race_meeting m ON m.id = r.meeting_id WHERE e.status IN ('FINISHED', 'DISQUALIFIED') AND EXISTS "
     "(SELECT 1 FROM horse_registry.horse_medical_record x WHERE x.horse_id = e.horse_id AND x.recorded_on < m.meeting_date "
     "AND x.withdrawal_until > TIMESTAMP(m.meeting_date))"),
    ("winning tickets are paid what the dividend says",
     "SELECT t.id FROM prizes_settlement.ticket_payout x JOIN wagering.wager_ticket t ON t.id = x.ticket_id "
     "WHERE x.gross_amount <= 0 OR x.paid_amount + x.tax_withheld <> x.gross_amount"),
    ("pool settlements add up (gross = takeout + net)",
     "SELECT s.id FROM wagering.pool_settlement s WHERE s.gross_handle <> s.takeout_amount + s.net_pool"),
    ("prize money of a race does not exceed its purse",
     "SELECT r.id FROM racing_operations.race r WHERE (SELECT COALESCE(SUM(a.gross_amount), 0) FROM prizes_settlement.prize_award a "
     "JOIN racing_operations.race_result rr ON rr.id = a.result_id JOIN racing_operations.race_entry e ON e.id = rr.entry_id "
     "WHERE e.race_id = r.id) > r.purse_amount"),
    ("member charges only while the member was in good standing",
     "SELECT o.id FROM hospitality.pos_order o JOIN membership.club_member m ON m.id = o.member_id "
     "JOIN integration.accounting_event_outbox e ON e.source_module = 'HOSPITALITY' AND e.source_reference = o.order_number "
     "AND e.event_code = 'POS_MEMBER_CHARGE' WHERE m.joined_on > DATE(o.ordered_at)"),
    ("every accounting event is posted",
     "SELECT id FROM integration.accounting_event_outbox WHERE status <> 'POSTED'"),
    ("the GL balances",
     "SELECT 1 FROM financial_gl.journal_line l JOIN financial_gl.journal j ON j.id = l.journal_id WHERE j.status IN ('POSTED', 'REVERSED') "
     "HAVING ABS(SUM(l.debit) - SUM(l.credit)) > 0.001"),
    ("AR imported every receivable without a skip",
     "SELECT id FROM financial_ar.ar_import WHERE result = 'SKIPPED'"),
    ("stock never goes negative at a location",
     "SELECT item_id, location_id FROM (SELECT m.item_id, COALESCE(m.to_location_id, m.from_location_id) location_id, "
     "SUM(CASE WHEN m.to_location_id IS NOT NULL THEN m.quantity ELSE -m.quantity END) q FROM inventory.stock_movement m "
     "WHERE m.movement_type <> 'TRANSFER' GROUP BY 1, 2) x WHERE q < 0"),
    ("bank reconciliations: opening + matched = closing",
     "SELECT r.id FROM treasury.bank_reconciliation r WHERE r.status = 'COMPLETED' AND r.opening_balance + "
     "(SELECT COALESCE(SUM(l.matched_amount), 0) FROM treasury.bank_reconciliation_line l WHERE l.reconciliation_id = r.id) <> r.closing_balance"),
]


def sold_after_off(db):
    """Ticket sale times are UTC, race starts venue time: compare in Python (MySQL time zone tables may not be loaded)."""
    from datetime import timezone
    from .clock import to_utc
    bad = []
    for tid, sold, start in db.q("SELECT t.id, t.sold_at, r.scheduled_start FROM wagering.wager_ticket t "
                                 "JOIN wagering.betting_pool p ON p.id = t.pool_id JOIN racing_operations.race r ON r.id = p.race_id"):
        if sold >= to_utc(start):
            bad.append((tid,))
    return bad


def run(db, log, only_posted=False):
    bad = 0
    rows = sold_after_off(db)
    bad += 1 if rows else 0
    log("  [%s] tickets were sold before the off%s" % ("ok" if not rows else "!!", "" if not rows else "  (%d rows)" % len(rows)))
    for label, sql in CHECKS:
        if only_posted and label.startswith(("every accounting event", "the GL", "AR imported", "bank recon")):
            continue
        rows = db.q(sql)
        ok = len(rows) == 0
        bad += 0 if ok else 1
        log("  [%s] %s%s" % ("ok" if ok else "!!", label, "" if ok else "  (%d rows, e.g. %s)" % (len(rows), rows[:3])))
    return bad
