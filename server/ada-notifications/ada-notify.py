#!/usr/bin/env python3
"""Send an Ada alert to the enrolled Android phone."""

import argparse
import sqlite3
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path
from uuid import uuid4

import firebase_admin
from firebase_admin import credentials, exceptions, messaging

from registration import invalidate, recipient


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--validate-only", action="store_true",
                        help="Ask FCM to validate the message without delivering it")
    parser.add_argument("--priority", choices=("notification", "escalate", "call"), default="notification",
                        help="Send an update, call if unopened after ten minutes, or call immediately")
    parser.add_argument("--message-stdin", action="store_true",
                        help="Use a user-approved message from standard input")
    parser.add_argument("--installation", help=argparse.SUPPRESS)
    parser.add_argument("--job-id", help=argparse.SUPPRESS)
    parser.add_argument("--coaching", action="store_true", help=argparse.SUPPRESS)
    parser.add_argument("--session", help=argparse.SUPPRESS)
    parser.add_argument("--expires", type=int, help=argparse.SUPPRESS)
    parser.add_argument("--kind", choices=("threshold", "reminder", "daily", "weekly"), help=argparse.SUPPRESS)
    options = parser.parse_args()
    body = sys.stdin.read(501).strip() if options.message_stdin else "You have an update from Hermes Agent."
    if not body or len(body.encode("utf-16-le")) > 1000:
        parser.error("Enter a message between 1 and 500 characters.")

    config = Path.home() / ".config" / "ada-push"
    try:
        token = recipient(options.installation)
        if not token or any(character.isspace() for character in token):
            parser.exit(1, "Enable notifications in Ada first.\n")
        firebase_admin.initialize_app(credentials.Certificate(str(config / "service-account.json")))
        if options.coaching:
            remaining = (options.expires or 0) - int(datetime.now(timezone.utc).timestamp())
            if not (0 < remaining <= 900 and options.session and options.job_id and options.kind):
                parser.exit(1, "Coaching delivery has expired or is incomplete.\n")
            message = messaging.Message(
                token=token,
                data={"type": "ada_coaching", "id": options.job_id, "session": options.session,
                      "expires": str(options.expires), "kind": options.kind, "body": body},
                android=messaging.AndroidConfig(priority="high", ttl=timedelta(seconds=remaining)),
            )
        elif options.priority == "notification":
            message = messaging.Message(
                token=token,
                notification=messaging.Notification(title="Ada", body=body),
                android=messaging.AndroidConfig(
                    ttl=timedelta(hours=1),
                    notification=messaging.AndroidNotification(channel_id="ada_updates", visibility="private"),
                ),
            )
        else:
            message = messaging.Message(
                token=token,
                data={"type": "ada_alert", "id": options.job_id or str(uuid4()), "body": body, "priority": options.priority},
                android=messaging.AndroidConfig(priority="high", ttl=timedelta(minutes=5)),
            )
        messaging.send(message, dry_run=options.validate_only)
    except FileNotFoundError:
        parser.exit(1, "Ada push setup is incomplete. Edith needs a registration token and Firebase sender credential.\n")
    except messaging.UnregisteredError:
        if not options.validate_only:
            invalidate(token)
        parser.exit(1, "Firebase rejected this registration. Enable notifications again in Ada.\n")
    except exceptions.FirebaseError as error:
        parser.exit(1, f"Firebase rejected the request ({error.code}). Check the project, sender access and registration.\n")
    except (OSError, ValueError, sqlite3.Error):
        parser.exit(1, "Could not use the local Ada push configuration. Check file access and the credential format.\n")

    print("Firebase validated the request." if options.validate_only else "Firebase accepted the Ada alert request.")


if __name__ == "__main__":
    main()
