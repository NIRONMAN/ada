#!/usr/bin/env python3
"""Send a generic notification to the phone enrolled by the Edith operator."""

import argparse
import sqlite3
from pathlib import Path

import firebase_admin
from firebase_admin import credentials, exceptions, messaging

from registration import invalidate, recipient


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--validate-only", action="store_true",
                        help="Ask FCM to validate the message without delivering it")
    options = parser.parse_args()

    config = Path.home() / ".config" / "ada-push"
    try:
        token = recipient()
        if not token or any(character.isspace() for character in token):
            parser.exit(1, "Enable notifications in Ada first.\n")
        firebase_admin.initialize_app(credentials.Certificate(str(config / "service-account.json")))
        messaging.send(
            messaging.Message(
                token=token,
                notification=messaging.Notification(
                    title="Ada",
                    body="You have an update from Hermes Agent.",
                ),
                android=messaging.AndroidConfig(
                    notification=messaging.AndroidNotification(
                        channel_id="ada_updates",
                        visibility="private",
                    ),
                ),
            ),
            dry_run=options.validate_only,
        )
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

    print("Firebase validated the request." if options.validate_only else "Firebase accepted the notification request.")


if __name__ == "__main__":
    main()
