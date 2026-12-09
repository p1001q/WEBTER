"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { getJson } from "@/api/auth/http";
import { realAuth } from "@/api/auth/config";
import {
  fetchSearchPage,
  type SearchSort,
  type ServiceSearchQuery,
} from "@/api/real/serviceSearchApi";
import type { CategoryId, Service } from "@/api/types";
import { FILTER_DEFAULT } from "@/domain/filter";
import { liveServices } from "@/lib/liveServices";
import { useWt } from "@/providers/context";

export type HomeKind = "trending" | "popular" | "latest";
export type HomeRankings = Record<HomeKind, Service[]>;

const SORT: Record<HomeKind, SearchSort> = {
  trending: "trend",
  popular: "pop",
  latest: "new",
};

interface Loaded {
  key: string;
  data?: HomeRankings;
  failed?: boolean;
}

/**
 * 홈의 급상승·인기(이번 달)·최신 상위 서비스. 실제 서버 연결에서는 전체 서비스를 받아 화면에서 정렬하지 않고
 * 서버가 사이드바에서 고른 용도·관심 카테고리 우선을 적용해 정렬한 첫 페이지를 받는다.
 * 목업이면 쓰지 않는다(undefined). 조건이 바뀌면 이전 요청의 결과는 버리고, 받는 동안은 status 가 loading 이다.
 */
export function useHomeRankings(cats: readonly string[]) {
  const wt = useWt();
  const { adoptServices } = wt;
  // adoptServices 는 렌더마다 새로 만들어진다. 효과의 의존 목록에 넣으면 서비스를 받아 상태가 바뀔 때마다 요청이 취소·재요청되는 반복이 생기므로 최신 함수를 ref 로 들고 쓴다
  const adopt = useRef(adoptServices);
  useEffect(() => {
    adopt.current = adoptServices;
  });
  const interests = wt.me?.interests;
  const catsKey = cats.join(",");
  const interestKey = (interests ?? []).join(",");
  const [state, setState] = useState<Loaded | null>(null);
  const key = `${catsKey}|${interestKey}|${wt.me?.id ?? ""}`;
  const queries = useMemo(
    () =>
      (Object.keys(SORT) as HomeKind[]).map(
        (kind): [HomeKind, ServiceSearchQuery] => [
          kind,
          {
            q: "",
            filter: { ...FILTER_DEFAULT, cats: cats as CategoryId[] },
            mobileOnly: false,
            sort: SORT[kind],
            period: kind === "popular" ? "m" : undefined,
            // 관심 카테고리 우선은 인기·급상승에만 쓴다(최신은 등록 순서 그대로)
            prefer:
              kind !== "latest" && interests?.length ? interests : undefined,
          },
        ],
      ),
    // cats·interests 는 배열이라 내용이 같아도 새로 만들어지므로 문자열 키로 비교한다
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [catsKey, interestKey],
  );
  useEffect(() => {
    if (!realAuth) return;
    const ctl = new AbortController();
    // 일시적인 실패(서버 재시작·네트워크 끊김)는 잠깐 뒤 두 번까지 다시 시도한다
    const load = () =>
      Promise.all(
        queries.map(async ([kind, q]) => {
          const page = await fetchSearchPage(q, 0, getJson, ctl.signal);
          adopt.current(page.direct, page.makers);
          return [kind, page.direct] as const;
        }),
      );
    const run = async () => {
      for (let attempt = 0; ; attempt++) {
        try {
          return await load();
        } catch (e) {
          if (ctl.signal.aborted || attempt >= 2) throw e;
          await new Promise((r) => setTimeout(r, 700 * (attempt + 1)));
          if (ctl.signal.aborted) throw e;
        }
      }
    };
    run().then(
      (entries) => {
        if (ctl.signal.aborted) return;
        setState({
          key,
          data: Object.fromEntries(entries) as unknown as HomeRankings,
        });
      },
      () => {
        // 이전에 받은 목록이 있으면 비우지 않고 그대로 보여 준다
        if (!ctl.signal.aborted)
          setState((prev) => ({ key, failed: true, data: prev?.data }));
      },
    );
    return () => ctl.abort();
  }, [queries, key]);
  const current = state?.key === key ? state : null;
  // 조건이 바뀌어 새로 받는 동안에는 이전 목록을 그대로 두어(스켈레톤으로 비우지 않아) 화면이 깜빡이지 않게 한다
  const received = current ? current.data : state?.data;
  const failed = !!current?.failed && !received;
  const svc = wt.svc;
  // 받아 둔 목록의 좋아요·저장 수는 전역 서비스 상태의 최신 값으로 보여 준다. svc 는 서비스가 바뀔 때만 바뀌므로 그때만 다시 만든다
  const data = useMemo(
    () =>
      received &&
      (Object.fromEntries(
        Object.entries(received).map(([kind, items]) => [
          kind,
          liveServices(items, svc),
        ]),
      ) as unknown as HomeRankings),
    [received, svc],
  );
  if (!realAuth) return undefined;
  return {
    status: failed ? "failed" : data ? "ready" : "loading",
    /** 새 조건의 결과를 받는 중이라 이전 목록을 보여 주고 있다 */
    refreshing: !current && !!data,
    data,
  } as const;
}
