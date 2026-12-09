"use client";

import { useId } from "react";
import {
  BODY_TO,
  EYE_L,
  EYE_R,
  HAIR,
  MOUTH_PATH,
  NUBI_VIEWBOX,
  TAIL_PATH,
} from "@/lib/nubi/shapes";

const RED = "#e5483a";
const EYE = "#cf7f00";

/**
 * 누비 그래픽. 몸·앞머리(W)·입(E)·꼬리(B)·눈을 따로 움직일 수 있게 부분마다 `data-part` 를 붙였다.
 * 모양은 로고 변신의 도착 윤곽과 같으며, 움직임은 `nubiRig` 가 속성으로 직접 바꾼다(렌더 없이).
 */
export function NubiFigure() {
  const uid = useId().replace(/:/g, "");
  const eye = (side: "l" | "r", c: { cx: number; cy: number; r: number }) => {
    const dir = side === "l" ? 1 : -1; // > 는 오른쪽, < 는 왼쪽을 가리킨다
    return (
      <g data-part={`eye-${side}`} transform={`translate(${c.cx} ${c.cy})`}>
        <ellipse data-part="dot" rx={c.r} ry={c.r} fill={EYE} />
        <path
          data-part="chevron"
          d={`M${-16 * dir} -24 L${14 * dir} 0 L${-16 * dir} 24`}
          fill="none"
          stroke={EYE}
          strokeWidth="13"
          strokeLinecap="round"
          strokeLinejoin="round"
          opacity="0"
        />
        <path
          data-part="dash"
          d="M-22 0 L22 0"
          fill="none"
          stroke={EYE}
          strokeWidth="13"
          strokeLinecap="round"
          opacity="0"
        />
      </g>
    );
  };
  return (
    <svg
      viewBox={NUBI_VIEWBOX}
      className="block size-full overflow-visible"
      aria-hidden="true"
      focusable="false"
      data-component="nubi-figure"
    >
      <defs>
        <radialGradient id={`${uid}b`} cx=".38" cy=".3" r=".8">
          <stop offset="0" stopColor="#ffe991" />
          <stop offset=".55" stopColor="#ffda66" />
          <stop offset="1" stopColor="#ffcd4d" />
        </radialGradient>
        <linearGradient id={`${uid}g`} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#f7b900" />
          <stop offset="1" stopColor="#edaa00" />
        </linearGradient>
        <linearGradient id={`${uid}m`} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#df8b00" />
          <stop offset="1" stopColor="#c97700" />
        </linearGradient>
      </defs>
      <g data-part="rig">
        <g data-part="tail">
          <path d={TAIL_PATH} fill={`url(#${uid}g)`} fillRule="evenodd" />
          <path
            data-part="heat"
            d={TAIL_PATH}
            fill={RED}
            fillRule="evenodd"
            opacity="0"
          />
        </g>
        <g data-part="body">
          <circle
            cx={BODY_TO.cx}
            cy={BODY_TO.cy}
            r={BODY_TO.r}
            fill={`url(#${uid}b)`}
          />
          <circle
            data-part="heat"
            cx={BODY_TO.cx}
            cy={BODY_TO.cy}
            r={BODY_TO.r}
            fill={RED}
            opacity="0"
          />
        </g>
        <g data-part="face">
          <path data-part="mouth" d={MOUTH_PATH} fill={`url(#${uid}m)`} />
          {/* 몸이 붉어지면 입이 잘 보이도록 위에 겹쳐 까맣게 만든다 */}
          <path
            data-part="mouth-ink"
            d={MOUTH_PATH}
            fill="#1a1210"
            opacity="0"
          />
          {eye("l", EYE_L)}
          {eye("r", EYE_R)}
        </g>
        <g data-part="hair">
          <path d={HAIR} fill={`url(#${uid}g)`} />
          <path data-part="heat" d={HAIR} fill={RED} opacity="0" />
        </g>
      </g>
    </svg>
  );
}
