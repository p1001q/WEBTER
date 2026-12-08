"use client";

import { useEffect, useRef, useSyncExternalStore } from "react";
import { usePathname } from "next/navigation";
import { realAuth } from "@/api/auth/config";
import { postJsonKeepalive, setAnalyticsLink, warmCsrf } from "@/api/auth/http";
import { useWtSession } from "@/providers/context";
import { Button } from "@/components/ui/Button";
import {
  classifyReferrer,
  OwnAnalytics,
  pathSource,
  type OwnEvent,
} from "@/lib/ownAnalytics";

export const OWN_ANALYTICS_ENABLED =
  process.env.NEXT_PUBLIC_FIRST_PARTY_ANALYTICS_ENABLED === "true";

let instance: OwnAnalytics | null = null;
export function ownAnalytics(): OwnAnalytics {
  return (instance ??= new OwnAnalytics({
    storage: window.localStorage,
    now: () => Date.now(),
    uuid: () => crypto.randomUUID(),
    send: (body) => postJsonKeepalive("/api/analytics/events", body),
    setTimer: (fn, ms) => window.setTimeout(fn, ms),
    clearTimer: (t) => window.clearTimeout(t as number),
  }));
}

/** 허용 상태에서만 이벤트를 쌓는다. 기능이 꺼져 있거나 목업이면 아무 일도 하지 않는다. */
export function ownTrack(event: OwnEvent) {
  if (!OWN_ANALYTICS_ENABLED || !realAuth || typeof window === "undefined")
    return;
  ownAnalytics().track(event);
}

const noop = () => () => {};
const server = () => null;

/** 선택 동의 안내와 유입 정보 관리. 외부 운영 분석 동의와 별개다. */
export function OwnAnalyticsHost() {
  const path = usePathname();
  const wt = useWtSession();
  const memberConsent = wt.me?.analyticsConsent === true;
  const active = OWN_ANALYTICS_ENABLED && realAuth;
  const choice = useSyncExternalStore(
    active && typeof window !== "undefined" ? ownAnalytics().subscribe : noop,
    active && typeof window !== "undefined" ? ownAnalytics().snapshot : server,
    server,
  );
  const first = useRef(true);
  const previousPath = useRef<string | null>(null);
  useEffect(() => {
    if (!active) return;
    const store = ownAnalytics();
    if (first.current) {
      first.current = false;
      const entry = classifyReferrer(
        document.referrer,
        location.hostname,
        location.search,
      );
      store.setSources(entry, entry);
    } else if (previousPath.current) {
      store.setPrevious(pathSource(previousPath.current));
    }
    previousPath.current = path;
  }, [active, path]);
  useEffect(() => {
    // 가입 때나 계정 설정에서 동의한 회원은 이 문서에서도 허용 상태로 둔다(철회는 계정 설정에서)
    if (!active || !memberConsent) return;
    const store = ownAnalytics();
    if (store.snapshot() !== "granted") store.choose("granted");
  }, [active, memberConsent]);
  useEffect(() => {
    // 허용된 동안에만 공식 이벤트·반응 요청에 분석 세션 연결 정보를 싣는다(동의 전에는 식별값을 만들지 않는다)
    if (!active || choice !== "granted") return;
    const store = ownAnalytics();
    setAnalyticsLink(
      () => store.link(),
      (res) => store.resetIfRejected(res),
    );
    return () => setAnalyticsLink(null);
  }, [active, choice]);
  useEffect(() => {
    // 허용된 동안에만 토큰을 미리 받아 둔다(화면을 떠날 때 바로 보내기 위해)
    if (active && choice === "granted") warmCsrf();
  }, [active, choice, path]);
  useEffect(() => {
    if (!active) return;
    const store = ownAnalytics();
    const hide = () => {
      if (document.visibilityState === "hidden") void store.flush();
    };
    document.addEventListener("visibilitychange", hide);
    return () => document.removeEventListener("visibilitychange", hide);
  }, [active]);
  if (!active || choice !== null) return null;
  return (
    <div
      role="region"
      aria-label="자체 상세 분석 동의"
      className="fixed bottom-4 left-4 z-40 flex max-w-[360px] flex-col gap-2 rounded-lg border border-border bg-card p-4 text-13 shadow-lg"
    >
      <p className="m-0 font-semibold">제작자 성과 분석(선택)</p>
      <p className="m-0 text-muted">
        허용하면 이 브라우저를 식별하는 임의 값과 이용 흐름(노출·방문·공유
        유입)을 제작자 성과 분석에 사용해요. 거부해도 모든 기능을 그대로 쓸 수
        있어요.
      </p>
      <div className="flex gap-2">
        <Button size="sm" onClick={() => ownAnalytics().choose("granted")}>
          허용
        </Button>
        <Button
          size="sm"
          variant="ghost"
          onClick={() => ownAnalytics().choose("denied")}
        >
          거부
        </Button>
      </div>
    </div>
  );
}
