"use client";

import { useCallback, useEffect, useState } from "react";
import {
  forgetKeyword,
  loadKeywords,
  recentKeywordsKey,
  rememberKeyword,
} from "@/lib/recentKeywords";
import { useWtSession } from "@/providers/context";

/** 로그인한 계정별 최근 검색어. 서버 렌더링과 어긋나지 않게 마운트한 뒤에 읽는다 */
export function useRecentKeywords() {
  const wt = useWtSession();
  const key = recentKeywordsKey(wt.me?.id);
  const [keywords, setKeywords] = useState<string[]>([]);
  useEffect(() => {
    // 마운트·계정이 바뀐 뒤에 저장소에서 읽는다
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setKeywords(loadKeywords(window.localStorage, key));
  }, [key]);
  const add = useCallback(
    (keyword: string) => {
      rememberKeyword(key, keyword);
      setKeywords(loadKeywords(window.localStorage, key));
    },
    [key],
  );
  const remove = useCallback(
    (keyword: string) => setKeywords(forgetKeyword(key, keyword)),
    [key],
  );
  return { keywords, add, remove, key };
}
