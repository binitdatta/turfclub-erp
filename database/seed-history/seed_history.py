#!/usr/bin/env python3
"""Turf Club ERP - 12 months of seed history.

  python seed_history.py phase1            history in every module + PENDING accounting events
  python seed_history.py wait              wait until the services' outbox relays have posted everything and AR has imported
  python seed_history.py phase2            customer receipts (incl. bounced cheques), bank statement lines, bank fees
  python seed_history.py phase3            monthly bank reconciliations, month-end soft close
  python seed_history.py report            what is in the database now (counts, outbox, trial balance)
  python seed_history.py check             business-rule checks over the whole history
  python seed_history.py offline-relay     (no services running) post the outbox and run the AR import in-process

Connection: MYSQL_HOST / MYSQL_PORT / MYSQL_USER / MYSQL_PWD (defaults localhost / 3306 / root / localroot).
"""
import argparse
import os
import sys
from datetime import date

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from seedgen.db import Db  # noqa: E402


def log(msg):
    print(msg, flush=True)


def today_of(db, arg):
    if arg:
        return date.fromisoformat(arg)
    from datetime import datetime
    from seedgen.clock import VENUE_TZ
    return datetime.now(VENUE_TZ).date()


def main():
    p = argparse.ArgumentParser(description="Turf Club ERP seed history")
    p.add_argument("step", choices=["phase1", "wait", "phase2", "phase3", "report", "check", "offline-relay"])
    p.add_argument("--seed", type=int, default=20261114, help="random seed - the same seed on a fresh install gives the same history")
    p.add_argument("--today", help="install date (YYYY-MM-DD); default: today at the venue")
    p.add_argument("--scale", type=float, default=1.0, help="volume multiplier for horses and members (default 1.0)")
    p.add_argument("--storage-root", default=os.environ.get("TURFCLUB_STORAGE_ROOT", os.path.expanduser("~/turfclub-data/uploads")),
                   help="where horse documents are written (the horse-registry storage root)")
    p.add_argument("--timeout", type=int, default=3600, help="wait: give up after this many seconds")
    p.add_argument("--force", action="store_true", help="phase1: run even if the database does not look freshly installed")
    a = p.parse_args()
    db = Db()
    if a.step == "phase1":
        from seedgen import phase1, checks
        checks.require_fresh(db, a.force)
        w = phase1.run(db, today_of(db, a.today), seed=a.seed, scale=a.scale, storage_root=a.storage_root, log=log)
        checks.save_state(a.seed, w.win.today)
        log("")
        for k, v in sorted(w.stats.items()):
            log("  %-42s %s" % (k, v))
    elif a.step == "wait":
        from seedgen import checks
        checks.wait_drained(db, a.timeout, log)
    elif a.step == "phase2":
        from seedgen import phase2, checks
        seed, today = checks.load_state()
        phase2.run(db, today, seed, log)
    elif a.step == "phase3":
        from seedgen import phase3, checks
        seed, today = checks.load_state()
        phase3.run(db, today, seed, log)
    elif a.step == "report":
        from seedgen import checks
        checks.report(db, log)
    elif a.step == "check":
        from seedgen import validate
        sys.exit(1 if validate.run(db, log) else 0)
    elif a.step == "offline-relay":
        from seedgen import offline
        offline.run(db, log)


if __name__ == "__main__":
    main()
