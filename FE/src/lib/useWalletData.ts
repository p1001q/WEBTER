"use client";

import { useCallback, useEffect, useState } from "react";
import { walletApi } from "@/api/real/walletApi";
import type {
  ChargeOrder,
  HypeMine,
  PassOverview,
  WalletOverview,
} from "@/api/walletTypes";
import { toApiError, type ApiError } from "@/api/errors";

export interface WalletData {
  overview: WalletOverview;
  orders: ChargeOrder[];
  passes: PassOverview | null;
  hypes: HypeMine[];
}

/**
 * 마이페이지 웹전 탭의 서버 데이터. reload 는 항상 같은 함수라 효과의 의존 목록에 넣어도 요청이 되풀이되지 않는다.
 * 테스트 계정 전용 목록(주문·이용권)은 승인된 계정일 때만 받는다.
 */
export function useWalletData() {
  const [data, setData] = useState<WalletData | null>(null);
  const [error, setError] = useState<ApiError | null>(null);
  const reload = useCallback(async () => {
    try {
      const overview = await walletApi.overview();
      const test = overview.wallet.testAccount;
      const [orders, passes, hypes] = await Promise.all([
        test ? walletApi.orders() : Promise.resolve([]),
        test ? walletApi.passes() : Promise.resolve(null),
        walletApi.myHypes(),
      ]);
      setData({ overview, orders, passes, hypes });
      setError(null);
    } catch (e) {
      setError(toApiError(e));
    }
  }, []);
  useEffect(() => {
    // 마운트 때 한 번 받는다
    // eslint-disable-next-line react-hooks/set-state-in-effect
    void reload();
  }, [reload]);
  return { data, error, reload };
}
