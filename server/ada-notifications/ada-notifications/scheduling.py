"""Store Ada calls as native Hermes cron script jobs."""

from datetime import datetime, timedelta, timezone
import json
import os
from pathlib import Path
from tempfile import mkdtemp
from uuid import uuid4


def schedule_call(config, installation, message, schedule, delay_seconds):
    from cron.jobs import parse_schedule
    from cron.scheduler import CronSchedulerRegistrationError, create_job_with_scheduler_registration
    from hermes_constants import get_hermes_home

    if schedule is None:
        schedule = (datetime.now(timezone.utc) + timedelta(seconds=delay_seconds)).isoformat()
    once = parse_schedule(schedule)["kind"] == "once"
    script = Path(get_hermes_home()) / "scripts" / "ada-scheduled-call.py"
    if not script.is_file():
        return {"status": "unavailable", "message": "Install the Ada cron script on this Hermes profile."}

    workdir = Path(mkdtemp(prefix="scheduled-call-", dir=config))
    payload = workdir / "call.json"
    try:
        with open(payload, "x", encoding="utf-8", opener=_private_file) as file:
            json.dump({"installation": installation, "message": message,
                       "delivery_id": str(uuid4()) if once else None}, file)
        job = create_job_with_scheduler_registration(
            name="Ada call", prompt=None, schedule=schedule, deliver="local", no_agent=True,
            script=script.name, workdir=str(workdir), interpreter=str(config / "venv/bin/python"),
        )
    except CronSchedulerRegistrationError as error:
        return {"status": "trigger_unconfirmed", "job_id": error.job["id"],
                "message": "Hermes saved the job but could not register its trigger. Check the job before retrying."}
    except Exception:
        payload.unlink(missing_ok=True)
        workdir.rmdir()
        raise
    return {"status": "scheduled", "job_id": job["id"], "next_run_at": job["next_run_at"],
            "message": "Hermes scheduled the Ada call. Delivery follows the scheduler's dispatch cadence."}


def _private_file(path, flags):
    return os.open(path, flags, 0o600)
