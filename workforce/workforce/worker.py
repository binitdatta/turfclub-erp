"""The stand-alone 24/7 worker: python -m workforce.worker

Runs the scheduler (schedules, watches, escalation, sweeper) and the runs it starts, without the web app. Use it in
production with WORKFORCE_SCHEDULER=off in the web process - or leave both on: a MySQL named lock makes sure only one
of them schedules at a time, and the other takes over if it stops."""
from __future__ import annotations

import logging
import os
import signal
import threading
from pathlib import Path

from dotenv import load_dotenv


def main() -> None:
    load_dotenv(Path(__file__).resolve().parent.parent / ".env")
    logging.basicConfig(level=os.environ.get("LOG_LEVEL", "INFO"), format="%(asctime)s %(levelname)-5s [%(name)s] %(message)s")
    logging.getLogger("apscheduler").setLevel(logging.WARNING)
    from .config import Config
    from .db import Database
    from .employees import load_roster
    from .engine.runner import Engine
    from .engine.scheduler import WorkforceScheduler
    from .platform import Platform

    cfg = Config()
    engine = Engine(cfg, Database(cfg), Platform(cfg), load_roster())
    engine.setup()
    scheduler = WorkforceScheduler(engine)
    scheduler.start()
    stop = threading.Event()

    def on_signal(signum, frame):  # noqa: ARG001
        logging.getLogger(__name__).info("Stopping the workforce worker (signal %s)", signum)
        stop.set()

    signal.signal(signal.SIGINT, on_signal)
    signal.signal(signal.SIGTERM, on_signal)
    for j in scheduler.jobs():
        logging.getLogger(__name__).info("job %-12s next %s  %s", j["id"], j["next"], j["name"])
    while not stop.wait(5):
        pass
    scheduler.shutdown()
    engine.shutdown()


if __name__ == "__main__":
    main()
