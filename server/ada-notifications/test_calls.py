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

plugin = importlib.import_module("ada-notifications")
registration = importlib.import_module("ada-notifications.registration")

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

    def register_tool(self, **tool):
        self.tools[tool["name"]] = tool["handler"]

    def register_rpc(self, *_args):
        pass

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


if __name__ == "__main__":
    unittest.main()
