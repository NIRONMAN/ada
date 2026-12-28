"""Generate a warm, minimal, royalty-free ambient soundtrack + soft UI chimes for Ada's MVP demo."""
import math
import struct
import wave

SR = 44100
DURATION = 36.0
N = int(SR * DURATION)

buf_l = [0.0] * N
buf_r = [0.0] * N

def add_pad_chord(start_s, end_s, freqs, amp=0.045, fade=1.4):
    i0 = max(0, int(start_s * SR))
    i1 = min(N, int(end_s * SR))
    total = i1 - i0
    if total <= 0:
        return
    for i in range(i0, i1):
        t = (i - i0) / SR
        rem = (i1 - i) / SR
        env_in = min(1.0, t / fade)
        env_out = min(1.0, rem / fade)
        env = (env_in * env_in * (3 - 2 * env_in)) * (env_out * env_out * (3 - 2 * env_out))
        sample_l = 0.0
        sample_r = 0.0
        for idx, f in enumerate(freqs):
            detune = 0.16 if idx % 2 == 0 else -0.16
            lfo = 0.85 + 0.15 * math.sin(2 * math.pi * (0.22 + idx * 0.05) * t)
            v = (
                math.sin(2 * math.pi * f * t) * 0.65
                + math.sin(2 * math.pi * (f + detune) * t) * 0.25
                + math.sin(2 * math.pi * (f * 2.0) * t) * 0.07
            ) * lfo
            pan = 0.35 + 0.3 * ((idx % 3) / 2.0)
            sample_l += v * (1.0 - pan * 0.45)
            sample_r += v * (0.55 + pan * 0.45)
        norm = amp * env / max(1, len(freqs))
        buf_l[i] += sample_l * norm
        buf_r[i] += sample_r * norm

def add_chime(start_s, freq, amp=0.055, decay=1.35):
    i0 = max(0, int(start_s * SR))
    dur = int(decay * 2.2 * SR)
    i1 = min(N, i0 + dur)
    for i in range(i0, i1):
        t = (i - i0) / SR
        env = min(1.0, t / 0.015) * math.exp(-t / (decay * 0.42))
        s = (
            math.sin(2 * math.pi * freq * t) * 0.72
            + math.sin(2 * math.pi * freq * 2.0 * t) * 0.20 * math.exp(-t * 2.4)
            + math.sin(2 * math.pi * freq * 3.0 * t) * 0.08 * math.exp(-t * 4.5)
        ) * amp * env
        buf_l[i] += s * 0.92
        buf_r[i] += s * 1.0

# Warm evolving chord progression (Fmaj7 -> Dm9 -> Bbmaj7 -> Csus4/C -> Fmaj9 -> Am7 -> Bbmaj7 -> Fmaj9)
chords = [
    (0.0,  5.2, [174.61, 220.00, 261.63, 329.63]),  # Fmaj7
    (4.4, 11.0, [146.83, 174.61, 220.00, 261.63, 329.63]),  # Dm9
    (10.3, 15.0, [116.54, 174.61, 220.00, 293.66]), # Bbmaj7
    (14.2, 18.8, [130.81, 174.61, 196.00, 261.63]), # Csus4
    (18.0, 24.8, [174.61, 220.00, 261.63, 329.63, 392.00]), # Fmaj9
    (24.0, 28.4, [164.81, 196.00, 246.94, 329.63]), # Em7/Am feel
    (27.6, 31.8, [146.83, 220.00, 261.63, 349.23]), # Dm7
    (31.0, 36.0, [174.61, 220.00, 261.63, 329.63, 392.00]), # Fmaj9 resolve
]
for s, e, freqs in chords:
    add_pad_chord(s, e, freqs, amp=0.22, fade=1.45)

# Soft Rhodes-like scene transition & packet accents synced to HTML timeline
chimes = [
    (0.30, 523.25, 0.048, 1.8),   # Intro logo bloom
    (0.90, 659.25, 0.036, 1.6),
    (4.55, 440.00, 0.040, 1.4),   # Scene 2 welcome
    (10.55, 587.33, 0.036, 1.2),  # Scene 3 step 1
    (13.40, 659.25, 0.032, 1.1),  # Scene 3 step 2
    (15.95, 783.99, 0.032, 1.2),  # Scene 3 step 3
    (18.25, 523.25, 0.036, 1.3),  # Scene 4 diagram enter
    (19.05, 659.25, 0.028, 0.9),  # Forward packet launch
    (21.25, 783.99, 0.034, 1.1),  # Return packet confirmed
    (24.35, 523.25, 0.036, 1.3),  # Scene 5 truthful results
    (27.70, 587.33, 0.030, 1.1),  # OpenClaw -> Personas swap
    (31.15, 659.25, 0.034, 1.4),  # Scene 6 settings
    (33.45, 523.25, 0.050, 2.2),  # Outro resolve
    (33.70, 659.25, 0.040, 2.1),
    (33.95, 783.99, 0.036, 2.2),
]
for s, f, a, d in chimes:
    add_chime(s, f, a, d)

# Master gentle fade in/out + soft limiter
out = bytearray()
fade_in = int(0.8 * SR)
fade_out = int(1.8 * SR)
for i in range(N):
    g = 1.0
    if i < fade_in:
        g = i / fade_in
    elif i > N - fade_out:
        g = (N - i) / fade_out
    l = math.tanh(buf_l[i] * g * 1.15) * 0.85
    r = math.tanh(buf_r[i] * g * 1.15) * 0.85
    out.extend(struct.pack("<hh", int(l * 32767), int(r * 32767)))

with wave.open("demo-mvp/out/audio.wav", "wb") as wf:
    wf.setnchannels(2)
    wf.setsampwidth(2)
    wf.setframerate(SR)
    wf.writeframes(bytes(out))

print("Wrote demo-mvp/out/audio.wav (36.0s, 44.1kHz stereo)")
