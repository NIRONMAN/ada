"""Private, single-phone registration for Edith's operator profile."""

from contextlib import contextmanager
import os
import re
import sqlite3
from pathlib import Path
from uuid import UUID


def config_dir():
    return Path.home() / ".config" / "ada-push"


@contextmanager
def database():
    path = config_dir() / "registrations.db"
    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    os.close(os.open(path, os.O_CREAT | os.O_WRONLY, 0o600))
    connection = sqlite3.connect(path)
    try:
        with connection:
            connection.execute("""
                CREATE TABLE IF NOT EXISTS registration (
                    slot INTEGER PRIMARY KEY CHECK (slot = 1),
                    installation TEXT NOT NULL,
                    token TEXT
                )
            """)
            yield connection
    finally:
        connection.close()


def update(params):
    installation = params.get("installation")
    operation = params.get("operation")
    token = params.get("token")
    try:
        if not isinstance(installation, str) or str(UUID(installation)) != installation:
            return {"status": "invalid_registration"}
    except ValueError:
        return {"status": "invalid_registration"}
    if operation not in ("enable", "refresh", "disable"):
        return {"status": "invalid_registration"}
    if operation != "disable" and (
        not isinstance(token, str) or not re.fullmatch(r"[A-Za-z0-9_:-]{1,4096}", token)
    ):
        return {"status": "invalid_registration"}

    with database() as connection:
        if operation == "enable":
            connection.execute("""
                INSERT INTO registration VALUES (1, ?, ?)
                ON CONFLICT(slot) DO UPDATE SET installation = excluded.installation, token = excluded.token
            """, (installation, token))
            return {"status": "registered"}
        if operation == "disable":
            # A disabled row also suppresses the fallback to the legacy token file.
            connection.execute("""
                INSERT INTO registration VALUES (1, ?, NULL)
                ON CONFLICT(slot) DO UPDATE SET token = NULL
                WHERE registration.installation = excluded.installation
            """, (installation,))
            return {"status": "disabled"}
        changed = connection.execute("""
            UPDATE registration SET token = ?
            WHERE installation = ? AND token IS NOT NULL
        """, (token, installation)).rowcount
        return {"status": "registered" if changed else "not_registered"}


def registered_installation():
    with database() as connection:
        row = connection.execute("SELECT installation FROM registration WHERE slot = 1 AND token != ''").fetchone()
    return row[0] if row else None


def recipient(expected_installation=None):
    with database() as connection:
        row = connection.execute("SELECT installation, token FROM registration WHERE slot = 1").fetchone()
    if expected_installation is not None and (row is None or row[0] != expected_installation):
        return None
    if row is not None:
        return row[1] or None
    try:
        return (config_dir() / "registration-token").read_text().strip()
    except FileNotFoundError:
        return None


def invalidate(token):
    with database() as connection:
        # Keep the installation eligible to refresh after Firebase rotates the token.
        connection.execute("UPDATE registration SET token = '' WHERE token = ?", (token,))
