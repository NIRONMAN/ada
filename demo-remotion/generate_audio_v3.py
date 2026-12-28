"""Generate warm ambient soundtrack + frame-calibrated tactile tap clicks for Remotion v3."""
import math
import struct
import wave

SR = 44100
INTRO = 2.6
LIVE = 19.05
SETTINGS = 3.55
CLIP = LIVE + SETTINGS
OUTRO = 3.3
DURATION = INTRO + CLIP + OUTRO  # 28.50s
N = int(SR * DURATION)

buf_l = [0.0] * N
buf_r = [0.0] * N

def add_pad_chord(start_s, end_s, freqs, amp=0.19, fade=1.35):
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
            v = (
                math.sin(2 * math.pi * f * t) * 0.68
                + math.sin(2 * math.pi * (f + det) * t) * 0.25
                + math.sin(2 * math.pi * f * 2 * t) * 0.07
            )
            pan = 0.35 + 0.3 * ((idx % 3) / 2.0)
            sl += v * (1.0 - pan * 0.42)
            sr += v * (0.58 + pan * 0.42)
        g = amp * env / len(freqs)
        buf_l[i] += sl * g
        buf_r[i] += sr * g

def add_soft_tap(start_s, amp=0.115):
    i0 = max(0, int(start_s * SR))
    i1 = min(N, i0 + int(0.055 * SR))
    for i in range(i0, i1):
        t = (i - i0) / SR
        f = 840.0 * math.exp(-t * 34.0) + 250.0
        env = math.sin(min(1.0, t / 0.004) * math.pi / 2) * math.exp(-t / 0.014)
        s = math.sin(2 * math.pi * f * t) * amp * env
        buf_l[i] += s * 0.96
        buf_r[i] += s

def add_chime(start_s, freq, amp=0.044, decay=1.5):
    i0 = max(0, int(start_s * SR))
    i1 = min(N, i0 + int(decay * 2.1 * SR))
    for i in range(i0, i1):
        t = (i - i0) / SR
        env = min(1.0, t / 0.015) * math.exp(-t / (decay * 0.42))
        s = (
            math.sin(2 * math.pi * freq * t) * 0.78
            + math.sin(2 * math.pi * freq * 2 * t) * 0.22 * math.exp(-t * 3.0)
        ) * amp * env
        buf_l[i] += s * 0.94
        buf_r[i] += s

palette = [
    [174.61, 220.00, 261.63, 329.63],  # Fmaj7
    [146.83, 174.61, 220.00, 261.63],  # Dm7
    [116.54, 174.61, 220.00, 293.66],  # Bbmaj7
    [130.81, 174.61, 196.00, 261.63],  # Csus4
]
step = DURATION / 6.0
for idx in range(6):
    add_pad_chord(idx * step - 0.6, (idx + 1) * step + 0.8, palette[idx % len(palette)], amp=0.20, fade=1.4)

# Frame-calibrated tap times (exact match with src/timeline.ts TAP_EVENTS!)
calibrated_taps = [1.45, 3.85, 6.35, 8.95, 10.40, 12.75, 13.85, 16.60]
for ct in calibrated_taps:
    add_soft_tap(INTRO + ct)

# Gentle chimes
add_chime(0.22, 523.25, 0.048, 1.7)
add_chime(0.62, 659.25, 0.032, 1.5)
add_chime(INTRO + LIVE, 587.33, 0.038, 1.3)          # Settings slide-in
add_chime(INTRO + CLIP - 0.1, 523.25, 0.048, 2.0)    # Outro chord
add_chime(INTRO + CLIP + 0.2, 659.25, 0.038, 2.0)
add_chime(INTRO + CLIP + 0.45, 783.99, 0.034, 2.0)

out = bytearray()
fi, fo = int(0.6 * SR), int(1.6 * SR)
for i in range(N):
    g = 1.0
    if i < fi: g = i / fi
    elif i > N - fo: g = (N - i) / fo
    l = math.tanh(buf_l[i] * g * 1.15) * 0.85
    r = math.tanh(buf_r[i] * g * 1.15) * 0.85
    out.extend(struct.pack("<hh", int(l * 32767), int(r * 32767)))

with wave.open("demo-remotion/public/assets/audio_v3.wav", "wb") as wf:
    wf.setnchannels(2)
    wf.setsampwidth(2)
    wf.setframerate(SR)
    wf.writeframes(bytes(out))

print(f"Wrote demo-remotion/public/assets/audio_v3.wav ({DURATION:.2f}s)")
