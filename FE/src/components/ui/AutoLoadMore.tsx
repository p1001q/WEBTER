"use client";

import { useEffect, useRef } from "react";
import { Button } from "./Button";

/**
 * 서비스 목록 끝의 무한 스크롤 자리. 목록 끝이 화면에 닿으면 다음 쪽을 자동으로 불러오고,
 * 실패하면 자동 반복 없이 다시 시도 버튼을 보인다.
 */
export function AutoLoadMore({
  state,
  onMore,
  failedText = "결과를 더 불러오지 못했어요.",
}: {
  /** idle: 더 받을 수 있음, loading: 받는 중, failed: 직전 요청 실패 */
  state: "idle" | "loading" | "failed";
  onMore: () => void;
  failedText?: string;
}) {
  const end = useRef<HTMLDivElement>(null);
  const latest = useRef(onMore);
  useEffect(() => {
    latest.current = onMore;
  });
  useEffect(() => {
    const el = end.current;
    if (!el || state !== "idle") return;
    const io = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) latest.current();
      },
      { rootMargin: "400px 0px" },
    );
    io.observe(el);
    return () => io.disconnect();
  }, [state]);
  return (
    <div
      ref={end}
      className="flex min-h-12 flex-col items-center justify-center gap-2 py-6 text-13 text-muted"
      data-component="auto-load-more"
    >
      {state === "failed" ? (
        <>
          <p className="m-0 text-text-2" role="alert">
            {failedText}
          </p>
          <Button size="sm" variant="ghost" onClick={onMore}>
            다시 시도
          </Button>
        </>
      ) : state === "loading" ? (
        <span role="status">불러오는 중…</span>
      ) : null}
    </div>
  );
}
