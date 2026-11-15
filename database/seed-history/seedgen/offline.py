"""Offline mode: what the running services would do with the history, in-process.

  * OutboxRelay + finance-gl AccountingEventService: each PENDING event -> posting rule -> two-line DRAFT journal (AEV
    number) -> CALL financial_gl.post_journal -> outbox POSTED with the journal id.
  * finance-ar ImportService: POSTED events listed in AR_IMPORT_EVENT become AR invoices / added lines / settlements / credits.

Use it only when the services cannot run; with the services up, `seed_history.py wait` lets the real relays do this."""
from decimal import Decimal

SVC = {"CORE": "svc-core", "HORSE": "svc-horse", "PARTICIPANT": "svc-participants", "RACING": "svc-racing", "WAGERING": "svc-wagering",
       "PRIZE": "svc-prizes", "MEMBERSHIP": "svc-membership", "HOSPITALITY": "svc-hospitality", "INVENTORY": "svc-inventory",
       "PROCUREMENT": "svc-procurement", "AP": "svc-ap", "AR": "svc-ar", "TREASURY": "svc-treasury", "GL": "svc-gl"}


def run(db, log):
    db.real_time()
    n = relay(db, log)
    m = ar_import(db, log)
    log("offline relay: %d events posted, %d AR imports" % (n, m))


# ------------------------------------------------------------------ GL posting
def relay(db, log):
    db.commit()
    accounts = {code: (i, bool(p), bool(a)) for code, i, p, a in db.q(
        "SELECT account_code, id, allow_posting, active FROM financial_gl.gl_account WHERE entity_id = 1")}
    rules = {(m, c): (dr, cr) for m, c, dr, cr in db.q(
        "SELECT source_module, event_code, debit_account_id, credit_account_id FROM financial_gl.posting_rule WHERE entity_id = 1 AND active")}
    done = 0
    while True:
        rows = db.q("SELECT id, entity_id, source_module, event_code, source_reference, event_date, currency, amount, party_id, description, "
                    "debit_account_code, credit_account_code, attempts FROM integration.accounting_event_outbox "
                    "WHERE status IN ('PENDING', 'SENT') ORDER BY id LIMIT 2000")
        if not rows:
            break
        for (oid, entity, module, code, ref, day, cur, amount, party, text, dr_code, cr_code, attempts) in rows:
            relay_actor = "system:outbox-" + module.lower()
            try:
                jid = post_event(db, accounts, rules, entity, module, code, ref, day, cur, Decimal(amount), party, text, dr_code, cr_code)
                db.x("SET @app_actor = %s", (relay_actor,))
                db.x("UPDATE integration.accounting_event_outbox SET status = 'POSTED', attempts = %s, journal_id = %s, last_error = NULL, "
                     "updated_by = %s WHERE id = %s", (attempts + 1, jid, relay_actor, oid))
                db.commit()
            except Exception as ex:  # noqa: BLE001 - recorded on the event like the relay does
                db.rollback()
                db.x("SET @app_actor = %s", (relay_actor,))
                db.x("UPDATE integration.accounting_event_outbox SET status = 'FAILED', attempts = %s, last_error = %s, updated_by = %s "
                     "WHERE id = %s", (attempts + 1, str(ex)[:1000], relay_actor, oid))
                db.commit()
            done += 1
            if done % 5000 == 0:
                log("  posted %d events" % done)
    return done


def post_event(db, accounts, rules, entity, module, code, ref, day, cur, amount, party, text, dr_code, cr_code):
    actor = "service-account-" + SVC.get(module, "svc-" + module.lower())
    db.x("SET @app_actor = %s", (actor,))
    db.actor = actor
    existing = db.one("SELECT id, status FROM financial_gl.journal WHERE entity_id = %s AND source_module = %s AND source_reference = %s",
                      (entity, module, ref))
    if existing and existing[1] != "DRAFT":
        return existing[0]
    if existing:
        db.x("DELETE FROM financial_gl.journal_line WHERE journal_id = %s", (existing[0],))
        db.x("DELETE FROM financial_gl.journal WHERE id = %s", (existing[0],))
    if (module, code) not in rules:
        raise ValueError("No active posting rule for %s / %s" % (module, code))
    dr, cr = rules[(module, code)]
    for override, slot in ((dr_code, 0), (cr_code, 1)):
        if override:
            a = accounts.get(override)
            if a is None or not a[1] or not a[2]:
                raise ValueError("Account %s is not an active posting account." % override)
            if slot == 0:
                dr = a[0]
            else:
                cr = a[0]
    if dr == cr:
        raise ValueError("Debit and credit account are the same.")
    period = db.one("SELECT id, status FROM financial_gl.fiscal_period WHERE entity_id = %s AND %s BETWEEN start_date AND end_date", (entity, day))
    if period is None:
        raise ValueError("No fiscal period covers %s" % day)
    if period[1] != "OPEN":
        raise ValueError("Fiscal period is %s" % period[1])
    jno = db.next_doc("AEV", day, entity)
    jid = db.ins("financial_gl.journal", dict(entity_id=entity, period_id=period[0], journal_no=jno, journal_date=day, currency=cur,
                                              source_module=module, source_reference=ref, status="DRAFT"))
    desc = (text or "%s %s %s" % (module, code, ref))[:255]
    db.ins("financial_gl.journal_line", dict(journal_id=jid, line_no=1, account_id=dr, description=desc, debit=amount, credit=0, party_id=party))
    db.ins("financial_gl.journal_line", dict(journal_id=jid, line_no=2, account_id=cr, description=desc, debit=0, credit=amount, party_id=party))
    db.commit()
    db.x("CALL financial_gl.post_journal(%s, %s)", (jid, actor))
    return jid


# ------------------------------------------------------------------ AR import
def ar_import(db, log):
    db.commit()
    db.actor = "system:ar-import"
    db.x("SET @app_actor = %s", (db.actor,))
    rules = dict(db.q("SELECT v.value_key, v.value_label FROM reference_data.ref_value v JOIN reference_data.ref_domain d ON d.id = v.domain_id "
                      "WHERE d.domain_code = 'AR_IMPORT_EVENT' AND v.active"))
    terms = int(db.one("SELECT amount FROM reference_data.fee_schedule WHERE entity_id = 1 AND module_code = 'AR' AND fee_code = 'TERMS_DAYS'") or 30)
    accounts = {i: (code, kind) for i, code, kind in db.q("SELECT id, account_code, account_type FROM financial_gl.gl_account")}
    rule_acc = {(m, c): (dr, cr) for m, c, dr, cr in db.q(
        "SELECT source_module, event_code, debit_account_id, credit_account_id FROM financial_gl.posting_rule WHERE entity_id = 1 AND active")}
    keys = list(rules)
    marks = ", ".join(["%s"] * len(keys))
    total = 0
    while True:
        rows = db.q("SELECT o.id, o.entity_id, o.source_module, o.event_code, o.source_reference, o.event_date, o.currency, o.amount, "
                    "o.party_id, o.description FROM integration.accounting_event_outbox o WHERE o.status = 'POSTED' "
                    "AND CONCAT(o.source_module, ':', o.event_code) IN (%s) "
                    "AND NOT EXISTS (SELECT 1 FROM financial_ar.ar_import a WHERE a.outbox_event_id = o.id) ORDER BY o.id LIMIT 2000" % marks, keys)
        progressed = 0
        for e in rows:
            res = apply(db, e, rules["%s:%s" % (e[2], e[3])], terms, accounts, rule_acc)
            db.commit()
            if res is not None:
                progressed += 1
                total += 1
        if not rows or progressed == 0:
            break
        if total and total % 5000 < progressed:
            log("  AR imported %d" % total)
    return total


def record(db, e, invoice_id, result, message=None):
    db.ins("financial_ar.ar_import", dict(outbox_event_id=e[0], source_module=e[2], event_code=e[3], source_reference=e[4],
                                          invoice_id=invoice_id, result=result, message=(message or None) and message[:500]))
    return result


def apply(db, e, action, terms, accounts, rule_acc):
    oid, entity, module, code, ref, day, cur, amount, party, text = e
    amount = Decimal(amount).quantize(Decimal("0.01"))
    verb, _, suffix = action.partition(":")
    desc = (text or "%s %s %s" % (module, code, ref))[:255]
    if verb == "INVOICE":
        if party is None:
            return record(db, e, None, "SKIPPED", "The event names no customer (party)")
        ex = db.one("SELECT id, invoice_number FROM financial_ar.ar_invoice WHERE entity_id = %s AND source_module = %s AND source_reference = %s",
                    (entity, module, ref))
        if ex:
            return record(db, e, ex[0], "SKIPPED", "Already invoiced as " + ex[1])
        dr, cr = rule_acc[(module, code)]
        if accounts[dr][1] != "ASSET":
            return record(db, e, None, "SKIPPED", "The rule debits a non-receivable account")
        from datetime import timedelta
        number = db.next_doc("ARI", day, entity)
        iid = db.ins("financial_ar.ar_invoice", dict(entity_id=entity, customer_party_id=party, invoice_number=number, invoice_date=day,
                                                     due_date=day + timedelta(days=terms), currency=cur, gross_amount=Decimal("0.00"),
                                                     source_module=module, source_reference=ref, receivable_account_id=dr,
                                                     accounted_by_source=True, status="DRAFT"))
        db.ins("financial_ar.ar_invoice_line", dict(invoice_id=iid, line_no=1, revenue_account_id=cr, description=desc, amount=amount,
                                                    tax_amount=Decimal("0.00")))
        db.upd("financial_ar.ar_invoice", iid, dict(gross_amount=amount, status="POSTED"))
        return record(db, e, iid, "INVOICED")
    base = db.one("SELECT id FROM financial_ar.ar_invoice WHERE entity_id = %s AND source_module = %s AND source_reference = %s",
                  (entity, module, ref[:-len(suffix)])) if suffix and ref.endswith(suffix) else None
    if base is None:
        waiting = db.one("SELECT COUNT(*) FROM integration.accounting_event_outbox o WHERE o.entity_id = %s AND o.source_module = %s "
                         "AND o.source_reference = %s AND NOT EXISTS (SELECT 1 FROM financial_ar.ar_import a WHERE a.outbox_event_id = o.id)",
                         (entity, module, ref[:-len(suffix)] if ref.endswith(suffix) else ref))
        if waiting:
            return None
        return record(db, e, None, "SKIPPED", "No AR invoice for " + ref)
    gross, status = db.one("SELECT gross_amount, status FROM financial_ar.ar_invoice WHERE id = %s FOR UPDATE", (base,))
    if verb == "ADD":
        dr, cr = rule_acc[(module, code)]
        tax = accounts[cr][1] == "LIABILITY"
        line_no = db.one("SELECT COALESCE(MAX(line_no), 0) + 1 FROM financial_ar.ar_invoice_line WHERE invoice_id = %s", (base,))
        db.ins("financial_ar.ar_invoice_line", dict(invoice_id=base, line_no=line_no, revenue_account_id=cr, description=desc,
                                                    amount=Decimal("0.00") if tax else amount, tax_amount=amount if tax else Decimal("0.00")))
        db.upd("financial_ar.ar_invoice", base, dict(gross_amount=Decimal(gross) + amount))
        refresh(db, base)
        return record(db, e, base, "ADDED")
    committed = Decimal(db.one("SELECT COALESCE(SUM(amount), 0) FROM financial_ar.ar_receipt WHERE invoice_id = %s AND status <> 'REVERSED'", (base,)))
    open_ = Decimal(gross) - committed
    if status not in ("POSTED", "PART_PAID") or amount > open_:
        return record(db, e, base, "SKIPPED", "%s %s is more than the open %s - refund or allocate by hand"
                      % ("Credit" if verb == "CREDIT" else "Settlement", amount, open_))
    db.ins("financial_ar.ar_receipt", dict(invoice_id=base, receipt_reference=("CRN-" if verb == "CREDIT" else "SRC-") + str(oid),
                                           received_on=day, amount=amount, status="CLEARED", accounted_by_source=True))
    refresh(db, base)
    return record(db, e, base, "CREDITED" if verb == "CREDIT" else "SETTLED")


def refresh(db, iid):
    """ReceiptService.refreshStatus: POSTED / PART_PAID / PAID from the cleared total."""
    gross, status = db.one("SELECT gross_amount, status FROM financial_ar.ar_invoice WHERE id = %s", (iid,))
    cleared = Decimal(db.one("SELECT COALESCE(SUM(amount), 0) FROM financial_ar.ar_receipt WHERE invoice_id = %s AND status = 'CLEARED'", (iid,)))
    target = "POSTED" if cleared == 0 else ("PAID" if cleared >= Decimal(gross) else "PART_PAID")
    if target != status:
        db.upd("financial_ar.ar_invoice", iid, dict(status=target))
