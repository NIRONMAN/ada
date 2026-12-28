import React from "react";
import { Composition } from "remotion";
import { AdaDemo } from "./AdaDemo";
import { FPS, TOTAL_FRAMES } from "./timeline";

export const RemotionRoot: React.FC = () => {
  return (
    <>
      <Composition
        id="AdaDemoLandscape"
        component={AdaDemo}
        durationInFrames={TOTAL_FRAMES}
        fps={FPS}
        width={1920}
        height={1080}
        defaultProps={{ variant: "landscape" as const }}
      />
      <Composition
        id="AdaDemoVertical"
        component={AdaDemo}
        durationInFrames={TOTAL_FRAMES}
        fps={FPS}
        width={1080}
        height={1920}
        defaultProps={{ variant: "vertical" as const }}
      />
    </>
  );
};
