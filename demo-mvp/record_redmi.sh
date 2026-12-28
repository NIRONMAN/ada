#!/usr/bin/env bash
set -euo pipefail

SERIAL="${1:?Usage: $0 <adb-serial>}"
OUT_DIR="demo-mvp/out"
REMOTE_MP4="/sdcard/ada_walkthrough.mp4"
LOCAL_MP4="${OUT_DIR}/redmi_walkthrough.mp4"
EVENTS_JSON="${OUT_DIR}/redmi_events.json"

mkdir -p "$OUT_DIR"

# Wake & ensure unlocked
adb -s "$SERIAL" shell input keyevent KEYCODE_WAKEUP
adb -s "$SERIAL" shell wm dismiss-keyguard

# Clean status bar (Demo Mode: 9:41, full Wi-Fi/signal, 100% battery, zero notifications)
adb -s "$SERIAL" shell settings put global sysui_demo_allowed 1
adb -s "$SERIAL" shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null
adb -s "$SERIAL" shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0941 >/dev/null
adb -s "$SERIAL" shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 -e datatype false >/dev/null
adb -s "$SERIAL" shell am broadcast -a com.android.systemui.demo -e command network -e mobile show -e level 4 -e datatype false >/dev/null
adb -s "$SERIAL" shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null
adb -s "$SERIAL" shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false >/dev/null

cleanup() {
  adb -s "$SERIAL" shell am broadcast -a com.android.systemui.demo -e command exit >/dev/null 2>&1 || true
  adb -s "$SERIAL" shell rm -f "$REMOTE_MP4" /sdcard/ada_ui.xml >/dev/null 2>&1 || true
}
trap cleanup EXIT

# Bring Ada to foreground cleanly and open New chat on Hermes
adb -s "$SERIAL" shell am start -n dev.ada.mobile/.MainActivity >/dev/null
sleep 1.0
# Ensure Hermes tab selected cleanly (200, 218) then New chat (556, 114)
adb -s "$SERIAL" shell input tap 200 218
sleep 0.5
adb -s "$SERIAL" shell input tap 556 114
sleep 1.0

# Start screenrecord in background (720x1280 @ 8Mbps)
adb -s "$SERIAL" shell rm -f "$REMOTE_MP4"
adb -s "$SERIAL" shell screenrecord --bit-rate 8000000 --time-limit 45 "$REMOTE_MP4" &
REC_PID=$!

# Record start monotonic timestamp in Python for millisecond precision
START_TS=$(python3 -c 'import time; print(time.monotonic())')
echo "[]" > "$EVENTS_JSON"

log_event() {
  local label="$1"
  local x="$2"
  local y="$3"
  python3 - "$EVENTS_JSON" "$START_TS" "$label" "$x" "$y" <<'PY'
import json, sys, time
path, start, label, x, y = sys.argv[1], float(sys.argv[2]), sys.argv[3], int(sys.argv[4]), int(sys.argv[5])
t = round(time.monotonic() - start, 3)
data = json.load(open(path))
data.append({"t": t, "label": label, "x": x, "y": y})
json.dump(data, open(path, "w"), indent=2)
print(f"  [{t:6.3f}s] {label} ({x}, {y})")
PY
}

do_tap() {
  local label="$1"
  local x="$2"
  local y="$3"
  log_event "$label" "$x" "$y"
  adb -s "$SERIAL" shell input tap "$x" "$y"
}

echo "Recording live walkthrough on $SERIAL..."
sleep 1.8

# 1. Open Actions bottom sheet
do_tap "actions_open" 158 1205
sleep 2.5

# 2. Pick Timer -> fills editable draft
do_tap "actions_timer" 442 813
sleep 2.3

# 3. Tap Dictate message mic -> opens privacy dialog
do_tap "mic_open" 537 1205
sleep 2.6

# 4. Cancel dictation dialog
do_tap "mic_cancel" 308 815
sleep 1.2

# 5. Open top-right Persona switcher
do_tap "persona_open" 661 114
sleep 2.4

# 6. Dismiss Persona switcher by tapping neutral area
do_tap "persona_close" 360 620
sleep 1.0

# 7. Open left Navigation Drawer
do_tap "drawer_open" 61 114
sleep 2.4

# 8. Open Goals
do_tap "goals_open" 180 320
sleep 2.6

# 9. Open Drawer again
do_tap "drawer_open_2" 61 114
sleep 1.1

# 10. Open Settings (collapsed cards — never expand Connection URL!)
do_tap "settings_open" 190 1216
sleep 2.8

# 11. Return to chat
do_tap "settings_close" 660 114
sleep 1.8

# 12. Clear the timer draft? Leave clean home screen — stop recording cleanly
log_event "end" 360 640
adb -s "$SERIAL" shell pkill -INT screenrecord || true
wait "$REC_PID" 2>/dev/null || true
sleep 1.0

# Pull clip locally
adb -s "$SERIAL" pull "$REMOTE_MP4" "$LOCAL_MP4"
ls -lh "$LOCAL_MP4"
ffprobe -v error -show_entries format=duration -show_entries stream=width,height,r_frame_rate -of default=noprint_wrappers=1 "$LOCAL_MP4"
echo "Saved events to $EVENTS_JSON"
