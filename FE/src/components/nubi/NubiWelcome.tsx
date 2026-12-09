"use client";

import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { NubiFigure } from "./NubiFigure";

const SEEN = "webter:nubi:welcomed";
const LINES = [
  "안녕하세요! 웹터에 오신 걸 환영해요!",
  "웹터에 대해 궁금한 점이 있으면 절 눌러주세요!",
  "그럼, 즐거운 서핑 시간 되시길!",
];
const STEP_MS = 1500;

/** 처음 방문한 브라우저에서 한 번만, 화면 가운데에서 누비가 인사하고 사라진다(이후 누비는 평소 자리에 있다) */
export function NubiWelcome() {
  const [step, setStep] = useState<number | null>(null);
  useEffect(() => {
    try {
      if (localStorage.getItem(SEEN)) return;
      localStorage.setItem(SEEN, "1");
    } catch {
      return;
    }
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const start = setTimeout(() => setStep(0), 600);
    return () => clearTimeout(start);
  }, []);
  useEffect(() => {
    if (step === null) return;
    const t = setTimeout(
      () => setStep((s) => (s === null ? null : s + 1)),
      STEP_MS,
    );
    return () => clearTimeout(t);
  }, [step]);
  if (step === null || step > LINES.length) return null;
  return createPortal(
    <div
      className="pointer-events-none fixed inset-0 z-[60] grid place-items-center"
      aria-live="polite"
    >
      <div className="flex animate-pop flex-col items-center gap-3">
        <div className="nubi-bob size-[120px]">
          <NubiFigure />
        </div>
        <div className="grid max-w-[320px] gap-1 rounded-[14px] border border-border bg-shell px-4 py-3 text-center text-15 font-semibold shadow-[0_6px_22px_rgba(36,36,36,.12)]">
          {LINES.slice(0, Math.min(step + 1, LINES.length)).map((l) => (
            <span key={l}>{l}</span>
          ))}
        </div>
      </div>
    </div>,
    document.body,
  );
}
