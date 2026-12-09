"use client";

import {
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  useSyncExternalStore,
} from "react";
import { usePathname, useSearchParams } from "next/navigation";
import { realAuth } from "@/api/auth/config";
import { getJson } from "@/api/auth/http";
import { useWt } from "@/providers/context";
import { Button } from "@/components/ui/Button";
import { RouteLink } from "@/components/ui/RouteLink";
import {
  ANALYTICS_ORIGIN,
  analyticsPage,
  type AnalyticsSettings,
} from "@/lib/analyticsPolicy";
import {
  analyticsConsent,
  ANALYTICS_CHOICE_EVENT,
  ANALYTICS_SETTINGS_EVENT,
} from "@/lib/analyticsConsent";
import { setAnalyticsEventSink } from "@/lib/analyticsEvents";
import {
  AnalyticsRuntime,
  clearAnalyticsCookies,
  setAnalyticsRuntime,
} from "@/lib/analyticsRuntime";

const subscribeChoice = (notify: () => void) =>
  analyticsConsent().subscribe(notify);
const currentChoice = () => analyticsConsent().snapshot();
const serverChoice = () => null;
const subscribeReady = () => () => {};
const clientReady = () => true;
const serverReady = () => false;

export function Analytics({
  settings,
  nonce,
}: {
  settings: AnalyticsSettings;
  nonce: string;
}) {
  const wt = useWt();
  const path = usePathname();
  const search = useSearchParams().toString();
  const choice = useSyncExternalStore(
    subscribeChoice,
    currentChoice,
    serverChoice,
  );
  const ready = useSyncExternalStore(subscribeReady, clientReady, serverReady);
  const [opened, setOpened] = useState(false);
  const [saveFailed, setSaveFailed] = useState(false);
  const instance = useRef<AnalyticsRuntime | null>(null);
  const anonymous = wt.me === null;
  const enabled =
    settings.enabled &&
    Boolean(
      settings.gaId ||
      (settings.clarityEnabled && settings.clarityId && anonymous),
    ) &&
    realAuth;
  const serviceId = /^\/services\/(\d+)$/.exec(path)?.[1];
  const verificationKey = `${serviceId ?? ""}|${search}|${wt.me?.id ?? "anonymous"}`;
  const [publicPage, setPublicPage] = useState<{
    key: string;
    allowed: boolean;
  } | null>(null);
  const knownPublic = Boolean(serviceId && wt.svc(serviceId)?.pub === "public");
  useEffect(() => {
    if (
      !enabled ||
      !serviceId ||
      !knownPublic ||
      !wt.sessionReady ||
      !wt.analyticsSessionVerified ||
      wt.me?.role === "ADMIN"
    )
      return;
    const controller = new AbortController();
    getJson<{ id: string; visibility: string }>(
      `/api/services/${serviceId}`,
      controller.signal,
    ).then(
      (value) => {
        if (!controller.signal.aborted)
          setPublicPage({
            key: verificationKey,
            allowed: value?.id === serviceId && value?.visibility === "PUBLIC",
          });
      },
      () => {
        if (!controller.signal.aborted)
          setPublicPage({ key: verificationKey, allowed: false });
      },
    );
    return () => controller.abort();
  }, [
    enabled,
    serviceId,
    knownPublic,
    wt.sessionReady,
    wt.analyticsSessionVerified,
    wt.me?.role,
    verificationKey,
  ]);
  const eligible =
    enabled &&
    wt.sessionReady &&
    wt.analyticsSessionVerified &&
    (wt.me === null || wt.me?.role === "USER") &&
    analyticsPage(path) !== null &&
    (!serviceId ||
      (knownPublic &&
        publicPage?.key === verificationKey &&
        publicPage.allowed));

  useEffect(() => {
    if (!enabled) return;
    const store = analyticsConsent();
    const disconnect = store.connect();
    const stop = () => {
      instance.current?.stop();
      setAnalyticsRuntime(null);
      setAnalyticsEventSink(null);
    };
    const choiceChanged = () => {
      if (store.snapshot() !== "granted" || !store.canCollect()) {
        stop();
        if (store.snapshot() === "denied")
          clearAnalyticsCookies(window, document);
      }
    };
    const open = () => setOpened(true);
    const hide = () => {
      stop();
      store.endDocumentGrant();
    };
    const restore = (event: PageTransitionEvent) => {
      if (event.persisted) hide();
    };
    // No vendor runs in this document. These stop the old child before browser History handlers.
    const history = window.history;
    const previousPush = history?.pushState;
    const previousReplace = history?.replaceState;
    const wrap = (original: History["pushState"]): History["pushState"] =>
      function (this: History, data, unused, url) {
        if (
          url != null &&
          new URL(url, window.location.href).href !== window.location.href
        )
          stop();
        return original.call(this, data, unused, url);
      };
    const push = previousPush && wrap(previousPush);
    const replace = previousReplace && wrap(previousReplace);
    if (history && push && replace) {
      history.pushState = push;
      history.replaceState = replace;
    }
    window.addEventListener("popstate", stop, true);
    window.addEventListener("hashchange", stop, true);
    window.addEventListener("pagehide", hide);
    window.addEventListener("pageshow", restore);
    window.addEventListener(ANALYTICS_CHOICE_EVENT, choiceChanged);
    window.addEventListener(ANALYTICS_SETTINGS_EVENT, open);
    choiceChanged();
    return () => {
      disconnect();
      stop();
      if (history?.pushState === push && previousPush)
        history.pushState = previousPush;
      if (history?.replaceState === replace && previousReplace)
        history.replaceState = previousReplace;
      window.removeEventListener("popstate", stop, true);
      window.removeEventListener("hashchange", stop, true);
      window.removeEventListener("pagehide", hide);
      window.removeEventListener("pageshow", restore);
      window.removeEventListener(ANALYTICS_CHOICE_EVENT, choiceChanged);
      window.removeEventListener(ANALYTICS_SETTINGS_EVENT, open);
    };
  }, [enabled]);

  useLayoutEffect(() => {
    if (
      !ready ||
      choice !== "granted" ||
      !eligible ||
      window.location.origin !== ANALYTICS_ORIGIN
    ) {
      instance.current?.stop();
      setAnalyticsRuntime(null);
      setAnalyticsEventSink(null);
      return;
    }
    const store = analyticsConsent();
    const runtime = new AnalyticsRuntime(
      settings,
      nonce,
      window,
      document,
      () => store.canCollect(),
      anonymous,
    );
    instance.current = runtime;
    setAnalyticsRuntime(runtime);
    setAnalyticsEventSink((event) => runtime.event(event));
    runtime.page(new URL(window.location.href));
    if (serviceId)
      runtime.event({
        name: "service_detail_viewed",
        params: { target_type: "service" },
      });
    return () => {
      runtime.stop();
      setAnalyticsRuntime(null);
      setAnalyticsEventSink(null);
    };
  }, [
    ready,
    choice,
    eligible,
    path,
    search,
    nonce,
    settings,
    serviceId,
    wt.me?.id,
    anonymous,
  ]);

  useEffect(() => {
    if (!eligible || choice !== "granted") return;
    const scroll = () => {
      const height = document.documentElement.scrollHeight;
      if (
        height > window.innerHeight &&
        (window.scrollY + window.innerHeight) / height >= 0.9
      )
        instance.current?.scroll(new URL(window.location.href));
    };
    window.addEventListener("scroll", scroll, { passive: true });
    return () => window.removeEventListener("scroll", scroll);
  }, [eligible, choice, path]);

  const choose = (next: "granted" | "denied") => {
    const saved = analyticsConsent().choose(next);
    if (next === "denied") {
      instance.current?.revoke();
      setAnalyticsRuntime(null);
      setAnalyticsEventSink(null);
      clearAnalyticsCookies(window, document);
    }
    setSaveFailed(!saved);
    setOpened(!saved);
  };

  if (
    !enabled ||
    !ready ||
    window.location.origin !== ANALYTICS_ORIGIN ||
    (!opened && (!eligible || choice !== null))
  )
    return null;
  return (
    <section
      aria-labelledby="analytics-consent-title"
      className="fixed inset-x-3 bottom-3 z-50 mx-auto max-h-[80dvh] max-w-2xl overflow-auto rounded-xl border border-border bg-card p-5 shadow-xl sm:p-6"
      data-clarity-mask="true"
    >
      <h2 id="analytics-consent-title" className="m-0 text-18 font-extrabold">
        선택적 이용 분석
      </h2>
      <p className="mt-3 mb-0 text-14 leading-relaxed text-ink">
        WEBTER를 개선하기 위해
        {settings.gaId ? " Google Analytics로 방문·이용 통계를 분석하고" : ""}
        {settings.clarityEnabled && settings.clarityId
          ? " Microsoft Clarity로 비회원의 공개 탐색 화면 이용을 마스킹해 분석해요."
          : " 이용 흐름을 확인해요."}
        허용하면 분석 쿠키를 사용할 수 있어요. 검색어와 작성 내용은 보내지
        않으며, 거부해도 모든 기본 기능을 이용할 수 있어요.
      </p>
      <p className="mt-2 mb-0 text-13 leading-relaxed text-muted">
        하단의 ‘분석 설정’에서 언제든 철회할 수 있어요. 새로고침하거나 새 탭에서
        열면 다시 허용을 받아요. 거부 선택은 브라우저에 저장해요.
        <RouteLink to="privacy" className="ml-2 font-semibold underline">
          개인정보 취급 방침
        </RouteLink>
      </p>
      {saveFailed && (
        <p role="status" className="mt-2 text-13">
          선택을 저장하지 못해 분석을 중단했어요. 브라우저 저장 설정을 확인한 뒤
          다시 선택해 주세요. 기본 기능은 계속 이용할 수 있어요.
        </p>
      )}
      <div className="mt-4 grid grid-cols-2 gap-3">
        <Button variant="outline" size="lg" onClick={() => choose("denied")}>
          거부
        </Button>
        <Button variant="outline" size="lg" onClick={() => choose("granted")}>
          허용
        </Button>
      </div>
      {opened && choice !== null && (
        <Button
          variant="text"
          className="mt-2"
          onClick={() => setOpened(false)}
        >
          닫기
        </Button>
      )}
    </section>
  );
}

export function AnalyticsSettingsButton({ enabled }: { enabled: boolean }) {
  const ready = useSyncExternalStore(subscribeReady, clientReady, serverReady);
  if (!enabled || !ready || window.location.origin !== ANALYTICS_ORIGIN)
    return null;
  return (
    <button
      type="button"
      className="font-semibold text-ink hover:underline"
      onClick={() => window.dispatchEvent(new Event(ANALYTICS_SETTINGS_EVENT))}
    >
      분석 설정
    </button>
  );
}
