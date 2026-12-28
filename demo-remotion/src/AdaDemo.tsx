import React from "react";
import {
  AbsoluteFill,
  Audio,
  interpolate,
  spring,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from "remotion";
import { AdaLogo, AdaLogoTile } from "./components/AdaLogo";
import { PhoneFrame } from "./components/PhoneFrame";
import {
  ACCENT_HEX,
  CAM_KEYS,
  CHAPTERS,
  CLIP_SEC,
  DEV_H,
  DEV_W,
  INTRO_SEC,
  RAIL_STEPS,
  TOTAL_SEC,
} from "./timeline";

const easeInOutCubic = (x: number) => {
  const p = Math.max(0, Math.min(1, x));
  return p < 0.5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2;
};

function sampleCam(ct: number) {
  if (ct <= CAM_KEYS[0].t) return CAM_KEYS[0];
  for (let i = 0; i < CAM_KEYS.length - 1; i++) {
    const a = CAM_KEYS[i];
    const b = CAM_KEYS[i + 1];
    if (ct >= a.t && ct <= b.t) {
      const p = easeInOutCubic((ct - a.t) / Math.max(0.001, b.t - a.t));
      return {
        t: ct,
        scale: a.scale + (b.scale - a.scale) * p,
        panXNorm: a.panXNorm + (b.panXNorm - a.panXNorm) * p,
        panYNorm: a.panYNorm + (b.panYNorm - a.panYNorm) * p,
      };
    }
  }
  return CAM_KEYS[CAM_KEYS.length - 1];
}

function envelope(t: number, start: number, end: number, fi = 0.45, fo = 0.45) {
  if (t < start || t > end) return 0;
  const pin = Math.min(1, (t - start) / fi);
  const pout = Math.min(1, (end - t) / fo);
  return Math.min(1 - Math.pow(1 - pin, 3), 1 - Math.pow(1 - pout, 3));
}

export interface AdaDemoProps {
  variant?: "landscape" | "vertical";
}

export const AdaDemo: React.FC<AdaDemoProps> = ({ variant = "landscape" }) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const t = frame / fps;
  const isVertical = variant === "vertical";

  const fontCss = `
    @font-face {
      font-family: "AdaSerif";
      src: url("${staticFile("assets/liberation_serif_regular.ttf")}") format("truetype");
      font-weight: 400;
    }
    @font-face {
      font-family: "AdaSans";
      src: url("${staticFile("assets/liberation_sans_regular.ttf")}") format("truetype");
      font-weight: 400;
    }
    @font-face {
      font-family: "AdaSans";
      src: url("${staticFile("assets/liberation_sans_bold.ttf")}") format("truetype");
      font-weight: 700;
    }
  `;

  // Timing phases
  const ct = Math.max(0, Math.min(CLIP_SEC, t - INTRO_SEC));
  const introOp = envelope(t, 0, INTRO_SEC + 0.35, 0.01, 0.5);
  const outroStart = INTRO_SEC + CLIP_SEC - 0.35;
  const outroOp = envelope(t, outroStart, TOTAL_SEC + 1, 0.55, 0.01);
  const stageOp = envelope(t, INTRO_SEC - 0.2, INTRO_SEC + CLIP_SEC + 0.2, 0.48, 0.48);

  // Active chapter
  let chapter = CHAPTERS[0];
  for (const c of CHAPTERS) {
    if (ct >= c.start && ct < c.end) {
      chapter = c;
      break;
    }
  }
  const accent = ACCENT_HEX[chapter.accent];

  // Spring lift when chapter changes (makes subtitles & step cards feel ALIVE!)
  const chapterElapsedFrames = Math.max(0, Math.round((ct - chapter.start) * fps));
  const cardSpring = spring({
    frame: chapterElapsedFrames,
    fps,
    config: { damping: 19, stiffness: 190, mass: 0.75 },
  });

  // Phone sizing responsive to 16:9 vs 9:16
  const screenW = isVertical ? 580 : 424;
  const screenH = Math.round(screenW * (DEV_H / DEV_W));
  const cam = sampleCam(ct);
  const phoneEnter = spring({
    frame: Math.max(0, Math.round((t - (INTRO_SEC - 0.2)) * fps)),
    fps,
    config: { damping: 18, stiffness: 120, mass: 0.9 },
  });
  const enterY = interpolate(phoneEnter, [0, 1], [isVertical ? 110 : 68, 0]);
  // In vertical 9:16, keep dynamic zoom slightly tighter so the phone stays framed cleanly between header and captions
  const zoomFactor = isVertical ? 0.56 : 1.0;
  const camScale = 1 + (cam.scale - 1) * zoomFactor;
  const panX = cam.panXNorm * screenW * (isVertical ? 0.52 : 1.0);
  const panY = cam.panYNorm * screenH * (isVertical ? 0.48 : 1.0);

  // Intro & outro springs
  const introLogoSpring = spring({
    frame: Math.max(0, frame - 2),
    fps,
    config: { damping: 14, stiffness: 140, mass: 0.85 },
  });
  const introTextSpring = spring({
    frame: Math.max(0, frame - 12),
    fps,
    config: { damping: 18, stiffness: 150, mass: 0.8 },
  });
  const outroSpring = spring({
    frame: Math.max(0, Math.round((t - outroStart) * fps)),
    fps,
    config: { damping: 16, stiffness: 140, mass: 0.85 },
  });

  const driftX = Math.sin(t * 0.26) * 20;
  const driftY = Math.cos(t * 0.21) * 14;

  // Dynamic rail progress highlighter height
  const stepHeight = 56;
  const activeRailY = chapter.stepIdx * stepHeight;

  return (
    <AbsoluteFill
      style={{
        backgroundColor: "#0A0F1C",
        fontFamily: "AdaSans, sans-serif",
        color: "#EEF1FF",
        overflow: "hidden",
      }}
    >
      <style>{fontCss}</style>

      {/* Synced ambient music + calibrated tactile tap clicks */}
      <Audio src={staticFile("assets/audio_v3.wav")} />

      {/* Pure radial-gradient atmosphere shifting gently with active chapter accent */}
      <div
        style={{
          position: "absolute",
          inset: 0,
          background: `
            radial-gradient(${isVertical ? 700 : 760}px ${isVertical ? 700 : 760}px at ${isVertical ? "50% 42%" : "76% 32%"}, ${accent}22 0%, transparent 68%),
            radial-gradient(620px 620px at 22% 76%, rgba(255,172,105,0.12) 0%, transparent 68%),
            radial-gradient(960px 800px at 50% 46%, #16223D 0%, #0D1322 58%, #080C16 100%)
          `,
        }}
      />

      {/* Delicate architectural dot grid */}
      <div
        style={{
          position: "absolute",
          inset: -60,
          backgroundImage:
            "radial-gradient(rgba(174,195,255,0.105) 1.25px, transparent 1.25px)",
          backgroundSize: "46px 46px",
          transform: `translate3d(${driftX}px, ${driftY}px, 0)`,
        }}
      />

      {/* Top & bottom soft gradient masks for vertical safe zones */}
      {isVertical && (
        <>
          <div
            style={{
              position: "absolute",
              left: 0,
              right: 0,
              top: 0,
              height: 185,
              background:
                "linear-gradient(180deg, rgba(10,15,28,0.98) 0%, rgba(10,15,28,0.82) 55%, rgba(10,15,28,0) 100%)",
              opacity: stageOp,
              zIndex: 35,
              pointerEvents: "none",
            }}
          />
          <div
            style={{
              position: "absolute",
              left: 0,
              right: 0,
              bottom: 0,
              height: 290,
              background:
                "linear-gradient(0deg, rgba(8,12,22,0.98) 0%, rgba(8,12,22,0.88) 58%, rgba(8,12,22,0) 100%)",
              opacity: stageOp,
              zIndex: 35,
              pointerEvents: "none",
            }}
          />
        </>
      )}

      {/* Top Header */}
      <div
        style={{
          position: "absolute",
          top: isVertical ? 64 : 38,
          left: isVertical ? 54 : 64,
          right: isVertical ? 54 : 64,
          display: "flex",
          alignItems: "center",
          justifyContent: "space-between",
          opacity: stageOp,
          zIndex: 40,
        }}
      >
        <div style={{ display: "flex", alignItems: "center", gap: 14 }}>
          <div
            style={{
              width: isVertical ? 48 : 42,
              height: isVertical ? 48 : 42,
              borderRadius: isVertical ? 14 : 12,
              background: "linear-gradient(145deg, #223D79 0%, #15254B 100%)",
              border: "1px solid rgba(174,195,255,0.3)",
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
            }}
          >
            <AdaLogo size={isVertical ? 30 : 26} />
          </div>
          <span
            style={{
              fontFamily: "AdaSerif, serif",
              fontSize: isVertical ? 34 : 28,
              letterSpacing: "-0.01em",
            }}
          >
            Ada
          </span>
        </div>

        <div
          style={{
            display: "flex",
            alignItems: "center",
            gap: 10,
            padding: isVertical ? "11px 20px" : "9px 18px",
            borderRadius: 999,
            background: "rgba(18, 25, 44, 0.82)",
            border: "1px solid rgba(174,195,255,0.22)",
            fontSize: isVertical ? 16 : 14,
            fontWeight: 700,
            letterSpacing: "0.11em",
            textTransform: "uppercase",
            color: accent,
          }}
        >
          <span
            style={{
              width: 8,
              height: 8,
              borderRadius: "50%",
              background: accent,
              boxShadow: `0 0 10px ${accent}`,
            }}
          />
          {isVertical
            ? `${chapter.stepIdx + 1}/7 · ${chapter.label}`
            : "Redmi 4X · Live Capture"}
        </div>
      </div>

      {/* Left Chapter Rail (Landscape only — vertical stays uncluttered!) */}
      {!isVertical && (
        <div
          style={{
            position: "absolute",
            left: 64,
            top: "50%",
            transform: "translateY(-50%)",
            width: 300,
            opacity: stageOp,
            zIndex: 30,
          }}
        >
          <div style={{ position: "relative", height: RAIL_STEPS.length * stepHeight }}>
            {/* Sliding active pill behind current row */}
            <div
              style={{
                position: "absolute",
                left: 0,
                right: 0,
                top: activeRailY + 4,
                height: 46,
                borderRadius: 14,
                background: "rgba(25, 34, 58, 0.90)",
                border: `1px solid ${accent}55`,
                boxShadow: `0 10px 26px -10px ${accent}33`,
                transition: "none",
                transform: `scale(${0.97 + 0.03 * cardSpring})`,
              }}
            />
            {RAIL_STEPS.map((label, idx) => {
              const active = idx === chapter.stepIdx;
              const done = idx < chapter.stepIdx;
              return (
                <div
                  key={label}
                  style={{
                    position: "relative",
                    height: stepHeight,
                    display: "flex",
                    alignItems: "center",
                    gap: 14,
                    padding: "0 16px",
                    fontSize: 16,
                    fontWeight: 700,
                    color: active
                      ? "#EEF1FF"
                      : done
                      ? "rgba(174,195,255,0.68)"
                      : "rgba(181,193,221,0.42)",
                  }}
                >
                  <span
                    style={{
                      width: 26,
                      height: 26,
                      borderRadius: 8,
                      display: "flex",
                      alignItems: "center",
                      justifyContent: "center",
                      fontSize: 12,
                      background: active
                        ? `${accent}30`
                        : done
                        ? "rgba(126,226,184,0.14)"
                        : "rgba(174,195,255,0.08)",
                      border: `1px solid ${
                        active
                          ? `${accent}88`
                          : done
                          ? "rgba(126,226,184,0.36)"
                          : "rgba(174,195,255,0.14)"
                      }`,
                      color: active ? accent : done ? "#7EE2B8" : "#9AA8C4",
                    }}
                  >
                    {done ? "✓" : idx + 1}
                  </span>
                  {label}
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* Right Contextual Card (Landscape only) */}
      {!isVertical && (
        <div
          style={{
            position: "absolute",
            right: 64,
            top: "50%",
            width: 318,
            padding: "22px 24px",
            borderRadius: 22,
            background: "rgba(18, 25, 44, 0.88)",
            border: `1px solid ${accent}44`,
            boxShadow: "0 24px 54px -18px rgba(0,0,0,0.72)",
            opacity: stageOp,
            transform: `translateY(calc(-50% + ${(1 - cardSpring) * 14}px))`,
            zIndex: 30,
          }}
        >
          <div
            style={{
              fontSize: 12,
              fontWeight: 700,
              letterSpacing: "0.15em",
              textTransform: "uppercase",
              color: accent,
              marginBottom: 8,
            }}
          >
            {chapter.kicker}
          </div>
          <div
            style={{
              fontFamily: "AdaSerif, serif",
              fontSize: 32,
              lineHeight: 1.12,
              color: "#EEF1FF",
              marginBottom: 10,
            }}
          >
            {chapter.title}
          </div>
          <div
            style={{
              fontSize: 16,
              lineHeight: 1.48,
              color: "#B5C1DD",
            }}
          >
            {chapter.body}
          </div>
        </div>
      )}

      {/* Hero Phone inside Dynamic Camera Rig */}
      <div
        style={{
          position: "absolute",
          inset: 0,
          display: "flex",
          alignItems: "center",
          justifyContent: "center",
          paddingBottom: isVertical ? 140 : 48,
          paddingTop: isVertical ? 80 : 0,
          opacity: stageOp,
          zIndex: 20,
          pointerEvents: "none",
        }}
      >
        <div
          style={{
            transform: `translate3d(${panX}px, ${panY + enterY}px, 0) scale(${camScale})`,
            transformOrigin: "center center",
          }}
        >
          <PhoneFrame
            screenWidth={screenW}
            clipTime={ct}
            accentColor={accent}
          />
        </div>
      </div>

      {/* Live Highlighted Subtitle Bar (both 16:9 and 9:16!) */}
      <div
        style={{
          position: "absolute",
          left: 0,
          right: 0,
          bottom: isVertical ? 88 : 40,
          display: "flex",
          justifyContent: "center",
          padding: isVertical ? "0 52px" : "0 140px",
          opacity: envelope(t, INTRO_SEC + 0.1, INTRO_SEC + CLIP_SEC - 0.15, 0.35, 0.35),
          transform: `translateY(${(1 - cardSpring) * 10}px)`,
          zIndex: 45,
        }}
      >
        <div
          style={{
            maxWidth: isVertical ? 960 : 1140,
            padding: isVertical ? "24px 32px" : "15px 30px",
            borderRadius: isVertical ? 24 : 18,
            background: "rgba(9, 13, 24, 0.96)",
            border: `1px solid ${accent}52`,
            boxShadow: "0 20px 52px -12px rgba(0,0,0,0.9)",
            fontSize: isVertical ? 34 : 25,
            lineHeight: 1.38,
            textAlign: "center",
            letterSpacing: "-0.005em",
          }}
        >
          <span>{chapter.subtitlePrefix}</span>
          <span
            style={{
              color: accent,
              fontWeight: 700,
              padding: "1px 8px",
              borderRadius: 8,
              background: `${accent}18`,
            }}
          >
            {chapter.subtitleHighlight}
          </span>
          <span>{chapter.subtitleSuffix}</span>
        </div>
      </div>

      {/* Intro Overlay */}
      <div
        style={{
          position: "absolute",
          inset: 0,
          display: "flex",
          flexDirection: "column",
          alignItems: "center",
          justifyContent: "center",
          textAlign: "center",
          padding: isVertical ? "0 72px" : "0 120px",
          opacity: introOp,
          zIndex: 55,
          pointerEvents: "none",
        }}
      >
        <div
          style={{
            transform: `scale(${interpolate(introLogoSpring, [0, 1], [0.65, 1])}) translateY(${interpolate(introLogoSpring, [0, 1], [32, 0])}px)`,
            marginBottom: isVertical ? 44 : 36,
          }}
        >
          <AdaLogoTile
            tileSize={isVertical ? 168 : 144}
            logoSize={isVertical ? 112 : 96}
            radius={isVertical ? 44 : 38}
          />
        </div>
        <div
          style={{
            opacity: introTextSpring,
            transform: `translateY(${interpolate(introTextSpring, [0, 1], [24, 0])}px)`,
            display: "flex",
            flexDirection: "column",
            alignItems: "center",
          }}
        >
          <div
            style={{
              fontSize: isVertical ? 17 : 14,
              fontWeight: 700,
              letterSpacing: "0.16em",
              textTransform: "uppercase",
              color: "#FFBC89",
              padding: "9px 20px",
              borderRadius: 999,
              background: "rgba(255,172,105,0.11)",
              border: "1px solid rgba(255,172,105,0.28)",
              marginBottom: 22,
            }}
          >
            Remotion · Live Android Walkthrough
          </div>
          <h1
            style={{
              fontFamily: "AdaSerif, serif",
              fontWeight: 400,
              fontSize: isVertical ? 128 : 114,
              letterSpacing: "-0.025em",
              lineHeight: 1.0,
              margin: "0 0 20px",
            }}
          >
            Using Ada.
          </h1>
          <p
            style={{
              fontSize: isVertical ? 34 : 28,
              lineHeight: 1.42,
              color: "#B5C1DD",
              maxWidth: isVertical ? 760 : 760,
              margin: 0,
            }}
          >
            Recorded live on a physical Android phone — actions, voice, personas, goals, and settings.
          </p>
        </div>
      </div>

      {/* Outro Overlay */}
      <div
        style={{
          position: "absolute",
          inset: 0,
          display: "flex",
          flexDirection: "column",
          alignItems: "center",
          justifyContent: "center",
          textAlign: "center",
          padding: isVertical ? "0 72px" : "0 120px",
          opacity: outroOp,
          transform: `translateY(${interpolate(outroSpring, [0, 1], [28, 0])}px)`,
          zIndex: 55,
          pointerEvents: "none",
        }}
      >
        <div
          style={{
            marginBottom: 34,
            transform: `scale(${interpolate(outroSpring, [0, 1], [0.78, 1])})`,
          }}
        >
          <AdaLogoTile
            tileSize={isVertical ? 152 : 128}
            logoSize={isVertical ? 102 : 86}
            radius={isVertical ? 40 : 34}
          />
        </div>
        <h1
          style={{
            fontFamily: "AdaSerif, serif",
            fontWeight: 400,
            fontSize: isVertical ? 96 : 96,
            letterSpacing: "-0.025em",
            lineHeight: 1.04,
            margin: "0 0 18px",
          }}
        >
          Your phone, your rules.
        </h1>
        <p
          style={{
            fontSize: isVertical ? 32 : 27,
            color: "#B5C1DD",
            margin: "0 0 32px",
          }}
        >
          Kotlin · Jetpack Compose · Android 8.0+
        </p>
        <div
          style={{
            fontSize: isVertical ? 26 : 22,
            color: "#AEC3FF",
            padding: "14px 30px",
            borderRadius: 999,
            background: "rgba(27,48,98,0.52)",
            border: "1px solid rgba(174,195,255,0.3)",
          }}
        >
          github.com/NIRONMAN/ada
        </div>
      </div>

      {/* Bottom Progress Bar */}
      <div
        style={{
          position: "absolute",
          left: 0,
          right: 0,
          bottom: 0,
          height: isVertical ? 8 : 5,
          background: "rgba(174,195,255,0.09)",
          zIndex: 60,
        }}
      >
        <div
          style={{
            height: "100%",
            width: `${Math.min(100, (t / TOTAL_SEC) * 100)}%`,
            background: `linear-gradient(90deg, #97B4FF 0%, ${accent} 100%)`,
          }}
        />
      </div>

      {/* Keep unused width/height references clean */}
      <span style={{ display: "none" }}>
        {width}x{height}
      </span>
    </AbsoluteFill>
  );
};
