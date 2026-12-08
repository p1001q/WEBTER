"use client";

import { useEffect, useRef } from "react";
import { Button } from "./Button";

/**
 * 목록 아래의 더 보기. `auto` 이면 버튼 대신 목록 끝에 닿을 때 자동으로 다음 쪽을 불러온다(무한 스크롤).
 * 목록을 안에서 스크롤하는 영역 안쪽 끝에 두면 그 영역의 끝에 닿았을 때 불러온다. 오류가 나면 다시 시도 버튼을 보인다.
 */
export function CursorListControls({
  label,
  error,
  hasMore,
  pending,
  loadMore,
  retry,
  auto = false,
}: {
  label: string;
  error?: Error;
  hasMore: boolean;
  pending: boolean;
  loadMore: () => void;
  retry: () => void;
  auto?: boolean;
}) {
  const end = useRef<HTMLDivElement>(null);
  const load = useRef(loadMore);
  useEffect(() => {
    load.current = loadMore;
  });
  useEffect(() => {
    const el = end.current;
    if (!auto || !el || !hasMore || pending || error) return;
    const io = new IntersectionObserver((entries) => {
      if (entries.some((e) => e.isIntersecting)) load.current();
    });
    io.observe(el);
    return () => io.disconnect();
  }, [auto, hasMore, pending, error]);
  if (!error && !hasMore) return null;
  return (
    <div className="flex flex-wrap items-center justify-center gap-3 py-4">
      {error ? (
        <>
          <p className="m-0 text-14 text-wine" role="alert">
            {error.message}
          </p>
          <Button size="sm" variant="ghost" onClick={retry} disabled={pending}>
            다시 시도
          </Button>
        </>
      ) : auto ? (
        <div ref={end} className="text-13 text-muted" role="status">
          {pending ? "불러오는 중…" : "\u00a0"}
        </div>
      ) : (
        <Button size="sm" variant="ghost" onClick={loadMore} disabled={pending}>
          {pending ? "불러오는 중…" : label}
        </Button>
      )}
    </div>
  );
}
