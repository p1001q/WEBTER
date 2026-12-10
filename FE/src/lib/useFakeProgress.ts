"use client";

import { useEffect, useState } from "react";

/**
 * 서버가 진행률을 알려 주지 않는 오래 걸리는 작업의 예상 진행률(0~100). 시작하면 빠르게 오르다가 90%쯤에서
 * 느려지고, 끝나면(active=false) 0으로 돌아간다. 실제 진행률이 아니라 예상 소요 시간(expectedMs)에 맞춘 추정이다.
 */
export function useFakeProgress(active: boolean, expectedMs: number): number {
  const [pct, setPct] = useState(0);
  useEffect(() => {
    if (!active) return;
    const start = performance.now();
    const tick = setInterval(() => {
      const t = (performance.now() - start) / expectedMs;
      setPct(Math.min(94, Math.round(94 * (1 - Math.exp(-t * 2.2)))));
    }, 200);
    return () => {
      clearInterval(tick);
      setPct(0);
    };
  }, [active, expectedMs]);
  return pct;
}
