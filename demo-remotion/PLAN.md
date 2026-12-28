# Ada Product Demo — Remotion Sequence Plan (v3)

## Goals
- Replace raw CSS interpolation with **Remotion 4 spring physics** and frame-accurate `<OffthreadVideo>` decoding.
- Calibrate every fingertip cursor glide, tap ripple, and tactile audio click to the **actual video transition frames** of `redmi_walkthrough.mp4` (fixing the ~0.4s `screenrecord` startup offset measured via frame-difference analysis).
- Ship **two responsive formats** from one shared `timeline.ts` and React codebase:
  - `AdaDemoLandscape` — `1920×1080 @ 30fps` (YouTube, GitHub README, landing page)
  - `AdaDemoVertical` — `1080×1920 @ 30fps` (Reels, Shorts, X, LinkedIn mobile)

## Calibrated Timing Map (`30 fps`, `885` frames = `29.50s`)
- **Intro (`0.00s – 2.60s`, frames `0–77`)**
  - Spring-blooming Ada sunrise mark, serif hero title **"Using Ada."**, subtitle *"A guided walkthrough on a real Android phone."*
- **Live Walkthrough (`2.60s – 26.20s`, clip-local `0.00s – 23.60s`)**
  - Real Redmi 4X footage (`0.00s – 19.05s`, trimmed cleanly before the stray drawer reopen) + animated Android slide-in to matching `9:41` dark Settings card (`19.05s – 23.60s`).
  - Calibrated tap events (tap hits `0.10s` before screen motion starts):

  | # | Clip time | Label | Screen coords (720×1280) | Camera focus | Caption highlight |
  | - | --------- | ----- | ------------------------ | ------------ | ----------------- |
  | 0 | `0.00s` | Home | — | `1.00×` centered | **Hermes is connected** |
  | 1 | `1.45s` | Actions | `(158, 1205)` | `1.44×` bottom sheet | **Actions** |
  | 2 | `3.85s` | Timer | `(442, 813)` | `1.42×` composer draft | **Timer** |
  | 3 | `6.35s` | Mic | `(537, 1205)` | `1.38×` privacy dialog | **microphone** |
  | 4 | `8.95s` | Cancel | `(308, 815)` | ease back to `1.06×` | review every word |
  | 5 | `10.40s` | Personas | `(661, 114)` | `1.44×` top-right menu | **persona avatar** |
  | 6 | `12.75s` | Dismiss | `(360, 620)` | ease back to `1.04×` | switch anytime |
  | 7 | `13.85s` | Menu | `(61, 114)` | `1.34×` left drawer | **menu drawer** |
  | 8 | `16.60s` | Goals | `(180, 320)` | `1.14×` centered Goals | **Goals** |
  | 9 | `19.05s` | Settings | slide-in card | `1.18×` Settings cards | **Settings** |
- **Outro (`26.20s – 29.50s`, frames `786–884`)**
  - Smooth fade back to Ada sunrise lockup, **"Your phone, your rules."**, and `github.com/NIRONMAN/ada`.

## Responsive Layout Rules
- **Landscape (`1920×1080`):** 3-column composition — left 7-step chapter rail (with spring-tracked active pill), center hero phone inside dynamic camera rig, right contextual step card, crisp bottom subtitle pill.
- **Vertical (`1080×1920`):** Single-column mobile-first stack — top compact brand bar + active step pill (`2 / 7 · Actions Sheet`), extra-large hero phone centered (`740px` wide shell!), crisp lower subtitle card above the bottom progress line.

## Audio Design (`audio_v3.wav`)
- Warm evolving Fmaj7 → Dm7 → Bbmaj7 → Csus4 ambient pad.
- Soft tactile click synced to each **calibrated** tap time (exact frame match with ripple + screen press bounce!).
- Gentle harmonic chimes on Intro, Settings slide-in, and Outro resolve.

## Verification Checklist
- Confirm `ffprobe` metadata for both MP4s (`1920×1080` and `1080×1920`, `30 fps`, H.264 + AAC, `29.5s`).
- Extract key frames from BOTH outputs — verify tap ripple lands directly on `Actions` BEFORE the sheet slides up, verify camera framing/margins in both landscape and vertical, and confirm zero secrets/URLs/tokens.
