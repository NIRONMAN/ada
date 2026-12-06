#!/usr/bin/env python3
"""Run Ada's recurring goal recap check from the private Ada configuration directory."""

import sys
from pathlib import Path

sys.path.insert(0, str(Path.home() / ".config" / "ada-push"))
from goals import send_recaps

if __name__ == "__main__":
    send_recaps()
