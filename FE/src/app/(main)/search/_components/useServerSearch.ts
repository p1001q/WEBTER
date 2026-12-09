"use client";

import { useEffect, useMemo, useState } from "react";
import { getJson } from "@/api/auth/http";
import {
  appendResults,
  fetchSearchPage,
  hasMoreResults,
  startResults,
  type ServiceSearchPage,
  type ServiceSearchQuery,
  type ServiceSearchResults,
} from "@/api/real/serviceSearchApi";
import { liveServices } from "@/lib/liveServices";
import { useWt } from "@/providers/context";

interface Loaded {
  /** 이 결과를 받아 온 검색 조건 */
  key: string;
  results?: ServiceSearchResults;
  failed?: boolean;
  more?: "loading" | "failed";
}

/**
 * 서버 검색 결과. 검색어·필터·정렬이 바뀌면 이전 요청을 취소하고 처음부터 다시 받으며,
 * 그 사이에는 이전 조건의 결과를 보여 주지 않는다. 다음 결과는 `loadMore` 로 이어서 받는다.
 */
export function useServerSearch(query: ServiceSearchQuery, enabled = true) {
  const { adoptServices, svc } = useWt();
  const [state, setState] = useState<Loaded | null>(null);
  const [attempt, setAttempt] = useState(0);
  const key = useMemo(() => JSON.stringify(query), [query]);
  const [more, setMore] = useState<AbortController | null>(null);

  useEffect(() => {
    if (!enabled) return;
    const ctl = new AbortController();
    const adopt = (p: ServiceSearchPage) =>
      adoptServices([...p.direct, ...p.mapped], p.makers);
    fetchSearchPage(query, 0, getJson, ctl.signal).then(
      (p) => {
        if (ctl.signal.aborted) return;
        adopt(p);
        setState({ key, results: startResults(p) });
      },
      () => {
        if (!ctl.signal.aborted) setState({ key, failed: true });
      },
    );
    return () => {
      ctl.abort();
      // 같은 조건으로 돌아와도 이전 실행의 결과를 재사용하지 않는다(새 첫 페이지가 올 때까지 로딩)
      setState(null);
    };
    // 조건이 같으면(key) 다시 받지 않는다. 다시 시도하면 attempt 가 바뀐다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, attempt, enabled]);

  // 조건이 바뀌면 진행 중이던 「더 보기」도 취소한다
  useEffect(() => () => more?.abort(), [more, key]);

  const current = state?.key === key ? state : null;
  // 조건이 바뀌어 새로 받는 동안에는 이전 결과를 그대로 두어 스켈레톤으로 비우지 않는다(깜빡임 방지)
  const received = current ? current.results : state?.results;
  // 받아 둔 목록의 좋아요·저장 수는 전역 서비스 상태의 최신 값으로 보여 준다(누르면 바로 바뀐다)
  const results = useMemo(
    () =>
      received && {
        ...received,
        direct: liveServices(received.direct, svc),
        mapped: liveServices(received.mapped, svc),
      },
    [received, svc],
  );
  const loadMore = () => {
    if (!current || !received || current.more === "loading") return;
    const ctl = new AbortController();
    setMore(ctl);
    setState({ ...current, more: "loading" });
    fetchSearchPage(query, received.page + 1, getJson, ctl.signal).then(
      (p) => {
        if (ctl.signal.aborted) return;
        adoptServices([...p.direct, ...p.mapped], p.makers);
        setState((s) =>
          s?.key === key && s.results
            ? { key, results: appendResults(s.results, p) }
            : s,
        );
      },
      () => {
        if (ctl.signal.aborted) return;
        setState((s) => (s?.key === key ? { ...s, more: "failed" } : s));
      },
    );
  };
  return {
    status: current?.failed ? "failed" : results ? "ready" : "loading",
    results,
    hasMore: !!current && !!results && hasMoreResults(results),
    /** 새 조건의 결과를 받는 중이라 이전 결과를 보여 주고 있다 */
    refreshing: !current && !!results,
    more: current?.more,
    loadMore,
    retry: () => {
      setState(null);
      setAttempt((n) => n + 1);
    },
  } as const;
}
