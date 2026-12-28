import React from "react";

export const AdaLogo: React.FC<{ size?: number }> = ({ size = 64 }) => (
  <svg width={size} height={size} viewBox="0 0 64 64" fill="none">
    <path fill="#FFAC69" d="M15,32a17,17 0,1 1,34 0C36,40 26,21 15,32" />
    <path fill="#FEF6E4" d="M11,37C26,21 36,45 53,31C43,53 26,30 11,42Z" />
    <path fill="#97B4FF" d="M15,46C25,36 37,51 48,42C38,57 25,43 15,49Z" />
  </svg>
);

export const AdaLogoTile: React.FC<{
  tileSize?: number;
  logoSize?: number;
  radius?: number;
}> = ({ tileSize = 140, logoSize = 94, radius = 36 }) => (
  <div
    style={{
      width: tileSize,
      height: tileSize,
      borderRadius: radius,
      background: "linear-gradient(155deg, #244080 0%, #15254C 100%)",
      border: "1.5px solid rgba(174, 195, 255, 0.34)",
      display: "flex",
      alignItems: "center",
      justifyContent: "center",
      boxShadow:
        "0 30px 76px -18px rgba(0,0,0,0.78), inset 0 1px 0 rgba(255,255,255,0.22)",
    }}
  >
    <AdaLogo size={logoSize} />
  </div>
);
