"""Exercise the Hermes tools and sender with disposable registration and Firebase fixtures."""

import importlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
from datetime import datetime, timedelta, timezone
from types import ModuleType
import unittest
from unittest.mock import patch
from uuid import uuid4
from zoneinfo import ZoneInfo

plugin = importlib.import_module("ada-notifications")
registration = importlib.import_module("ada-notifications.registration")
goals = importlib.import_module("ada-notifications.goals")

FIREBASE_FIXTURE = """
from pathlib import Path
from types import SimpleNamespace
import json
import time

class Params:
    def __init__(self, **params):
        self.__dict__.update(params)

def send(message, dry_run=False):
    Path('sent.json').write_text(json.dumps({
        'data': message.data, 'token': message.token, 'when': time.monotonic()
    }))

credentials = SimpleNamespace(Certificate=lambda path: object())
exceptions = SimpleNamespace(FirebaseError=type('FirebaseError', (Exception,), {}))
messaging = SimpleNamespace(
    AndroidConfig=Params, Message=Params, send=send,
    UnregisteredError=type('UnregisteredError', (Exception,), {}),
)
def initialize_app(credential):
    pass
"""


class GatewayContext:
    def __init__(self):
        self.tools = {}
        self.events = []
        self.rpcs = {}

    def register_tool(self, **tool):
        self.tools[tool["name"]] = tool["handler"]

    def register_rpc(self, name, handler):
        self.rpcs[name] = handler

    def emit_to_session(self, *event):
        self.events.append(event)
        return True


class CallTests(unittest.TestCase):
    def setUp(self):
        home = tempfile.TemporaryDirectory()
        self.addCleanup(home.cleanup)
        env = patch.dict(os.environ, {"HOME": home.name})
        env.start()
        self.addCleanup(env.stop)
        self.config = registration.config_dir()
        self.config.mkdir(parents=True)
        (self.config / "venv/bin").mkdir(parents=True)
        (self.config / "venv/bin/python").symlink_to(sys.executable)
        (self.config / "service-account.json").write_text("{}")
        shutil.copyfile(Path(__file__).with_name("ada-notify.py"), self.config / "ada-notify.py")
        shutil.copyfile(Path(registration.__file__), self.config / "registration.py")
        (self.config / "firebase_admin.py").write_text(
            FIREBASE_FIXTURE.replace("Path('sent.json')", f"Path({str(self.config / 'sent.json')!r})")
        )
        self.sent = self.config / "sent.json"
        self.profile = Path(home.name) / ".hermes"
        (self.profile / "scripts").mkdir(parents=True)
        shutil.copyfile(Path(__file__).with_name("ada-scheduled-call.py"), self.profile / "scripts/ada-scheduled-call.py")
        shutil.copyfile(Path(__file__).with_name("ada-goal-recaps.py"), self.profile / "scripts/ada-goal-recaps.py")
        shutil.copyfile(Path(goals.__file__), self.config / "goals.py")
        self.job = None
        cron = ModuleType("cron")
        jobs = ModuleType("cron.jobs")
        scheduler = ModuleType("cron.scheduler")
        constants = ModuleType("hermes_constants")
        constants.get_hermes_home = lambda: self.profile
        jobs.parse_schedule = lambda schedule: {"kind": "cron" if schedule.startswith("every ") else "once"}
        scheduler.CronSchedulerRegistrationError = RuntimeError
        scheduler.create_job_with_scheduler_registration = self.save_job
        modules = patch.dict(sys.modules, {"cron": cron, "cron.jobs": jobs, "cron.scheduler": scheduler,
                                          "hermes_constants": constants})
        modules.start()
        self.addCleanup(modules.stop)
        self.gateway = GatewayContext()
        plugin.register(self.gateway)

    def test_disable_blocks_legacy_recipient_without_affecting_another_enrollment(self):
        (self.config / "registration-token").write_text("legacy-fixture")
        self.assertEqual(registration.recipient(), "legacy-fixture")

        installation = str(uuid4())
        disable = {"operation": "disable", "installation": installation}
        self.assertEqual(registration.update(disable)["status"], "disabled")
        self.assertIsNone(registration.recipient())
        self.assertEqual(registration.update(disable)["status"], "disabled")
        self.assertEqual(registration.update(dict(disable, operation="refresh", token="old"))["status"],
                         "not_registered")

        active = self.enroll()
        registration.update(disable)
        self.assertEqual(registration.recipient(active), "fixture-phone")
        self.assertEqual(registration.recipient(), "fixture-phone")

    def enroll(self, token="fixture-phone"):
        installation = str(uuid4())
        registration.update({"operation": "enable", "installation": installation, "token": token})
        return installation

    def call(self, **args):
        return json.loads(self.gateway.tools["send_ada_call"](args, session_id="test-session"))

    def save_job(self, **arguments):
        self.job = {"id": "fixture-job", "next_run_at": "fixture-time", **arguments}
        return self.job

    def dispatch(self):
        return subprocess.run([self.job["interpreter"], self.profile / "scripts" / self.job["script"]],
                              cwd=self.job["workdir"], capture_output=True, text=True, timeout=5)

    def test_missing_registration_opens_enrollment_instead_of_scheduling(self):
        self.assertEqual(self.call(delay_seconds=30)["status"], "enable_notifications")
        [(session, event, details)] = self.gateway.events
        self.assertEqual((session, event), ("test-session", "enable_requested"))
        self.assertIn("request_id", details)
        self.assertFalse(self.sent.exists())

    def test_relative_call_becomes_a_native_one_shot_and_dispatches_once(self):
        self.enroll()
        started = datetime.now(timezone.utc)
        status = self.call(delay_seconds=30, message="Your task list: review Ada and read the café notes.")
        self.assertEqual(status["status"], "scheduled")
        self.assertEqual(status["job_id"], "fixture-job")
        due = datetime.fromisoformat(self.job["schedule"])
        self.assertGreaterEqual(due, started + timedelta(seconds=30))
        self.assertTrue(self.job["no_agent"])
        self.assertFalse(self.sent.exists())
        payload = Path(self.job["workdir"]) / "call.json"
        self.assertEqual(payload.stat().st_mode & 0o777, 0o600)
        self.assertEqual(self.dispatch().returncode, 0)
        delivery = json.loads(self.sent.read_text())
        self.assertEqual(delivery["data"]["priority"], "call")
        self.assertEqual(delivery["data"]["body"], "Your task list: review Ada and read the café notes.")
        self.assertEqual(delivery["token"], "fixture-phone")
        self.sent.unlink()
        self.assertFalse(payload.exists())
        self.assertEqual(self.dispatch().returncode, 0)
        self.assertFalse(self.sent.exists())

    def test_recurring_schedule_is_preserved_and_dispatches_new_alerts(self):
        self.enroll()
        self.assertEqual(self.call(schedule="every monday 9am")["status"], "scheduled")
        self.assertEqual(self.job["schedule"], "every monday 9am")
        self.assertEqual(self.dispatch().returncode, 0)
        first = json.loads(self.sent.read_text())["data"]["id"]
        self.assertEqual(self.dispatch().returncode, 0)
        self.assertNotEqual(json.loads(self.sent.read_text())["data"]["id"], first)

    def test_replacing_the_phone_does_not_redirect_a_scheduled_call(self):
        self.enroll()
        self.assertEqual(self.call(delay_seconds=1)["status"], "scheduled")
        self.enroll("other-phone")
        result = self.dispatch()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Enable notifications in Ada first", result.stderr)
        self.assertFalse(self.sent.exists())

    def test_immediate_call_reports_only_firebase_acceptance(self):
        self.enroll()
        self.assertEqual(self.call()["status"], "accepted")
        self.assertEqual(json.loads(self.sent.read_text())["data"]["priority"], "call")

    def test_invalid_delay_or_message_never_schedules(self):
        self.enroll()
        self.assertEqual(self.call(delay_seconds=True)["status"], "invalid_delay")
        self.assertEqual(self.call(delay_seconds=-1)["status"], "invalid_delay")
        self.assertEqual(self.call(delay_seconds=30, schedule="in 1h")["status"], "invalid_schedule")
        self.assertEqual(self.call(message="x" * 501)["status"], "invalid_message")
        self.assertIsNone(self.job)


    def goal_summary(self, installation):
        now = datetime.now(timezone.utc)
        zone = f"Etc/GMT{now.hour - 12:+d}" if now.hour != 12 else "UTC"
        return {"operation": "share", "installation": installation, "session": str(uuid4()), "generation": 1,
                "zone": zone, "date": now.astimezone(ZoneInfo(zone)).date().isoformat(),
                "usage_minutes": 61, "applications": 1, "limit": 60, "target": 2, "threshold": True}

    def test_coaching_reuses_enrollment_and_deduplicates_threshold(self):
        installation = self.enroll()
        params = self.goal_summary(installation)
        update = self.gateway.rpcs["goals"]
        self.assertEqual(update(params)["status"], "shared")
        delivery = json.loads(self.sent.read_text())
        self.assertEqual(delivery["token"], "fixture-phone")
        self.assertEqual(delivery["data"]["type"], "ada_coaching")
        self.assertEqual(delivery["data"]["kind"], "threshold")
        self.assertEqual(delivery["data"]["session"], params["session"])
        self.assertLessEqual(int(delivery["data"]["expires"]) - int(datetime.now(timezone.utc).timestamp()), 900)
        self.assertTrue(self.job["no_agent"])
        self.assertEqual(self.job["script"], "ada-goal-recaps.py")
        self.sent.unlink()
        self.assertEqual(update(params)["status"], "shared")
        self.assertFalse(self.sent.exists())
        recap = json.loads(self.gateway.tools["read_ada_goal_recap"]({"days": 1}))
        self.assertIn("1 application logged", recap["recap"])

    def test_pause_delete_and_stale_replay(self):
        installation = self.enroll()
        params = dict(self.goal_summary(installation), threshold=False)
        update = self.gateway.rpcs["goals"]
        self.assertEqual(update(params)["status"], "shared")
        self.assertEqual(update(dict(params, operation="pause", generation=2, session=str(uuid4())))["status"], "paused")
        self.assertEqual(json.loads(goals.read_recap({}))["status"], "no_shared_goals")
        self.assertEqual(update(params)["status"], "stale")
        self.assertFalse(self.sent.exists())
        self.assertEqual(update(dict(params, operation="delete", generation=3, session=str(uuid4())))["status"], "deleted")
        with registration.database() as db:
            self.assertEqual(db.execute("SELECT COUNT(*) FROM goal_day").fetchone()[0], 0)
            self.assertEqual(db.execute("SELECT COUNT(*) FROM goal_delivery").fetchone()[0], 0)
        self.assertEqual(update(params)["status"], "stale")

    def test_recap_weekly_window_and_stale_enrollment(self):
        installation = self.enroll()
        now = datetime(2026, 12, 6, 20, 15, tzinfo=timezone.utc)
        params = dict(self.goal_summary(installation), zone="UTC", date="2026-12-06", threshold=False)
        with patch.object(goals, "datetime") as clock:
            clock.now.return_value = now
            self.assertEqual(goals.update_goals(params)["status"], "shared")
        with patch.object(goals, "_deliver") as send:
            goals.send_recaps(now - timedelta(hours=1))
            send.assert_not_called()
            goals.send_recaps(now - timedelta(hours=3))
            self.assertEqual(send.call_args.args[3], "reminder")
            send.reset_mock()
            goals.send_recaps(now)
            args = send.call_args.args
            self.assertEqual((args[0], args[1], args[3]), (installation, params["session"], "weekly"))
            self.assertIn("61 selected-app minutes", args[4])
            send.reset_mock()
            self.enroll("new-phone")
            goals.send_recaps(now)
            send.assert_not_called()

    def test_expired_threshold_does_not_get_a_new_delivery_window(self):
        installation = self.enroll()
        params = self.goal_summary(installation)
        self.assertEqual(goals.update_goals(dict(params, threshold=False))["status"], "shared")
        stamp = int(datetime.now(timezone.utc).timestamp())
        with registration.database() as db:
            db.execute("INSERT INTO goal_delivery VALUES (?, ?, ?, ?, ?, 0, ?)",
                       (installation, params["date"], "threshold", str(uuid4()), stamp - 1, stamp - 901))
        self.assertEqual(goals.update_goals(params)["status"], "shared")
        self.assertFalse(self.sent.exists())

    def test_unregistered_phone_cannot_share(self):
        result = goals.update_goals(self.goal_summary(str(uuid4())))
        self.assertEqual(result["status"], "not_registered")
        self.assertFalse(self.sent.exists())
        self.assertIsNone(self.job)


if __name__ == "__main__":
    unittest.main()
