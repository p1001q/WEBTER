/**
 * 화면을 맨 위로 부드럽게 올린다(메인 탭을 눌러 화면을 바꿀 때 위로 쫙 올라가며 전환되게).
 * 이미 맨 위면 아무것도 하지 않고, 동작 줄이기 설정이면 바로 올린다. 사용자가 휠·터치·키로 직접 스크롤하면 멈춘다.
 * 화면 전환 자체는 호출한 쪽이 `scroll: false` 로 해서 전환이 스크롤을 갑자기 리셋하지 않게 한다.
 */
let cancel: (() => void) | null = null;

const MIN_MS = 280;
const MAX_MS = 520;

export function scrollToTop(): void {
  cancel?.();
  const from = window.scrollY;
  if (from <= 0) return;
  if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
    window.scrollTo(0, 0);
    return;
  }
  // 멀수록 조금 더 길게(상한 있음)
  const ms = Math.min(MAX_MS, Math.max(MIN_MS, from / 6));
  const start = performance.now();
  let frame = 0;
  const stop = () => {
    cancelAnimationFrame(frame);
    for (const e of ["wheel", "touchstart", "keydown", "mousedown"])
      window.removeEventListener(e, stop);
    if (cancel === stop) cancel = null;
  };
  const tick = (now: number) => {
    const t = Math.min((now - start) / ms, 1);
    // easeOutCubic: 빠르게 올라가다 맨 위에서 부드럽게 멈춘다
    const eased = 1 - Math.pow(1 - t, 3);
    window.scrollTo(0, from * (1 - eased));
    if (t < 1) frame = requestAnimationFrame(tick);
    else stop();
  };
  for (const e of ["wheel", "touchstart", "keydown", "mousedown"])
    window.addEventListener(e, stop, { passive: true });
  cancel = stop;
  frame = requestAnimationFrame(tick);
}
