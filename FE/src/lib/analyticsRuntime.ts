import {
  ANALYTICS_ORIGIN,
  analyticsPage,
  analyticsEntryChannel,
  type AnalyticsSettings,
} from "./analyticsPolicy";
import { externalEvent, type ExternalEvent } from "./analyticsEvents";
import { ClarityRuntime } from "./clarityRuntime";

type FrameWindow = Window & {
  dataLayer?: unknown[];
  gtag?: (...args: unknown[]) => void;
  [key: `ga-disable-${string}`]: boolean;
};

/** GA는 격리 프레임, Clarity는 별도 동의·화면 제한·마스킹을 적용한 수명으로 관리한다. */
export class AnalyticsRuntime {
  private frame: HTMLIFrameElement | null = null;
  private initialized = false;
  private scrolled = false;
  private stopped = false;
  private pageKey = "";
  private safePage = "";
  private pending: ExternalEvent[] = [];
  private clarity: ClarityRuntime | null = null;

  constructor(
    private settings: AnalyticsSettings,
    private nonce: string,
    private win: Window,
    private doc: Document,
    private permitted: () => boolean = () => false,
    private anonymous = false,
  ) {}

  private allowed() {
    return (
      !this.stopped &&
      this.settings.enabled &&
      this.win.location.origin === ANALYTICS_ORIGIN &&
      this.win.location.href === this.pageKey &&
      this.permitted()
    );
  }

  page(url: URL) {
    const page = analyticsPage(url.pathname);
    if (!page || url.origin !== ANALYTICS_ORIGIN) return;
    this.pageKey = url.href;
    this.safePage = ANALYTICS_ORIGIN + page;
    if (!this.allowed() || this.frame) return;
    if (this.anonymous && !this.clarity) {
      this.clarity = new ClarityRuntime(this.settings, this.win, this.doc, () =>
        this.allowed(),
      );
      this.clarity.start(url);
    }
    if (!this.settings.gaId) return;
    const frame = this.doc.createElement("iframe");
    frame.id = "webter-analytics-frame";
    frame.title = "선택적 외부 분석";
    frame.hidden = true;
    frame.referrerPolicy = "no-referrer";
    frame.setAttribute("sandbox", "allow-scripts allow-same-origin");
    frame.src = "/analytics/ga-frame";
    frame.onload = () => {
      if (!this.allowed() || this.frame !== frame) return this.stop();
      this.initialized = true;
      this.send({
        kind: "init",
        entry_channel: analyticsEntryChannel(this.doc.referrer),
      });
      const pending = this.pending;
      this.pending = [];
      for (const event of pending) this.event(event);
    };
    this.frame = frame;
    this.doc.body.appendChild(frame);
    void this.nonce; // Frame has its own response nonce; do not reuse a parent nonce.
  }

  private send(data: Record<string, unknown>) {
    if (!this.allowed()) return this.stop();
    this.frame?.contentWindow?.postMessage(
      { ...data, page: this.safePage },
      ANALYTICS_ORIGIN,
    );
  }

  event(event: ExternalEvent) {
    if (!this.allowed()) {
      this.stop();
      return;
    }
    const safe = externalEvent(event.name, event.params);
    if (!safe) return;
    if (!this.initialized) {
      // Bounded, document-local queue. Never replay on another consent/page lifetime.
      if (this.pending.length < 20) this.pending.push(safe);
      return;
    }
    this.send({ kind: "event", ...safe });
  }

  scroll(_url: URL) {
    void _url;
    if (!this.allowed()) {
      this.stop();
      return;
    }
    if (!this.initialized || this.scrolled) return;
    this.scrolled = true;
    this.send({ kind: "scroll" });
  }

  stop() {
    if (this.stopped) return;
    this.stopped = true;
    this.clarity?.stop();
    this.clarity = null;
    this.pending = [];
    const frame = this.frame;
    this.frame = null;
    this.initialized = false;
    if (!frame) return;
    frame.onload = null;
    try {
      const child = frame.contentWindow as FrameWindow | null;
      if (child) {
        child[`ga-disable-${this.settings.gaId}`] = true;
        if (child.dataLayer) child.dataLayer.length = 0;
        child.gtag = () => {};
        // Tighten the old context BEFORE removing it, including its unload beacons.
        const policy = child.document.createElement("meta");
        policy.httpEquiv = "Content-Security-Policy";
        policy.content =
          "default-src 'none'; connect-src 'none'; img-src 'none'; script-src 'none'";
        child.document.head.appendChild(policy);
      }
    } catch {
      // A failed/blocked frame still gets removed; never stop the application's flow.
    }
    frame.remove();
  }

  revoke() {
    this.stop();
    clearAnalyticsCookies(this.win, this.doc);
  }

  needsDocumentNavigation(_target: URL) {
    void _target;
    // Vendor never shares the application's History/DOM; ordinary SPA navigation stays intact.
    return false;
  }
}

export function clearAnalyticsCookies(win: Window, doc: Document) {
  try {
    for (const part of doc.cookie.split(";")) {
      const name = part.split("=")[0].trim();
      if (!/^(_ga(?:_|$)|_clck$|_clsk$|webter_analytics_denied$)/.test(name))
        continue;
      const expire = `${name}=; Max-Age=0; Path=/; SameSite=Lax`;
      doc.cookie = expire;
      const labels = win.location.hostname.split(".");
      for (let index = 0; index < labels.length - 1; index++)
        doc.cookie = `${expire}; Domain=${labels.slice(index).join(".")}`;
    }
  } catch {
    // Cookie denial is not permission to resume collection.
  }
}

let runtime: AnalyticsRuntime | null = null;
export function setAnalyticsRuntime(value: AnalyticsRuntime | null) {
  runtime = value;
}
export function stopAnalyticsRuntime() {
  runtime?.stop();
  runtime = null;
}

/** Stop the old context BEFORE the router changes URL; the next eligible render creates a new one. */
export function analyticsNavigate(path: string, _replace = false): boolean {
  void _replace;
  if (typeof window !== "undefined" && runtime) {
    const target = new URL(path, window.location.href);
    if (target.href !== window.location.href) stopAnalyticsRuntime();
  }
  return false;
}
