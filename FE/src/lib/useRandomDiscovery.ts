"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { realAuth } from "@/api/auth/config";
import { fetchRandom } from "@/api/real/discoveryApi";
import {
  loadRecent,
  pickRandom,
  pushRecent,
  saveRecent,
  type RandomOptions,
  type RandomPick,
} from "@/domain/discovery";
import { useWt } from "@/providers/context";

/**
 * 랜덤 발견. 조건에 맞는 공개·운영 중 서비스 하나를 같은 확률로 고르고, 이 브라우저 세션에서 최근 발견한
 * 10개는 제외한다(소진되면 기록을 비우고 다시 시작). 기록은 sessionStorage 에만 두며 서버에 남기지 않고,
 * 랜덤 선정 자체는 조회·이용하기 집계가 아니다. 고른 서비스는 앱 상태에 더해 바로 상세로 갈 수 있게 한다.
 */
export function useRandomDiscovery() {
  const wt = useWt();
  const { adoptServices, publicServices } = wt;
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  /** 최신 요청 번호. 새 요청·조건 변경(cancel)·화면 이탈로 올라가면 이전 응답은 버린다 */
  const run = useRef(0);
  useEffect(
    () => () => {
      run.current += 1;
    },
    [],
  );
  const cancel = useCallback(() => {
    run.current += 1;
    setBusy(false);
  }, []);
  const discover = useCallback(
    async (opts: RandomOptions): Promise<RandomPick | null> => {
      const mine = ++run.current;
      setBusy(true);
      setFailed(false);
      try {
        const recent = loadRecent();
        let pick: RandomPick;
        if (realAuth) {
          const r = await fetchRandom(opts.cats, opts.mobileOnly, recent);
          if (r.service) adoptServices([r.service], r.makers);
          pick = {
            service: r.service,
            candidates: r.candidates,
            reset: r.reset,
          };
        } else {
          pick = pickRandom(publicServices, opts, recent);
        }
        // 오래된 요청이거나 화면을 떠났으면 결과를 쓰지 않는다(이동도 하지 않는다)
        if (run.current !== mine) return null;
        if (pick.service)
          saveRecent(
            pick.reset
              ? [pick.service.id]
              : pushRecent(recent, pick.service.id),
          );
        return pick;
      } catch {
        if (run.current === mine) setFailed(true);
        return null;
      } finally {
        if (run.current === mine) setBusy(false);
      }
    },
    [adoptServices, publicServices],
  );
  /** `discover` 는 오래된 요청이거나 화면을 떠난 뒤의 응답이면 null 을 돌려준다. `cancel` 은 진행 중인 요청 결과를 버린다 */
  return { discover, cancel, busy, failed };
}
