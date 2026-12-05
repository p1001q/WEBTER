"use client";

import { trackAnalyticsEvent } from "@/lib/analyticsEvents";
import { useEffect, useRef, useState } from "react";
import type { Service } from "@/api/types";
import { Icon } from "@/components/ui/Icon";
import { IconButton } from "@/components/ui/IconButton";
import { useScrollLock } from "@/lib/useScrollLock";
import { PreviewInner } from "./PreviewInner";
import { shotClass } from "./previewStyles";

const darkIconButton = "bg-white/8! text-white! hover:bg-white/18!";

/** 미리보기를 크게 보는 화면. ←/→ 로 넘기고 Esc 로 닫는다 */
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
  useEffect(() => {
    if (recorded.current || s.pub !== "public" || n < 1) return;
    recorded.current = true;
    trackAnalyticsEvent("preview_image_expanded", {
      target_type: "service",
      image_position: (index || 0) + 1,
    });
  }, [s.pub, n, index]);
  useEffect(() => {
    const h = (e: KeyboardEvent) => {
      if (e.key === "Escape") onClose();
      if (e.key === "ArrowRight") setI((x) => (x + 1) % n);
      if (e.key === "ArrowLeft") setI((x) => (x - 1 + n) % n);
    };
    window.addEventListener("keydown", h);
    return () => window.removeEventListener("keydown", h);
  }, [n, onClose]);
  return (
    <div
      className="fixed inset-0 z-[65] flex animate-fade flex-col items-center justify-center gap-4 bg-[rgb(20_20_20/0.92)] px-18 py-14"
      role="dialog"
      data-lightbox
      aria-modal="true"
      aria-label={`${s.name} 미리보기 확대`}
      onClick={(e) => {
        // 이미지와 버튼이 아닌 곳을 누르면 닫는다
        if (!(e.target as Element).closest("[data-keep-open]")) onClose();
      }}
    >
      {/* 화면에는 보이지 않지만 키보드·화면 낭독기로 닫을 수 있는 버튼 */}
      <button
        type="button"
        data-keep-open
        className="sr-only"
        onClick={onClose}
      >
        닫기
      </button>
      <div className="flex max-h-full w-[min(100%,1100px)] animate-lightbox-in justify-center">
        <div
          data-keep-open
          className={shotClass(port)}
          style={
            port
              ? { width: "min(360px, 40vh)" }
              : { width: "min(100%, calc((100dvh - 200px) * 16 / 9))" }
          }
        >
          <PreviewInner
            s={s}
            i={i}
            sizes={port ? "360px" : "(max-width: 1100px) 100vw, 1100px"}
          />
        </div>
      </div>
      <div className="flex items-center gap-4 font-mono text-12 text-white">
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
