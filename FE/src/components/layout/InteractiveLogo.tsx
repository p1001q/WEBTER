"use client";

import { usePathname } from "next/navigation";
import { useEffect, useId, useRef } from "react";
import { attachLogo } from "@/lib/logoController";
import { nubiStore } from "@/lib/nubi/singleton";
import { useWt } from "@/providers/context";
import {
  LOGO_COLORS,
  LOGO_LETTERS,
  LOGO_VIEWBOX,
  letterCenter,
  loopsPath,
} from "@/lib/logoShapes";

/**
 * 호버하면 글자가 돌고 마침표를 누르면 누비가 되는 WEBTER. 로고.
 * 공통 로고 이미지와 같은 윤곽·색·비율의 SVG이며, 크기는 글자 크기(1em 높이)를 따른다.
 */
export function InteractiveLogo() {
  const ref = useRef<SVGSVGElement>(null);
  const uid = useId().replace(/:/g, "");
  const wt = useWt();
  const onHome = usePathname() === "/";
  const memberId = wt.sessionReady ? (wt.me?.id ?? null) : undefined;
  // 최신 값을 핸들러가 읽도록 ref 로 둔다(로고는 한 번만 붙인다)
  const live = useRef({ member: false, onHome });
  useEffect(() => {
    live.current = { member: !!memberId, onHome };
  }, [memberId, onHome]);
  // 이 탭의 누비 상태를 로그인 회원에 맞춘다. 로그아웃하면 대화·위치·숨김 상태를 비운다
  useEffect(() => {
    if (memberId !== undefined) nubiStore.bind(memberId);
  }, [memberId]);
  useEffect(
    () =>
      ref.current
        ? attachLogo(ref.current, {
            // 회원이 홈에서, 누비를 숨겨 둔 때에만 부를 수 있다(중복 호출 없음)
            canSummon: () =>
              live.current.member &&
              live.current.onHome &&
              nubiStore.getState().hidden,
            onSummon: (rect) => nubiStore.summon(rect, live.current.onHome),
            restoreAt: () => nubiStore.getState().restoreAt,
            clearRestore: () => nubiStore.setRestoreAt(null),
          })
        : undefined,
    [],
  );
  return (
    <svg
      ref={ref}
      viewBox={LOGO_VIEWBOX}
      className="h-[1em] w-auto overflow-visible"
      aria-hidden="true"
      focusable="false"
      data-component="interactive-logo"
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
      {/* 누비 꼬리·몸은 글자 뒤, 앞머리·입은 글자 위 */}
      <path
        data-morph="2"
        fill={`url(#${uid}g)`}
        fillRule="evenodd"
        opacity="0"
      />
      <circle
        data-body
        cx="1962"
        cy="491"
        r="44"
        fill={`url(#${uid}b)`}
        opacity="0"
      />
      {LOGO_LETTERS.slice(0, 6).map((l, i) => {
        const [cx, cy] = letterCenter(l);
        return (
          <g key={i} data-letter={i} transform={`translate(${cx} ${cy})`}>
            <path
              data-face={i}
              d={loopsPath(l.loops, cx, cy)}
              fill={LOGO_COLORS[i].face}
              fillRule="evenodd"
            />
          </g>
        );
      })}
      <path
        data-dot
        d={loopsPath(LOGO_LETTERS[6].loops)}
        fill={LOGO_COLORS[6].face}
      />
      <path
        data-morph="0"
        fill={`url(#${uid}g)`}
        fillRule="evenodd"
        opacity="0"
      />
      <path
        data-morph="1"
        fill={`url(#${uid}m)`}
        fillRule="evenodd"
        opacity="0"
      />
      <g fill="#cf7f00">
        <ellipse data-eye="l" cx="454" cy="335" rx="17" ry="17" opacity="0" />
        <ellipse data-eye="r" cx="707" cy="335" rx="17" ry="17" opacity="0" />
      </g>
      {/* 입력을 받는 투명 영역. 회전 중에도 같은 자리에 있어 진입 판정이 흔들리지 않는다 */}
      {LOGO_LETTERS.map((l, i) => (
        <path
          key={i}
          data-hit={i}
          d={loopsPath(l.loops)}
          fill="transparent"
          fillRule="evenodd"
        />
      ))}
    </svg>
  );
}
