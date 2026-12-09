"use client";

import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { BODY_TO, NUBI_VIEWBOX } from "@/lib/nubi/shapes";
import { nubiStore } from "@/lib/nubi/singleton";
import { useWt } from "@/providers/context";
import { NubiFigure } from "./NubiFigure";

const FOREVER = "webter:nubi:welcome-off:";
const SESSION = "webter:nubi:welcomed";
const LINES = [
  "안녕하세요! 웹터에 오신 걸 환영해요!",
  "웹터에 대해 궁금한 점이 있으면 절 눌러주세요!",
  "그럼, 즐거운 서핑 시간 되시길!",
];
const STEP_MS = 3000;
const SIZE = 120;
// 이동하러 갈 때(몸 원 지름 SIZE 에서 시작) 누비의 실제 크기와 같게 인사하는 누비를 그린다
const [, , VIEW_W] = NUBI_VIEWBOX.split(" ").map(Number);
const FIGURE = Math.round((SIZE * VIEW_W) / (BODY_TO.r * 2));

/** 환영 인사가 떠 있는 동안 평소 누비를 가리라고 호스트에 알린다 */
export const NUBI_WELCOME_EVENT = "webter:nubi-welcome";

/**
 * 회원에게 보이는 누비 안내. 접속한 탭마다 한 번, 화면 가운데에서 누비가 인사한다(이때 평소 누비는 가려 둔다).
 * "다음부터 보지 않기"를 켜면 그 회원에게는 더 뜨지 않는다. 인사가 끝나면 평소 누비가 가운데에서 꿍실꿍실 제자리로 이동한다.
 */
export function NubiWelcome() {
  const wt = useWt();
  const userId = wt.me?.id;
  const [step, setStep] = useState<number | null>(null);
  const [never, setNever] = useState(false);
  const neverRef = useRef(false);
  useEffect(() => {
    neverRef.current = never;
  });

  useEffect(() => {
    if (!userId) return;
    // 주소에 ?nubiWelcome=1 을 붙이면 설정과 상관없이 다시 볼 수 있다
    const force = new URLSearchParams(location.search).has("nubiWelcome");
    try {
      if (!force && localStorage.getItem(FOREVER + userId)) return;
      if (!force && sessionStorage.getItem(SESSION + userId)) return;
    } catch {
      return;
    }
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const start = setTimeout(() => {
      try {
        sessionStorage.setItem(SESSION + userId, "1");
      } catch {
        // 기록하지 못해도 인사는 보여 준다
      }
      window.dispatchEvent(
        new CustomEvent(NUBI_WELCOME_EVENT, { detail: true }),
      );
      setStep(0);
    }, 800);
    return () => clearTimeout(start);
  }, [userId]);

  const close = () => {
    if (step === null) return;
    if (neverRef.current && userId) {
      try {
        localStorage.setItem(FOREVER + userId, "1");
      } catch {
        // 저장하지 못하면 다음에 다시 보인다
      }
    }
    setStep(null);
    window.dispatchEvent(
      new CustomEvent(NUBI_WELCOME_EVENT, { detail: false }),
    );
    // 평소 누비가 가운데에서 나와 제자리로 이동한다
    nubiStore.summon({
      x: window.innerWidth / 2 - SIZE / 2,
      y: window.innerHeight / 2 - SIZE / 2,
      width: SIZE,
      height: SIZE,
    });
  };

  // 말풍선이 3초마다 다음 줄로 넘어가고, 마지막 줄이 끝나면 닫히며 누비가 제자리로 이동한다
  useEffect(() => {
    if (step === null) return;
    const t = setTimeout(() => {
      if (step < LINES.length - 1) setStep(step + 1);
      else close();
    }, STEP_MS);
    return () => clearTimeout(t);
    // close 는 렌더마다 새로 만들어지므로 step 이 바뀔 때만 다시 건다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [step]);

  if (step === null) return null;
  return createPortal(
    <div
      className="fixed inset-0 z-[60] grid place-items-center bg-ink/10"
      role="dialog"
      aria-label="누비 환영 인사"
      aria-live="polite"
    >
      <div
        className="flex animate-pop cursor-pointer flex-col items-center gap-3"
        // 누르면 다음 말풍선으로 넘어가고, 마지막이면 닫는다
        onClick={() => (step < LINES.length - 1 ? setStep(step + 1) : close())}
      >
        {/* 말풍선이 바뀔 때마다 몸통이 꿍실 한다(key 가 바뀌어 모션이 다시 시작) */}
        <div
          key={step}
          className="nubi-bob"
          style={{ width: FIGURE, height: FIGURE }}
        >
          <NubiFigure />
        </div>
        <div className="relative max-w-[430px] rounded-[18px] border border-border bg-shell px-5 py-4 text-center text-[19px] font-semibold shadow-[0_6px_22px_rgba(36,36,36,.12)]">
          {/* 누비를 가리키는 말풍선 꼬리 */}
          <span
            aria-hidden="true"
            className="absolute -top-[9px] left-1/2 size-[18px] -translate-x-1/2 rotate-45 rounded-[4px] border-t border-l border-border bg-shell"
          />
          <span key={step} className="relative block animate-pop">
            {LINES[step]}
          </span>
        </div>
        <label
          className="flex cursor-pointer items-center justify-center gap-2 text-[15px] text-muted"
          onClick={(e) => e.stopPropagation()}
        >
          <input
            type="checkbox"
            checked={never}
            onChange={(e) => setNever(e.target.checked)}
          />
          다음부터 보지 않기
        </label>
      </div>
    </div>,
    document.body,
  );
}
