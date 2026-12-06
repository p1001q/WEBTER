"use client";

import { trackAnalyticsEvent } from "@/lib/analyticsEvents";
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import type { Service } from "@/api/types";
import { Icon } from "@/components/ui/Icon";
import { IconButton } from "@/components/ui/IconButton";
import { useScrollLock } from "@/lib/useScrollLock";
import { PreviewInner } from "./PreviewInner";
import { shotClass } from "./previewStyles";

const darkIconButton = "bg-white/8! text-white! hover:bg-white/18!";
const OPEN_MS = 300;
const CLOSE_MS = 240;

const reducedMotion = () =>
  window.matchMedia("(prefers-reduced-motion: reduce)").matches;

/** 상세 화면 미리보기 줄에서 i번째 이미지 상자. 열리고 닫힐 때 이 자리를 기준으로 움직인다 */
const originOf = (i: number) =>
  document.querySelector<HTMLElement>(
    `[data-component="gallery"] > button:nth-of-type(${i + 1})`,
  );

/**
 * 미리보기를 크게 보는 화면. 서비스 등록 화면의 이미지 확대(ImageZoom)와 같게,
 * 작은 상자에서 가운데로 커지며 열리고 닫으면 원래 상자 자리로 돌아간다.
 * ←/→ 로 넘기면 사진이 부드럽게 바뀌고 Esc 로 닫는다.
 */
export function Lightbox({
  s,
  index,
  onClose,
}: {
  s: Service;
  index?: number;
  onClose: () => void;
}) {
  useScrollLock();
  const [i, setI] = useState(index || 0);
  const n = s.previews?.count ?? 0;
  const port = s.previews?.ratio === "port";
  const recorded = useRef(false);
  const frame = useRef<HTMLDivElement>(null);
  const back = useRef<HTMLDivElement>(null);
  const ctl = useRef<HTMLDivElement>(null);
  const closing = useRef(false);
  useEffect(() => {
    if (recorded.current || s.pub !== "public" || n < 1) return;
    recorded.current = true;
    trackAnalyticsEvent("preview_image_expanded", {
      target_type: "service",
      image_position: (index || 0) + 1,
    });
  }, [s.pub, n, index]);
  /** 원래 상자 자리·크기에서 시작하는 변형 */
  const fromOrigin = (o: HTMLElement) => {
    const f = frame.current!.getBoundingClientRect();
    const r = o.getBoundingClientRect();
    return `translate(${r.left - f.left}px, ${r.top - f.top}px) scale(${r.width / f.width}, ${r.height / f.height})`;
  };
  // 열 때: 원래 상자에서 가운데로 커진다
  useLayoutEffect(() => {
    const o = originOf(index || 0);
    if (!o || !frame.current || reducedMotion()) return;
    frame.current.getAnimations().forEach((a) => a.cancel());
    frame.current.animate(
      [{ transform: fromOrigin(o) }, { transform: "none" }],
      { duration: OPEN_MS, easing: "cubic-bezier(0.2, 0.8, 0.2, 1)" },
    );
    const fade = [{ opacity: 0 }, { opacity: 1 }];
    back.current?.animate(fade, { duration: OPEN_MS, easing: "ease" });
    ctl.current?.animate(fade, { duration: OPEN_MS, easing: "ease" });
    // 처음 열 때만
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  // 보고 있는 이미지의 원래 상자는 숨겨 이미지가 떠오른 것처럼 보이게 한다
  useLayoutEffect(() => {
    const o = originOf(i);
    if (o) o.style.visibility = "hidden";
    return () => {
      if (o) o.style.visibility = "";
    };
  }, [i]);
  const close = () => {
    if (closing.current) return;
    closing.current = true;
    const o = originOf(i);
    const f = frame.current;
    if (!o || !f || reducedMotion()) {
      onClose();
      return;
    }
    // 열리는 중에 닫아도 지금 모습에서 이어서 돌아간다
    const start = getComputedStyle(f).transform;
    f.getAnimations().forEach((a) => a.cancel());
    const done = f.animate(
      [{ transform: start }, { transform: fromOrigin(o) }],
      {
        duration: CLOSE_MS,
        easing: "cubic-bezier(0.4, 0, 0.2, 1)",
        fill: "forwards",
      },
    );
    const fade = [{ opacity: 1 }, { opacity: 0 }];
    const opts = {
      duration: CLOSE_MS,
      easing: "ease",
      fill: "forwards",
    } as const;
    back.current?.animate(fade, opts);
    ctl.current?.animate(fade, opts);
    done.finished.then(onClose, onClose);
  };
  const keys = useRef({ close, n });
  useEffect(() => {
    keys.current = { close, n };
  });
  useEffect(() => {
    const h = (e: KeyboardEvent) => {
      const { close: c, n: count } = keys.current;
      if (e.key === "Escape") c();
      if (closing.current) return;
      if (e.key === "ArrowRight") setI((x) => (x + 1) % count);
      if (e.key === "ArrowLeft") setI((x) => (x - 1 + count) % count);
    };
    window.addEventListener("keydown", h);
    return () => window.removeEventListener("keydown", h);
  }, []);
  return (
    <div
      className="fixed inset-0 z-[65] flex flex-col items-center justify-center gap-4 px-18 py-14"
      role="dialog"
      data-lightbox
      aria-modal="true"
      aria-label={`${s.name} 미리보기 확대`}
      onClick={(e) => {
        // 이미지와 버튼이 아닌 곳을 누르면 닫는다
        if (!(e.target as Element).closest("[data-keep-open]")) close();
      }}
    >
      <div
        ref={back}
        className="absolute inset-0 bg-[rgb(20_20_20/0.92)]"
        aria-hidden="true"
      />
      {/* 화면에는 보이지 않지만 키보드·화면 낭독기로 닫을 수 있는 버튼 */}
      <button type="button" data-keep-open className="sr-only" onClick={close}>
        닫기
      </button>
      <div className="relative flex max-h-full w-[min(100%,1100px)] justify-center">
        <div
          ref={frame}
          data-keep-open
          className={shotClass(port)}
          style={{
            ...(port
              ? { width: "min(360px, 40vh)" }
              : { width: "min(100%, calc((100dvh - 200px) * 16 / 9))" }),
            transformOrigin: "0 0",
          }}
        >
          <div key={i} className="absolute inset-0 animate-fade">
            <PreviewInner
              s={s}
              i={i}
              sizes={port ? "360px" : "(max-width: 1100px) 100vw, 1100px"}
            />
          </div>
        </div>
      </div>
      <div
        ref={ctl}
        className="relative flex items-center gap-4 font-mono text-12 text-white"
      >
        <IconButton
          data-keep-open
          className={darkIconButton}
          aria-label="이전 이미지"
          onClick={() => setI((i - 1 + n) % n)}
        >
          <Icon name="chevLeft" />
        </IconButton>
        <span>
          {i + 1} / {n}
        </span>
        <IconButton
          data-keep-open
          className={darkIconButton}
          aria-label="다음 이미지"
          onClick={() => setI((i + 1) % n)}
        >
          <Icon name="chevRight" />
        </IconButton>
      </div>
    </div>
  );
}
