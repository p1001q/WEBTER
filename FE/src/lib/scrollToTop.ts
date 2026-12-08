/**
 * 화면을 맨 위로 부드럽게 올린 뒤 끝나면 resolve 한다(메인 탭을 누르면 위로 쫙 올라가고, 다 올라간 다음 화면이 전환되게).
 * 올라가는 시간은 거리와 거의 상관없이 짧게 잡아서, 아래쪽에 있을수록 더 빠르게 올라간다.
 * leadMs 를 주면 애니메이션이 끝나기 그만큼 전에 resolve 한다(화면 전환이 시작해서 그려지기까지 걸리는 시간을 가려 끝난 뒤의 텀을 줄인다. 올라가는 동작은 이어서 끝까지 간다).
 * 이미 맨 위면 바로 resolve 하고, 동작 줄이기 설정이면 애니메이션 없이 올린다. 사용자가 휠·터치·키로 직접 스크롤하면 멈추고 resolve 한다.
 */
let cancel: (() => void) | null = null;

/** 가까우면 0.26초, 아주 멀어도 0.41초 안에 올라간다(멀수록 속도가 빨라진다) */
const duration = (from: number) => 260 + Math.min(from, 6000) / 40;

export function scrollToTop(leadMs = 0): Promise<void> {
  cancel?.();
  const from = window.scrollY;
  if (from <= 0) return Promise.resolve();
  if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
    window.scrollTo(0, 0);
    return Promise.resolve();
  }
  const ms = duration(from);
  const start = performance.now();
  return new Promise((resolve) => {
    let frame = 0;
    // 너무 일찍 resolve 하지 않게 전체 시간의 절반까지만 앞당긴다
    const early = Math.max(ms - Math.min(leadMs, ms / 2), 0);
    let released = false;
    const release = () => {
      if (released) return;
      released = true;
      resolve();
    };
    const stop = () => {
      cancelAnimationFrame(frame);
      for (const e of ["wheel", "touchstart", "keydown", "mousedown"])
        window.removeEventListener(e, stop);
      if (cancel === stop) cancel = null;
      release();
    };
    const tick = (now: number) => {
      const t = Math.min((now - start) / ms, 1);
      // easeOutCubic: 빠르게 올라가다 맨 위에서 부드럽게 멈춘다
      const eased = 1 - Math.pow(1 - t, 3);
      window.scrollTo(0, from * (1 - eased));
      if (now - start >= early) release();
      if (t < 1) frame = requestAnimationFrame(tick);
      else stop();
    };
    for (const e of ["wheel", "touchstart", "keydown", "mousedown"])
      window.addEventListener(e, stop, { passive: true });
    cancel = stop;
    frame = requestAnimationFrame(tick);
  });
}
