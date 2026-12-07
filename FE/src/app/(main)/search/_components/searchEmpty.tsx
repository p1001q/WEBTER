"use client";

import { createContext, useContext, useEffect } from "react";
import { useDelayedLoading } from "@/lib/useDelayedLoading";

/** 회원·팀·컬렉션 탭이 함께 쓰는 "검색 중·결과 없음" 안내. 탭을 바꿔도 누비가 다시 그려지지 않게 SearchScreen 이 한 곳에서 그린다 */
export interface EmptyInfo {
  title: string;
  desc: string;
}

export const SEARCHING: EmptyInfo = { title: "검색하고 있어요…", desc: "" };

export const SearchEmptyContext = createContext<
  (info: EmptyInfo | null) => void
>(() => {});

/** 이 탭이 안내를 보여야 하면 info 를, 아니면 null 을 알린다. 탭이 사라지면 자동으로 지운다 */
export function useReportEmpty(info: EmptyInfo | null) {
  const report = useContext(SearchEmptyContext);
  const key = info ? `${info.title}\n${info.desc}` : "";
  useEffect(() => {
    report(info);
    return () => report(null);
    // key 가 같으면 info 도 같다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, report]);
}

/** 짧게 끝나는 검색에서는 "검색하고 있어요…"를 보이지 않고, 오래 걸릴 때만 보여 준다 */
export function useSearchingInfo(loading: boolean): EmptyInfo | null {
  return useDelayedLoading(loading) ? SEARCHING : null;
}
