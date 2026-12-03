"use client";

import { useCallback, useEffect, useState, type SetStateAction } from "react";
import { trackAnalyticsEvent } from "@/lib/analyticsEvents";
import { FILTER_DEFAULT, type FilterState } from "@/domain/filter";
import { inListTransition } from "@/lib/listTransition";
import { useWt } from "@/providers/context";

/**
 * 목록 화면의 필터·패널 열림·모바일 전용 보기 상태. 보기 방식(카드/목록)은 앱 상태를 따른다.
 * `shared` 이면(기본) 필터를 앱 상태에 두어 급상승·인기·최신을 오가도 이어진다. 검색 화면은 자기 필터를 따로 쓴다.
 * 주소의 `cat` 이 있으면 그 용도만 고른 상태로 시작한다.
 * `base` 는 따로 쓰는(shared 가 아닌) 필터의 기본 상태다. 마이페이지는 운영 중지 서비스도 보이게 한다.
 */
export function useListState(
  initialCat?: string | null,
  opts: { filterOpen?: boolean; shared?: boolean; base?: FilterState } = {},
) {
  const wt = useWt();
  const shared = opts.shared ?? true;
  const base = shared ? FILTER_DEFAULT : (opts.base ?? FILTER_DEFAULT);
  const [local, setLocal] = useState<FilterState>({
    ...base,
    cats: initialCat ? [initialCat] : [],
  });
  const { setListFilter } = wt;
  useEffect(() => {
    if (shared && initialCat)
      setListFilter((prev) => ({ ...prev, cats: [initialCat] }));
  }, [shared, initialCat, setListFilter]);
  const f = shared ? wt.listFilter : local;
  const setFilter = shared ? setListFilter : setLocal;
  const setF = useCallback(
    (next: SetStateAction<FilterState>) => {
      const path = window.location.pathname;
      const list = path === "/" ? "home" : path.slice(1);
      trackAnalyticsEvent("filter_applied", { list_type: list });
      inListTransition(() => setFilter(next));
    },
    [setFilter],
  );
  const [open, setOpen] = useState(!!opts.filterOpen);
  const [mobileOnly, setMobileOnly] = useState(true);
  return {
    f,
    base,
    setF,
    open,
    setOpen,
    mobileOnly,
    setMobileOnly,
    view: wt.view,
    setView: wt.setView,
  };
}
export type ListState = ReturnType<typeof useListState>;
