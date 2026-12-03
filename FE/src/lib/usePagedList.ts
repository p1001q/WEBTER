"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { toApiError, type ApiError } from "@/api/errors";
import type { Page } from "@/api/teamTypes";

interface Loaded<T> {
  key: string;
  items: T[];
  page: number;
  total: number;
  more?: "loading" | "failed";
  error?: ApiError;
}

/**
 * 페이지(0부터)로 나뉜 목록을 「더 보기」로 이어 받는다. 조건(`key`)이 바뀌면 이전 요청의 결과는 버리고 처음부터 다시 받는다.
 * 겹친 항목은 한 번만 둔다. `reload()`는 처음 페이지부터 다시 받는다.
 */
export function usePagedList<T extends { id: string }>(
  fetchPage: (page: number) => Promise<Page<T>>,
  key: string,
  /** 서버가 이미 받은 첫 페이지. 있으면 처음부터 이 값으로 그리고(서버 HTML 포함), 뒤이어 조용히 다시 받는다 */
  initial?: Page<T>,
) {
  const [state, setState] = useState<Loaded<T> | null>(
    initial
      ? { key, items: initial.items, page: 0, total: initial.total }
      : null,
  );
  const fetchRef = useRef(fetchPage);
  useEffect(() => {
    fetchRef.current = fetchPage;
  });
  const [attempt, setAttempt] = useState(0);
  const epoch = useRef(0);
  useEffect(() => {
    let alive = true;
    ++epoch.current;
    fetchRef.current(0).then(
      (p) =>
        alive && setState({ key, items: p.items, page: 0, total: p.total }),
      (e) =>
        alive &&
        setState({ key, items: [], page: 0, total: 0, error: toApiError(e) }),
    );
    return () => {
      alive = false;
    };
  }, [key, attempt]);
  const current = state?.key === key ? state : null;
  const loadMore = useCallback(() => {
    if (!current || current.error || current.more === "loading") return;
    const mine = epoch.current;
    const next = current.page + 1;
    setState({ ...current, more: "loading" });
    fetchRef.current(next).then(
      (p) => {
        if (epoch.current !== mine) return;
        setState((s) => {
          if (!s || s.key !== key) return s;
          const seen = new Set(s.items.map((i) => i.id));
          return {
            key,
            items: [...s.items, ...p.items.filter((i) => !seen.has(i.id))],
            page: next,
            total: p.total,
          };
        });
      },
      () => {
        if (epoch.current !== mine) return;
        setState((s) => (s && s.key === key ? { ...s, more: "failed" } : s));
      },
    );
  }, [current, key]);
  return {
    status: !current ? "loading" : current.error ? "error" : "ready",
    items: current?.items ?? [],
    total: current?.total ?? 0,
    error: current?.error,
    hasMore:
      !!current && !current.error && current.items.length < current.total,
    more: current?.more,
    loadMore,
    retry: () => {
      setState(null);
      setAttempt((n) => n + 1);
    },
    reload: () => setAttempt((n) => n + 1),
  } as const;
}
