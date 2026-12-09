import { clarityPage, type AnalyticsSettings } from "./analyticsPolicy";

type Clarity = (typeof import("clarity-js"))["clarity"];
type Loader = () => Promise<{ clarity: Clarity }>;
export const CLARITY_ENDPOINT = "https://www.clarity.ms/collect";

/** 명시적 동의 이후에만 SDK를 읽고, SDK의 전송도 현재 문서의 동의·주소로 검증한다. */
export class ClarityRuntime {
  private sdk: Clarity | null = null;
  private stopped = false;
  private requested = false;
  private pageKey = "";
  private controller = new AbortController();

  constructor(
    private settings: AnalyticsSettings,
    private win: Window,
    private doc: Document,
    private permitted: () => boolean,
    private load: Loader = () => import("clarity-js"),
  ) {}

  private allowed() {
    return (
      !this.stopped &&
      this.settings.enabled &&
      this.settings.clarityEnabled === true &&
      /^[a-z0-9]{5,30}$/.test(this.settings.clarityId) &&
      this.win.location.href === this.pageKey &&
      clarityPage(new URL(this.win.location.href)) &&
      this.doc.body?.getAttribute("data-clarity-mask") === "true" &&
      this.permitted()
    );
  }

  start(url: URL) {
    if (this.requested || !clarityPage(url)) return;
    this.pageKey = url.href;
    // SDK가 원래 referrer를 읽으므로 개인 경로나 쿼리가 있는 유입에서는 시작하지 않는다.
    try {
      if (this.doc.referrer && !clarityPage(new URL(this.doc.referrer))) return;
    } catch {
      return;
    }
    if (!this.allowed()) return;
    this.requested = true;
    void this.load()
      .then(({ clarity }) => {
        // 동의 철회·이동 뒤 늦게 도착한 SDK는 실행하지 않는다.
        if (!this.allowed()) return;
        this.sdk = clarity;
        clarity.start({
          projectId: this.settings.clarityId,
          track: true,
          content: true,
          mask: ["body"],
          drop: [
            "header",
            "aside",
            "form",
            '[role="dialog"]',
            '[aria-modal="true"]',
          ],
          cookies: [],
          fraud: false,
          upload: (payload) => {
            // stop()의 마지막 flush와 지연된 업로드도 이 경로에서 차단한다.
            if (!this.allowed()) return;
            void this.win
              .fetch(CLARITY_ENDPOINT, {
                method: "POST",
                body: payload,
                credentials: "omit",
                referrerPolicy: "no-referrer",
                signal: this.controller.signal,
                keepalive: true,
              })
              .catch(() => {});
          },
        });
        clarity.consentv2({
          analytics_Storage: "granted",
          ad_Storage: "denied",
        });
      })
      .catch(() => this.stop());
  }

  stop() {
    if (this.stopped) return;
    this.stopped = true;
    this.controller.abort();
    try {
      this.sdk?.stop();
    } catch {
      // 외부 SDK의 중단 오류가 GA 중단이나 기본 화면 동작을 막지 않는다.
    } finally {
      this.sdk = null;
    }
  }
}
