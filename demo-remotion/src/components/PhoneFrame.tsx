import React from "react";
import {
  Img,
  OffthreadVideo,
  Sequence,
  interpolate,
  spring,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from "remotion";
import {
  DEV_H,
  DEV_W,
  INTRO_SEC,
  LIVE_SEC,
  TAP_EVENTS,
} from "../timeline";

const easeInOutCubic = (x: number) => {
  const p = Math.max(0, Math.min(1, x));
  return p < 0.5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2;
};

interface PhoneFrameProps {
  screenWidth: number;
  clipTime: number; // seconds inside the walkthrough clip (0..CLIP_SEC)
  accentColor: string;
}

export const PhoneFrame: React.FC<PhoneFrameProps> = ({
  screenWidth,
  clipTime,
  accentColor,
}) => {
  const { fps } = useVideoConfig();
  const frame = useCurrentFrame();
  const screenHeight = Math.round(screenWidth * (DEV_H / DEV_W));
  const bezelPad = Math.round(screenWidth * 0.036);
  const topBezelExtra = Math.round(screenWidth * 0.028);
  const shellW = screenWidth + bezelPad * 2;
  const shellH = screenHeight + bezelPad * 2 + topBezelExtra;
  const sx = screenWidth / DEV_W;
  const sy = screenHeight / DEV_H;

  // Compute real tactile micro-press scale bounce when user taps key controls
  let pressScale = 1;
  for (const tap of TAP_EVENTS) {
    if (!tap.pressBounce) continue;
    const dt = clipTime - tap.t;
    if (dt >= 0 && dt < 0.34) {
      const s = spring({
        frame: Math.round(dt * fps),
        fps,
        config: { damping: 14, stiffness: 320, mass: 0.6 },
      });
      const dip = dt < 0.08 ? dt / 0.08 : 1 - s;
      pressScale = Math.min(pressScale, 1 - 0.014 * Math.max(0, dip));
    }
  }

  // Smooth Android slide-in transition from Goals -> Settings card at LIVE_SEC
  const settingsProgress = spring({
    frame: Math.max(0, Math.round((clipTime - LIVE_SEC) * fps)),
    fps,
    config: { damping: 22, stiffness: 180, mass: 0.85 },
  });
  const showSettings = clipTime >= LIVE_SEC - 0.05;
  const liveFrames = Math.round(LIVE_SEC * fps);
  const introFrames = Math.round(INTRO_SEC * fps);

  // Fingertip touch cursor + double-ring ripple synced to CALIBRATED TAP_EVENTS
  let cursorX = TAP_EVENTS[0].x;
  let cursorY = TAP_EVENTS[0].y;
  let cursorOp = 0;
  let cursorScale = 1;
  const activeRipples: Array<{ x: number; y: number; p: number }> = [];

  for (let i = 0; i < TAP_EVENTS.length; i++) {
    const tap = TAP_EVENTS[i];
    const prev =
      i > 0 ? TAP_EVENTS[i - 1] : { t: Math.max(0, tap.t - 0.55), x: 360, y: 980 };
    const glideStart = Math.max(prev.t + 0.16, tap.t - 0.44);
    if (clipTime >= glideStart && clipTime <= tap.t) {
      const p = easeInOutCubic((clipTime - glideStart) / Math.max(0.001, tap.t - glideStart));
      cursorX = prev.x + (tap.x - prev.x) * p;
      cursorY = prev.y + (tap.y - prev.y) * p;
      cursorOp = interpolate(p, [0, 0.25], [0.45, 0.96], { extrapolateRight: "clamp" });
      cursorScale = interpolate(p, [0.85, 1], [1, 0.82], {
        extrapolateLeft: "clamp",
        extrapolateRight: "clamp",
      });
    } else if (clipTime > tap.t && clipTime <= tap.t + 0.52) {
      cursorX = tap.x;
      cursorY = tap.y;
      const hold = clipTime - tap.t;
      cursorOp = interpolate(hold, [0.12, 0.5], [0.95, 0], {
        extrapolateLeft: "clamp",
        extrapolateRight: "clamp",
      });
      cursorScale = interpolate(hold, [0, 0.14], [0.74, 1.02], {
        extrapolateRight: "clamp",
      });
    }

    if (clipTime >= tap.t - 0.02 && clipTime <= tap.t + 0.48) {
      activeRipples.push({
        x: tap.x,
        y: tap.y,
        p: Math.max(0, Math.min(1, (clipTime - tap.t) / 0.48)),
      });
    }
  }

  // Silence unused frame lint while keeping reactive rerender
  void frame;

  return (
    <div
      style={{
        position: "relative",
        width: shellW,
        height: shellH,
        transform: `scale(${pressScale})`,
      }}
    >
      {/* Dynamic soft accent glow underneath device */}
      <div
        style={{
          position: "absolute",
          inset: "-14%",
          borderRadius: "50%",
          background: `radial-gradient(circle, ${accentColor}26 0%, transparent 66%)`,
          pointerEvents: "none",
          zIndex: -1,
        }}
      />

      {/* Hardware bezel */}
      <div
        style={{
          position: "relative",
          width: shellW,
          height: shellH,
          padding: `${bezelPad + topBezelExtra}px ${bezelPad}px ${bezelPad}px`,
          borderRadius: Math.round(screenWidth * 0.115),
          background:
            "linear-gradient(148deg, #52648B 0%, #1C263B 30%, #0C121E 72%, #3B4C70 100%)",
          boxShadow:
            "0 44px 96px -18px rgba(0,0,0,0.86), 0 16px 38px -10px rgba(27,48,98,0.58), inset 0 0 0 1.5px rgba(255,255,255,0.18)",
        }}
      >
        {/* Side buttons */}
        <div
          style={{
            position: "absolute",
            right: -3,
            top: Math.round(shellH * 0.23),
            width: 3,
            height: Math.round(shellH * 0.08),
            borderRadius: "0 3px 3px 0",
            background: "linear-gradient(180deg, #5F7299, #242E46)",
          }}
        />
        <div
          style={{
            position: "absolute",
            right: -3,
            top: Math.round(shellH * 0.34),
            width: 3,
            height: Math.round(shellH * 0.135),
            borderRadius: "0 3px 3px 0",
            background: "linear-gradient(180deg, #5F7299, #242E46)",
          }}
        />

        {/* Classic earpiece + front sensor dot */}
        <div
          style={{
            position: "absolute",
            top: Math.round((bezelPad + topBezelExtra) * 0.42),
            left: "50%",
            transform: "translateX(-50%)",
            display: "flex",
            alignItems: "center",
            gap: 10,
          }}
        >
          <div
            style={{
              width: Math.round(screenWidth * 0.017),
              height: Math.round(screenWidth * 0.017),
              borderRadius: "50%",
              background: "#090D16",
              border: "1px solid rgba(174,195,255,0.25)",
            }}
          />
          <div
            style={{
              width: Math.round(screenWidth * 0.105),
              height: 4,
              borderRadius: 4,
              background: "rgba(174,195,255,0.24)",
            }}
          />
        </div>

        {/* Inner clipped display */}
        <div
          style={{
            position: "relative",
            width: screenWidth,
            height: screenHeight,
            borderRadius: Math.round(screenWidth * 0.078),
            overflow: "hidden",
            background: "#0D1220",
            boxShadow: "inset 0 0 0 1px rgba(0,0,0,0.7)",
          }}
        >
          {/* Real recorded Redmi 4X video decoded frame-accurately via FFmpeg */}
          <Sequence from={introFrames} durationInFrames={liveFrames + 6} layout="none">
            <OffthreadVideo
              src={staticFile("assets/redmi_walkthrough.mp4")}
              muted
              style={{
                width: screenWidth,
                height: screenHeight,
                objectFit: "cover",
                display: "block",
              }}
            />
          </Sequence>

          {/* Clean Android slide-in transition for Settings screen */}
          {showSettings && (
            <div
              style={{
                position: "absolute",
                inset: 0,
                transform: `translateX(${(1 - settingsProgress) * 100}%)`,
                boxShadow: "-18px 0 40px rgba(0,0,0,0.5)",
              }}
            >
              <Img
                src={staticFile("assets/r_settings.png")}
                style={{
                  width: screenWidth,
                  height: screenHeight,
                  objectFit: "cover",
                  display: "block",
                }}
              />
            </div>
          )}

          {/* Double-ring tactile tap ripples */}
          {activeRipples.map((r, idx) => (
            <React.Fragment key={idx}>
              <div
                style={{
                  position: "absolute",
                  left: r.x * sx,
                  top: r.y * sy,
                  width: 24,
                  height: 24,
                  marginLeft: -12,
                  marginTop: -12,
                  borderRadius: "50%",
                  border: "3px solid rgba(255,188,137,0.96)",
                  background: "rgba(255,172,105,0.22)",
                  opacity: (1 - r.p) * 0.95,
                  transform: `scale(${0.65 + (1 - Math.pow(1 - r.p, 3)) * 3.1})`,
                  pointerEvents: "none",
                }}
              />
              <div
                style={{
                  position: "absolute",
                  left: r.x * sx,
                  top: r.y * sy,
                  width: 24,
                  height: 24,
                  marginLeft: -12,
                  marginTop: -12,
                  borderRadius: "50%",
                  border: "2px solid rgba(174,195,255,0.85)",
                  opacity: Math.max(0, 1 - r.p * 1.25) * 0.75,
                  transform: `scale(${0.5 + (1 - Math.pow(1 - r.p, 2)) * 4.4})`,
                  pointerEvents: "none",
                }}
              />
            </React.Fragment>
          ))}

          {/* Gliding fingertip cursor */}
          <div
            style={{
              position: "absolute",
              left: cursorX * sx,
              top: cursorY * sy,
              width: Math.round(screenWidth * 0.072),
              height: Math.round(screenWidth * 0.072),
              marginLeft: -Math.round(screenWidth * 0.036),
              marginTop: -Math.round(screenWidth * 0.036),
              borderRadius: "50%",
              background:
                "radial-gradient(circle, rgba(255,246,228,0.95) 0%, rgba(255,188,137,0.52) 55%, rgba(255,172,105,0) 100%)",
              border: "2px solid rgba(255,246,228,0.94)",
              boxShadow:
                "0 4px 16px rgba(0,0,0,0.55), 0 0 18px rgba(255,172,105,0.68)",
              opacity: cursorOp,
              transform: `scale(${cursorScale})`,
              pointerEvents: "none",
            }}
          />

          {/* Subtle glass sheen */}
          <div
            style={{
              position: "absolute",
              inset: 0,
              background:
                "linear-gradient(128deg, rgba(255,255,255,0.07) 0%, rgba(255,255,255,0) 32%, rgba(255,255,255,0) 80%, rgba(174,195,255,0.04) 100%)",
              pointerEvents: "none",
            }}
          />
        </div>
      </div>
    </div>
  );
};
