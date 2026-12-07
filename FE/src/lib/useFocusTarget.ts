"use client";

import { useSearchParams } from "next/navigation";
import { useEffect } from "react";

/**
 * 주소의 `focus` 가 이 항목의 DOM id 와 같으면(알림·내 리뷰/댓글 목록에서 넘어온 경우) 화면 가운데로 스크롤하고
 * true 를 돌려준다. 호출한 쪽이 강조(노란 번쩍)를 입힌다.
 */
export function useFocusTarget(domId: string): boolean {
  const on = useSearchParams().get("focus") === domId;
  useEffect(() => {
    if (!on) return;
    const t = window.setTimeout(() => {
      document.getElementById(domId)?.scrollIntoView({
        behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches
          ? "auto"
          : "smooth",
        block: "center",
      });
    }, 120);
    return () => window.clearTimeout(t);
  }, [on, domId]);
  return on;
}
