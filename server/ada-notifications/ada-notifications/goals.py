"""Private coaching snapshots and scheduled recaps for the enrolled Ada phone."""

from datetime import datetime, timedelta, timezone
from pathlib import Path
import json
import sqlite3
import subprocess
from uuid import UUID, uuid4
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

if __package__:
    from .registration import config_dir, database
else:
    from registration import config_dir, database

RETENTION_SECONDS = 14 * 86400


def _prepare(db, now):
    db.execute("PRAGMA secure_delete = ON")
    db.execute("BEGIN IMMEDIATE")
    db.execute("""CREATE TABLE IF NOT EXISTS goal_session (
        installation TEXT PRIMARY KEY, generation INTEGER, session TEXT, active INTEGER,
        zone TEXT, updated INTEGER
    )""")
    db.execute("""CREATE TABLE IF NOT EXISTS goal_day (
        installation TEXT, day TEXT, minutes INTEGER, applications INTEGER,
        screen_limit INTEGER, application_target INTEGER, updated INTEGER,
        PRIMARY KEY (installation, day)
    )""")
    db.execute("""CREATE TABLE IF NOT EXISTS goal_delivery (
        installation TEXT, day TEXT, kind TEXT, id TEXT, expires INTEGER, sent INTEGER, attempted INTEGER,
        PRIMARY KEY (installation, day, kind)
    )""")
    db.execute("CREATE TABLE IF NOT EXISTS goal_schedule (slot INTEGER PRIMARY KEY CHECK (slot = 1), confirmed INTEGER)")
    db.execute("DELETE FROM goal_day WHERE updated <= ?", (now - RETENTION_SECONDS,))
    db.execute("DELETE FROM goal_delivery WHERE expires <= ?", (now - 2 * 86400,))


def _uuid(value):
    return isinstance(value, str) and str(UUID(value)) == value


def _number(value, low, high):
    return type(value) is int and low <= value <= high


def update_goals(params):
    now = datetime.now(timezone.utc)
    stamp = int(now.timestamp())
    installation, session = params.get("installation"), params.get("session")
    operation, generation = params.get("operation"), params.get("generation")
    try:
        if not _uuid(installation) or not _uuid(session) or not _number(generation, 1, 2**63 - 1):
            return {"status": "invalid"}
    except ValueError:
        return {"status": "invalid"}
    if operation not in ("share", "pause", "delete"):
        return {"status": "invalid"}
    zone = None
    if operation == "share":
        zone = params.get("zone")
        minutes = params.get("usage_minutes")
        applications = params.get("applications")
        limit, target = params.get("limit"), params.get("target")
        try:
            local = now.astimezone(ZoneInfo(zone))
        except (TypeError, ValueError, ZoneInfoNotFoundError):
            return {"status": "invalid"}
        day = local.date().isoformat()
        if not (minutes is None or _number(minutes, 0, 1560)) or not _number(applications, 0, 1000):
            return {"status": "invalid"}
        if not _number(limit, 1, 720) or not _number(target, 1, 20):
            return {"status": "invalid"}
        if params.get("date") != day:
            return {"status": "retry"}
    with database() as db:
        _prepare(db, stamp)
        previous = db.execute("SELECT generation, session, active FROM goal_session WHERE installation = ?",
                              (installation,)).fetchone()
        if previous and (generation < previous[0] or
                         generation == previous[0] and (session != previous[1] or bool(previous[2]) != (operation == "share"))):
            return {"status": "stale"}
        if operation == "share":
            registered = db.execute("SELECT 1 FROM registration WHERE installation = ? AND token != ''",
                                    (installation,)).fetchone()
            if not registered:
                return {"status": "not_registered"}
        db.execute("INSERT OR REPLACE INTO goal_session VALUES (?, ?, ?, ?, ?, ?)",
                   (installation, generation, session, operation == "share", zone, stamp))
        if operation == "delete":
            db.execute("DELETE FROM goal_day WHERE installation = ?", (installation,))
            db.execute("DELETE FROM goal_delivery WHERE installation = ?", (installation,))
            return {"status": "deleted"}
        if operation == "pause":
            return {"status": "paused"}
        db.execute("INSERT OR REPLACE INTO goal_day VALUES (?, ?, ?, ?, ?, ?, ?)",
                   (installation, day, minutes, applications, limit, target, stamp))

    scheduled = ensure_schedule(stamp)
    if params.get("threshold") is True and minutes is not None and minutes >= limit and 8 <= local.hour < 22:
        try:
            if not _deliver(installation, session, day, "threshold",
                            f"You’ve reached your {limit}-minute screen-time goal. Ready to take a break?", stamp):
                return {"status": "retry"}
        except (OSError, subprocess.SubprocessError):
            return {"status": "retry"}
    return {"status": "shared" if scheduled else "schedule_unavailable"}


def ensure_schedule(stamp):
    try:
        from cron.scheduler import CronSchedulerRegistrationError, create_job_with_scheduler_registration
        from hermes_constants import get_hermes_home

        script = Path(get_hermes_home()) / "scripts" / "ada-goal-recaps.py"
        if not script.is_file():
            return False
        with database() as db:
            _prepare(db, stamp)
            scheduled = db.execute("SELECT confirmed FROM goal_schedule").fetchone()
            if scheduled:
                return bool(scheduled[0])
            config = config_dir()
            try:
                create_job_with_scheduler_registration(
                    name="Ada goal recaps", prompt=None, schedule="*/15 * * * *", deliver="local",
                    no_agent=True, script=script.name, workdir=str(config),
                    interpreter=str(config / "venv/bin/python"),
                )
            except CronSchedulerRegistrationError:
                # Hermes saved a durable job. Avoid making another while its trigger is repaired.
                db.execute("INSERT INTO goal_schedule VALUES (1, 0)")
                return False
            db.execute("INSERT INTO goal_schedule VALUES (1, 1)")
        return True
    except (ImportError, OSError, ValueError, sqlite3.Error):
        return False


def _deliver(installation, session, day, kind, body, stamp):
    with database() as db:
        _prepare(db, stamp)
        current = db.execute("""SELECT 1 FROM goal_session JOIN registration USING (installation)
            WHERE installation = ? AND session = ? AND active AND token != ''""",
                             (installation, session)).fetchone()
        if not current:
            return True
        key = (installation, day, kind)
        delivery = db.execute("SELECT id, expires, sent, attempted FROM goal_delivery WHERE installation = ? AND day = ? AND kind = ?",
                              key).fetchone()
        if delivery and (delivery[2] or delivery[1] <= stamp):
            return True
        if delivery and delivery[3] > stamp - 30:
            return True
        identifier, expires = delivery[:2] if delivery else (str(uuid4()), stamp + 15 * 60)
        db.execute("INSERT OR REPLACE INTO goal_delivery VALUES (?, ?, ?, ?, ?, 0, ?)",
                   (*key, identifier, expires, stamp))

    config = config_dir()
    command = [str(config / "venv/bin/python"), str(config / "ada-notify.py"), "--installation", installation,
               "--coaching", "--message-stdin", "--job-id", identifier, "--session", session,
               "--expires", str(expires), "--kind", kind]
    result = subprocess.run(command, input=body, encoding="utf-8", capture_output=True, timeout=15, check=False)
    if result.returncode == 0:
        with database() as db:
            db.execute("UPDATE goal_delivery SET sent = 1 WHERE id = ?", (identifier,))
    return result.returncode == 0


def _rows(db, installation, start, end):
    return db.execute("""SELECT day, minutes, applications, screen_limit, application_target
        FROM goal_day WHERE installation = ? AND day BETWEEN ? AND ? ORDER BY day""",
                      (installation, start.isoformat(), end.isoformat())).fetchall()


def _recap(rows):
    minutes = [row[1] for row in rows if row[1] is not None]
    usage = f"{sum(minutes)} selected-app minutes across {len(minutes)} measured day(s)." if minutes else "Screen time unavailable."
    count = sum(row[2] for row in rows)
    check_ins = "1 application logged." if count == 1 else f"{count} applications logged."
    return f"{usage} {check_ins}"


def send_recaps(now=None):
    now = now or datetime.now(timezone.utc)
    stamp = int(now.timestamp())
    with database() as db:
        _prepare(db, stamp)
        db.execute("UPDATE goal_schedule SET confirmed = 1 WHERE slot = 1")
        phone = db.execute("""SELECT installation, session, zone FROM goal_session JOIN registration USING (installation)
            WHERE active AND token != '' AND updated > ?""", (stamp - 36 * 3600,)).fetchone()
        if not phone:
            return
        installation, session, zone = phone
        local = now.astimezone(ZoneInfo(zone))
        if local.hour not in (17, 20, 21):
            return
        today = local.date()
        # Sunday's weekly recap replaces the daily notification.
        weekly = today.weekday() == 6 and local.hour != 17
        rows = _rows(db, installation, today - timedelta(days=6 if weekly else 0), today)
    if not rows:
        return
    if local.hour == 17:
        logged, target = rows[0][2], rows[0][4]
        if logged < target:
            _deliver(installation, session, today.isoformat(), "reminder",
                     f"You’ve logged {logged} of {target} job applications today. Have time for your next step?", stamp)
    else:
        body = ("Weekly goal recap. " if weekly else "Today’s goal recap. ") + _recap(rows)
        _deliver(installation, session, today.isoformat(), "weekly" if weekly else "daily", body, stamp)


def read_recap(args):
    days = args.get("days", 7)
    if days not in (1, 7) or type(days) is not int:
        return json.dumps({"status": "invalid"})
    now = datetime.now(timezone.utc)
    with database() as db:
        _prepare(db, int(now.timestamp()))
        phone = db.execute("""SELECT installation, zone FROM goal_session JOIN registration USING (installation)
            WHERE active AND token != '' AND updated > ?""", (int(now.timestamp()) - 36 * 3600,)).fetchone()
        if not phone:
            return json.dumps({"status": "no_shared_goals"})
        today = now.astimezone(ZoneInfo(phone[1])).date()
        rows = _rows(db, phone[0], today - timedelta(days=days - 1), today)
    return json.dumps({"status": "available", "recap": _recap(rows)} if rows else {"status": "no_shared_goals"})
