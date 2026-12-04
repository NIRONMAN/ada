#!/usr/bin/env python3
"""Dispatch a saved Ada call when Hermes cron runs this script."""

import json
from pathlib import Path
import subprocess
import sys


def main():
    payload = Path.cwd() / "call.json"
    try:
        call = json.loads(payload.read_text(encoding="utf-8"))
    except FileNotFoundError:
        return 0

    sender = Path.home() / ".config" / "ada-push" / "ada-notify.py"
    command = [sys.executable, "-X", "utf8", str(sender), "--priority", "call",
               "--message-stdin", "--installation", call["installation"]]
    delivery_id = call["delivery_id"]
    if delivery_id:
        command += ["--job-id", delivery_id]
    result = subprocess.run(command, input=call["message"], encoding="utf-8", timeout=25, check=False)
    if result.returncode == 0 and delivery_id:
        payload.unlink(missing_ok=True)
    return result.returncode


if __name__ == "__main__":
    sys.exit(main())
