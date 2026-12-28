"""Generate warm ambient pad + soft tactile tap clicks synced to REAL Redmi 4X events."""
import json
import math
import struct
import sys
import wave

events_path = sys.argv[1] if len(sys.argv) > 1 else "demo-mvp/out/redmi_events.json"
intro_dur = float(sys.argv[2]) if len(sys.argv) > 2 else 2.6
clip_dur = float(sys.argv[3]) if len(sys.argv) > 3 else 24.0
outro_dur = float(sys.argv[4]) if len(sys.argv) > 4 else 3.0

SR = 44100
DURATION = intro_dur + clip_dur + outro_dur
N = int(SR * DURATION)

buf_l = [0.0] * N
buf_r = [0.0] * N

def add_pad_chord(start_s, end_s, freqs, amp=0.18, fade=1.35):
    i0 = max(0, int(start_s * SR))
    i1 = min(N, int(end_s * SR))
    if i1 <= i0:
        return
    for i in range(i0, i1):
        t = (i - i0) / SR
        rem = (i1 - i) / SR
        ein = min(1.0, t / fade)
        eout = min(1.0, rem / fade)
        env = (ein * ein * (3 - 2 * ein)) * (eout * eout * (3 - 2 * eout))
        sl = sr = 0.0
        for idx, f in enumerate(freqs):
            det = 0.14 if idx % 2 == 0 else -0.14
            v = math.sin(2 * math.pi * f * t) * 0.68 + math.sin(2 * math.pi * (f + det) * t) * 0.25 + math.sin(2 * math.pi * f * 2 * t) * 0.07
            pan = 0.35 + 0.3 * ((idx % 3) / 2.0)
            sl += v * (1.0 - pan * 0.42)
            sr += v * (0.58 + pan * 0.42)
        g = amp * env / len(freqs)
        buf_l[i] += sl * g
        buf_r[i] += sr * g

def add_soft_tap(start_s, amp=0.085):
    """Tactile soft wooden/glass UI tap click."""
    i0 = max(0, int(start_s * SR))
    dur = int(0.055 * SR)
    i1 = min(N, i0 + dur)
    for i in range(i0, i1):
        t = (i - i0) / SR
        f = 820.0 * math.exp(-t * 32.0) + 260.0
        env = math.sin(min(1.0, t / 0.004) * math.pi / 2) * math.exp(-t / 0.014)
        s = math.sin(2 * math.pi * f * t) * amp * env
        buf_l[i] += s * 0.96
        buf_r[i] += s * 1.0

def add_chime(start_s, freq, amp=0.045, decay=1.4):
    i0 = max(0, int(start_s * SR))
    i1 = min(N, i0 + int(decay * 2.1 * SR))
    for i in range(i0, i1):
        t = (i - i0) / SR
        env = min(1.0, t / 0.015) * math.exp(-t / (decay * 0.42))
        s = (math.sin(2 * math.pi * freq * t) * 0.78 + math.sin(2 * math.pi * freq * 2 * t) * 0.22 * math.exp(-t * 3.0)) * amp * env
        buf_l[i] += s * 0.94
        buf_r[i] += s

# Evolving gentle chords across total duration
palette = [
    [174.61, 220.00, 261.63, 329.63],  # Fmaj7
    [146.83, 174.61, 220.00, 261.63],  # Dm7
    [116.54, 174.61, 220.00, 293.66],  # Bbmaj7
    [130.81, 174.61, 196.00, 261.63],  # Csus4
]
step = DURATION / 6.0
for idx in range(6):
    add_pad_chord(idx * step - 0.6, (idx + 1) * step + 0.8, palette[idx % len(palette)], amp=0.20, fade=1.4)

# Intro & outro chimes
add_chime(0.25, 523.25, 0.046, 1.6)
add_chime(0.65, 659.25, 0.032, 1.5)
add_chime(intro_dur + clip_dur - 0.1, 523.25, 0.048, 2.0)
add_chime(intro_dur + clip_dur + 0.2, 659.25, 0.038, 2.0)
add_chime(intro_dur + clip_dur + 0.45, 783.99, 0.034, 2.0)

# Sync tactile tap clicks to every real user tap inside the live clip window!
events = json.load(open(events_path))
for ev in events:
    if ev.get("label") != "end" and ev["t"] < 19.25:
        add_soft_tap(intro_dur + ev["t"], amp=0.11)
add_chime(intro_dur + 19.4, 587.33, 0.036, 1.3)

out = bytearray()
fi, fo = int(0.6 * SR), int(1.6 * SR)
for i in range(N):
    g = 1.0
    if i < fi: g = i / fi
    elif i > N - fo: g = (N - i) / fo
    l = math.tanh(buf_l[i] * g * 1.15) * 0.85
    r = math.tanh(buf_r[i] * g * 1.15) * 0.85
    out.extend(struct.pack("<hh", int(l * 32767), int(r * 32767)))

with wave.open("demo-mvp/out/audio_v2.wav", "wb") as wf:
    wf.setnchannels(2)
    wf.setsampwidth(2)
    wf.setframerate(SR)
    wf.writeframes(bytes(out))

print(f"Wrote demo-mvp/out/audio_v2.wav ({DURATION:.2f}s, {len(events)} events)")
