#!/usr/bin/env bash
set -euo pipefail
umask 077

source_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
config_dir="$HOME/.config/ada-push"
skill_dir="${HERMES_HOME:-$HOME/.hermes}/skills/productivity/ada-notifications"
install -d -m 700 "$config_dir"
python3 -m venv --without-pip "$config_dir/venv"
python3 -m pip --python "$config_dir/venv" --disable-pip-version-check install 'firebase-admin==7.1.0'
install -m 600 "$source_dir/ada-notify.py" "$config_dir/ada-notify.py"
install -m 600 "$source_dir/ada-notifications/"{registration.py,goals.py} "$config_dir/"
plugin_dir="${HERMES_HOME:-$HOME/.hermes}/plugins/ada-notifications"
scripts_dir="${HERMES_HOME:-$HOME/.hermes}/scripts"
install -d -m 700 "$plugin_dir" "$scripts_dir"
install -m 600 "$source_dir/ada-notifications/"{plugin.yaml,__init__.py,registration.py,scheduling.py,goals.py} "$plugin_dir/"
install -m 600 "$source_dir/"{ada-scheduled-call.py,ada-goal-recaps.py} "$scripts_dir/"
install -d "$HOME/.local/bin" "$skill_dir"
install -m 600 "$source_dir/SKILL.md" "$skill_dir/SKILL.md"
cat > "$HOME/.local/bin/ada-notify" <<'WRAPPER'
#!/bin/sh
exec "$HOME/.config/ada-push/venv/bin/python" "$HOME/.config/ada-push/ada-notify.py" "$@"
WRAPPER
chmod 700 "$HOME/.local/bin/ada-notify"
