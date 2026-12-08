"use client";

import { useEffect, useState } from "react";
import { getJson } from "@/api/auth/http";
import { realAuth } from "@/api/auth/config";
import { ID_BY_CODE } from "@/api/real/codes";

interface Counts {
  total: number;
  byCategory: Record<string, number>;
}

/**
 * 사이드바의 용도별 서비스 수. 실제 서버 연결에서는 받아 둔 서비스 일부를 세지 않고 서버가 전체 공개 서비스로 센 값을 쓴다.
 * 목업이면 undefined 를 돌려주고, 아직 받지 못했거나 실패하면 null 이다(숫자를 비워 둔다).
 */
export function useCategoryCounts() {
  const [counts, setCounts] = useState<Counts | null>(null);
  useEffect(() => {
    if (!realAuth) return;
    const ctl = new AbortController();
    getJson<Counts>("/api/services/category-counts", ctl.signal).then(
      (c) => {
        if (!ctl.signal.aborted) setCounts(c);
      },
      () => {},
    );
    return () => ctl.abort();
  }, []);
  if (!realAuth) return undefined;
  return {
    count: (id: string): number | null => {
      if (!counts) return null;
      if (id === "all") return counts.total;
      const code = Object.keys(counts.byCategory).find(
        (c) => ID_BY_CODE[c] === id,
      );
      return code ? counts.byCategory[code] : 0;
    },
  };
}
