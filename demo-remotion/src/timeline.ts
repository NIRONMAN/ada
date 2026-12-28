export const FPS = 30;
export const INTRO_SEC = 2.6;
export const LIVE_SEC = 19.05; // Trimmed cleanly right before the stray second drawer reopen
export const SETTINGS_SEC = 3.55; // Smooth Android slide-in to 9:41 dark Settings card
export const CLIP_SEC = LIVE_SEC + SETTINGS_SEC; // 22.60s
export const OUTRO_SEC = 3.3;
export const TOTAL_SEC = INTRO_SEC + CLIP_SEC + OUTRO_SEC; // 28.50s
export const TOTAL_FRAMES = Math.round(TOTAL_SEC * FPS); // 855 frames

// Device native resolution (Redmi 4X)
export const DEV_W = 720;
export const DEV_H = 1280;

export interface TapEvent {
  id: string;
  t: number; // clip-local seconds, calibrated against actual video transition frames!
  x: number; // device px (0..720)
  y: number; // device px (0..1280)
  pressBounce?: boolean;
}

// Calibrated via FFmpeg frame-difference analysis on redmi_walkthrough.mp4
// (fixes the ~0.4s adb screenrecord startup delay so ripples hit BEFORE each screen moves!)
export const TAP_EVENTS: TapEvent[] = [
  { id: "actions_open", t: 1.45, x: 158, y: 1205, pressBounce: true },
  { id: "actions_timer", t: 3.85, x: 442, y: 813, pressBounce: true },
  { id: "mic_open", t: 6.35, x: 537, y: 1205, pressBounce: true },
  { id: "mic_cancel", t: 8.95, x: 308, y: 815 },
  { id: "persona_open", t: 10.40, x: 661, y: 114, pressBounce: true },
  { id: "persona_close", t: 12.75, x: 360, y: 620 },
  { id: "drawer_open", t: 13.85, x: 61, y: 114, pressBounce: true },
  { id: "goals_open", t: 16.60, x: 180, y: 320, pressBounce: true },
];

export interface ChapterCue {
  id: string;
  stepIdx: number; // 0..6
  label: string;
  start: number; // clip-local sec
  end: number;
  kicker: string;
  title: string;
  body: string;
  subtitlePrefix: string;
  subtitleHighlight: string;
  subtitleSuffix: string;
  accent: "blue" | "peach" | "mint";
}

export const RAIL_STEPS = [
  "Home & Chat",
  "Actions Sheet",
  "Editable Draft",
  "Voice Dictation",
  "Personas",
  "Menu & Goals",
  "Settings",
];

export const CHAPTERS: ChapterCue[] = [
  {
    id: "home",
    stepIdx: 0,
    label: "Home & Chat",
    start: 0.0,
    end: 1.45,
    kicker: "01 · Home",
    title: "Ready to act",
    body: "Hermes is connected with starter prompts and clean local history.",
    subtitlePrefix: "Open Ada to a clean chat — ",
    subtitleHighlight: "Hermes is connected",
    subtitleSuffix: " and ready for your request.",
    accent: "mint",
  },
  {
    id: "actions",
    stepIdx: 1,
    label: "Actions Sheet",
    start: 1.45,
    end: 3.85,
    kicker: "02 · Actions",
    title: "One-tap phone tools",
    body: "Flashlight, Timer, Alarm, Reminder, Camera, and Ada alerts sit one tap away.",
    subtitlePrefix: "Tap ",
    subtitleHighlight: "Actions",
    subtitleSuffix: " to pull up quick tools like Flashlight, Timer, and Alarm.",
    accent: "peach",
  },
  {
    id: "draft",
    stepIdx: 2,
    label: "Editable Draft",
    start: 3.85,
    end: 6.35,
    kicker: "03 · Draft",
    title: "You stay in control",
    body: "Suggestions fill the message box first — nothing executes until you tap Send.",
    subtitlePrefix: "Pick ",
    subtitleHighlight: "Timer",
    subtitleSuffix: " — Ada fills an editable draft instead of running silently.",
    accent: "blue",
  },
  {
    id: "voice",
    stepIdx: 3,
    label: "Voice Dictation",
    start: 6.35,
    end: 10.40,
    kicker: "04 · Voice",
    title: "Transparent dictation",
    body: "Clear privacy notice before listening. Edit every word before sending.",
    subtitlePrefix: "Tap the ",
    subtitleHighlight: "microphone",
    subtitleSuffix: " to dictate — Ada shows a privacy notice before listening.",
    accent: "peach",
  },
  {
    id: "personas",
    stepIdx: 4,
    label: "Personas",
    start: 10.40,
    end: 13.85,
    kicker: "05 · Personas",
    title: "Switch assistants live",
    body: "Move between Hermes, OpenClaw, and custom personas right from chat.",
    subtitlePrefix: "Tap the top-right ",
    subtitleHighlight: "persona avatar",
    subtitleSuffix: " to switch between Hermes, OpenClaw, or custom profiles.",
    accent: "blue",
  },
  {
    id: "drawer",
    stepIdx: 5,
    label: "Menu & Goals",
    start: 13.85,
    end: 16.60,
    kicker: "06 · Navigation",
    title: "Everything in one menu",
    body: "Jump between Chat, Goals, Personas, Saved chats, and Settings.",
    subtitlePrefix: "Open the ",
    subtitleHighlight: "menu drawer",
    subtitleSuffix: " to switch chats, personas, Goals, and Settings.",
    accent: "peach",
  },
  {
    id: "goals",
    stepIdx: 5,
    label: "Menu & Goals",
    start: 16.60,
    end: LIVE_SEC,
    kicker: "06 · Goals",
    title: "Daily focus & limits",
    body: "Track daily screen-time limits and manual targets right on Android.",
    subtitlePrefix: "Tap ",
    subtitleHighlight: "Goals",
    subtitleSuffix: " to set daily screen-time limits and targets on your phone.",
    accent: "mint",
  },
  {
    id: "settings",
    stepIdx: 6,
    label: "Settings",
    start: LIVE_SEC,
    end: CLIP_SEC + 1,
    kicker: "07 · Settings",
    title: "Private & configurable",
    body: "Hermes/OpenClaw tabs, models, appearance, alerts, and signed updates.",
    subtitlePrefix: "Open ",
    subtitleHighlight: "Settings",
    subtitleSuffix: " for backends, models, themes, Ada calls, and in-app updates.",
    accent: "blue",
  },
];

// Camera keyframes in normalized phone units (scale, fx in -1..1 of phoneW, fy in -1..1 of phoneH)
// Works cleanly for BOTH 16:9 landscape AND 9:16 vertical!
export interface CamKey {
  t: number;
  scale: number;
  panXNorm: number; // fraction of phoneWidth to shift phone
  panYNorm: number; // fraction of phoneHeight to shift phone (+ shifts down -> shows top!)
}

export const CAM_KEYS: CamKey[] = [
  { t: 0.0, scale: 1.0, panXNorm: 0, panYNorm: 0 },
  { t: 1.35, scale: 1.02, panXNorm: 0, panYNorm: 0 },
  { t: 2.05, scale: 1.42, panXNorm: 0, panYNorm: -0.22 }, // Actions bottom sheet
  { t: 4.35, scale: 1.38, panXNorm: 0, panYNorm: -0.24 }, // Editable Timer draft
  { t: 6.85, scale: 1.34, panXNorm: 0, panYNorm: 0.01 }, // Voice privacy dialog
  { t: 9.25, scale: 1.06, panXNorm: 0, panYNorm: 0.03 },
  { t: 10.90, scale: 1.42, panXNorm: -0.26, panYNorm: 0.25 }, // Top-right Persona switcher
  { t: 13.05, scale: 1.04, panXNorm: 0, panYNorm: 0 },
  { t: 14.40, scale: 1.30, panXNorm: 0.22, panYNorm: 0.06 }, // Left Navigation Drawer
  { t: 17.10, scale: 1.12, panXNorm: 0, panYNorm: 0.02 }, // Goals screen
  { t: 18.85, scale: 1.04, panXNorm: 0, panYNorm: 0 },
  { t: 19.75, scale: 1.16, panXNorm: 0, panYNorm: 0.05 }, // Settings cards
  { t: 22.05, scale: 1.00, panXNorm: 0, panYNorm: 0 },
  { t: CLIP_SEC, scale: 0.96, panXNorm: 0, panYNorm: 0 },
];

export const ACCENT_HEX: Record<ChapterCue["accent"], string> = {
  blue: "#AEC3FF",
  peach: "#FFBC89",
  mint: "#7EE2B8",
};
