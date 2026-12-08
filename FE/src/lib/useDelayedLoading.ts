"use client";

import { useEffect, useRef, useState } from "react";

/**
 * 짧게 끝나는 로딩은 표시 없이 자연스럽게 넘기고, `delay` 이상 걸릴 때만 로딩을 보여 준다.
 * 일단 보이기 시작하면 깜빡이지 않도록 `minShow` 동안은 유지한다.
 */
export function useDelayedLoading(
  loading: boolean,
  delay = 220,
  minShow = 450,
) {
  const [visible, setVisible] = useState(false);
  const shownAt = useRef<number | null>(null);
  useEffect(() => {
    if (loading) {
      if (visible) return;
      const t = window.setTimeout(() => {
        shownAt.current = Date.now();
        setVisible(true);
      }, delay);
      return () => window.clearTimeout(t);
    }
    if (!visible) return;
    const left = minShow - (Date.now() - (shownAt.current ?? 0));
    const t = window.setTimeout(
      () => {
        shownAt.current = null;
        setVisible(false);
      },
      Math.max(0, left),
    );
    return () => window.clearTimeout(t);
  }, [loading, visible, delay, minShow]);
  return visible;
}
