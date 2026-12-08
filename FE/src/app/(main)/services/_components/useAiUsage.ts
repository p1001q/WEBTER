"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { aiApi, type AiUsage } from "@/api/real/aiApi";

/**
 * 오늘 AI·진단 기능 사용 현황. 실서버 연결일 때만 한 번 받아 오고, 사용한 뒤에는 `reload` 로 다시 받는다.
 * 조회에 실패해도(기능 꺼짐·점검 등) 등록 화면은 그대로 쓰며, 이때는 null 이라 보조 기능 버튼을 그리지 않는다.
 * effect 의존 목록은 비어 있고 `reload` 는 렌더마다 바뀌지 않는다(요청이 되풀이되지 않는다).
 */
export function useAiUsage(enabled: boolean) {
  const [usage, setUsage] = useState<AiUsage | null>(null);
  const alive = useRef(true);
  const enabledRef = useRef(enabled);
  const reload = useCallback(() => {
    if (!enabledRef.current) return;
    aiApi.usage().then(
      (next) => {
        if (alive.current) setUsage(next);
      },
      () => {
        if (alive.current) setUsage(null);
      },
    );
  }, []);
  useEffect(() => {
    alive.current = true;
    reload();
    return () => {
      alive.current = false;
    };
  }, [reload]);
  return { usage, reload };
}
