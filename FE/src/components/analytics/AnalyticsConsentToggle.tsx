"use client";

import { useState, useSyncExternalStore } from "react";
import { realAuth } from "@/api/auth/config";
import { setAnalyticsConsent } from "@/api/auth/authApi";
import { Switch } from "@/components/ui/Switch";
import { useWtUi } from "@/providers/context";
import { OWN_ANALYTICS_ENABLED, ownAnalytics } from "./OwnAnalytics";

const none = () => () => {};

/** 계정 설정의 자체 상세 분석(선택) 동의 스위치. 외부 운영 분석 동의와는 별개다 */
export function AnalyticsConsentToggle() {
  const wt = useWtUi();
  const active = OWN_ANALYTICS_ENABLED && realAuth;
  const choice = useSyncExternalStore(
    active ? ownAnalytics().subscribe : none,
    active ? ownAnalytics().snapshot : () => null,
    () => null,
  );
  const [busy, setBusy] = useState(false);
  if (!active) return null;
  const change = async (next: boolean) => {
    if (busy) return;
    setBusy(true);
    try {
      await setAnalyticsConsent(next);
      ownAnalytics().choose(next ? "granted" : "denied");
      wt.toast(
        next
          ? "제작자 성과 분석을 허용했어요."
          : "제작자 성과 분석을 철회했어요.",
      );
    } catch {
      wt.toast("설정을 바꾸지 못했어요. 다시 시도해 주세요.", { err: true });
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="flex flex-col gap-2">
      <Switch
        on={choice === "granted"}
        disabled={busy}
        onChange={change}
        label="제작자 성과 분석(선택)"
        desc="허용하면 이 브라우저의 방문·노출·공유 유입을 제작자 성과 분석에 사용해요. 철회하면 연결된 기록의 식별 정보를 지워요. 외부 운영 분석(GA4·Clarity)과는 별개예요."
      />
    </div>
  );
}
