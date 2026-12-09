import { Suspense, type ReactNode } from "react";
import { OwnAnalyticsHost } from "@/components/analytics/OwnAnalytics";
import { Analytics } from "@/components/analytics/Analytics";
import { ANALYTICS_SETTINGS } from "@/lib/analyticsConfig";
import { ModalHost } from "@/components/modals/ModalHost";
import { AppBody } from "./AppBody";
import { Header } from "./Header";
import { InertWhenOverlay } from "./InertWhenOverlay";
import { MainNav } from "./MainNav";
import { NetworkBanner } from "./NetworkBanner";
import { ScrollDock } from "./ScrollDock";
import { Sidebar } from "./Sidebar";
import { ToastHost } from "./ToastHost";
import { DemoRemote } from "./DemoRemote";

/**
 * 헤더 · 본문 · 사이드바 · 모달 · 토스트로 이루어진 앱 셸. provider 안쪽에 둔다.
 * `shell` 은 전체 화면, `app` 은 사이드바를 제외한 본문의 반응형 기준이다.
 */
export function AppShell({
  children,
  analyticsNonce,
}: {
  children: ReactNode;
  analyticsNonce: string;
}) {
  return (
    <div className="relative min-h-screen @container/shell">
      <InertWhenOverlay>
        <div id="app-header" className="sticky top-0 z-30 @container/app">
          <Header />
        </div>
      </InertWhenOverlay>
      <AppBody>
        <Suspense
          fallback={
            <div
              aria-hidden="true"
              className="hidden h-[calc(100dvh-var(--spacing-header))] @min-[1180px]/shell:block"
            />
          }
        >
          <Sidebar />
        </Suspense>
        <div className="min-w-0 @container/app">
          <InertWhenOverlay>
            <NetworkBanner />
            <MainNav />
            {children}
          </InertWhenOverlay>
        </div>
      </AppBody>
      <ScrollDock />
      <ModalHost />
      <ToastHost />
      <DemoRemote />
      <Suspense fallback={null}>
        <Analytics settings={ANALYTICS_SETTINGS} nonce={analyticsNonce} />
      </Suspense>
      <OwnAnalyticsHost />
    </div>
  );
}
