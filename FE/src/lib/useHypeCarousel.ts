"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { getJson, postJson } from "@/api/auth/http";
import { realAuth } from "@/api/auth/config";
import type { CategoryId, Service } from "@/api/types";
import { CODE_BY_ID } from "@/api/real/codes";
import {
  toSearchPage,
  type ServiceSearchPage,
} from "@/api/real/serviceSearchApi";
import type { BackendServicePage } from "@/api/real/serviceApi";
import { liveServices } from "@/lib/liveServices";
import { useWt } from "@/providers/context";

interface HypeCarouselResponse {
  items: BackendServicePage["items"];
  /** 서비스 id → 하입 id */
  hypeIds: Record<string, number>;
  active: number;
}

export type HypeEventType = "IMPRESSION" | "DETAIL" | "LAUNCH";

/** 하입 노출·상세 이동·이용하기 클릭 집계(실패해도 화면에는 영향이 없다) */
export function sendHypeEvent(type: HypeEventType, hypeIds: number[]) {
  if (!realAuth || hypeIds.length === 0) return;
  postJson("/api/hype/events", { type, hypeIds }).catch(() => {});
}

/**
 * 홈 "간절한 공간" 탭의 하입 서비스. 서버가 고른 카테고리에 맞는 적격 활성 하입을 최대 10개 묶음으로 돌려준다.
 * 목업이면 쓰지 않는다(undefined). 조건이 바뀌면 이전 요청의 결과는 버린다.
 */
export function useHypeCarousel(cats: readonly string[]) {
  const wt = useWt();
  const { adoptServices } = wt;
  // adoptServices 는 렌더마다 새로 만들어진다. 의존 목록에 넣으면 요청이 되풀이되므로 최신 함수를 ref 로 들고 쓴다
  const adopt = useRef(adoptServices);
  useEffect(() => {
    adopt.current = adoptServices;
  });
  const catsKey = cats.join(",");
  const [state, setState] = useState<{
    key: string;
    items?: Service[];
    hypeIds?: Record<string, number>;
    failed?: boolean;
  } | null>(null);
  useEffect(() => {
    if (!realAuth) return;
    const ctl = new AbortController();
    const codes = catsKey
      ? catsKey.split(",").flatMap((c) => CODE_BY_ID[c as CategoryId] ?? [])
      : [];
    const query = codes.length
      ? `?category=${encodeURIComponent(codes.join(","))}`
      : "";
    getJson<HypeCarouselResponse>(
      `/api/hype/carousel${query}`,
      ctl.signal,
    ).then(
      (res) => {
        if (ctl.signal.aborted) return;
        const page: ServiceSearchPage = toSearchPage({
          items: res.items,
          page: 0,
          size: res.items.length,
          total: res.items.length,
          search: null,
        });
        adopt.current(page.direct, page.makers);
        setState({ key: catsKey, items: page.direct, hypeIds: res.hypeIds });
      },
      () => {
        if (!ctl.signal.aborted) setState({ key: catsKey, failed: true });
      },
    );
    return () => ctl.abort();
  }, [catsKey]);
  const current = state?.key === catsKey ? state : null;
  const svc = wt.svc;
  return useMemo(() => {
    if (!realAuth) return undefined;
    return {
      status: current?.failed ? "failed" : current?.items ? "ready" : "loading",
      // 받아 둔 목록의 좋아요·저장 수는 전역 서비스 상태의 최신 값으로 보여 준다
      items: liveServices(current?.items ?? [], svc),
      hypeIds: current?.hypeIds ?? {},
    } as const;
  }, [current, svc]);
}
