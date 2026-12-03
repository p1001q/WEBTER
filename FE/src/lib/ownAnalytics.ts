/**
 * 자체 상세 분석(P0-5) 클라이언트. 외부 운영 분석(GA4·Clarity)과 별개의 선택 동의를 쓰며 서로 전환하지 않는다.
 * - 동의 전에는 방문자 식별값을 만들거나 읽지 않고 아무것도 보내지 않는다. 거부하면 식별값·세션·대기열을 지운다.
 * - 허용은 이 문서에서만 유효하다(새 문서·새로고침 뒤에는 다시 묻는다). 거부만 저장한다.
 * - 방문자 식별값은 허용 후에만 만들고 13개월이 지나면 새로 만든다. 세션은 활동 없이 30분이면 끝난다(주기 신호는 활동이 아니다).
 * - 서버가 꺼져 있으면(accepted=false) 보내도 저장되지 않는다. 이메일·URL·검색어 원문은 이벤트에 넣지 않는다.
 */
export type OwnTargetType = "SERVICE" | "COLLECTION" | "PROFILE" | "TEAM";
export type OwnEventType =
  | "service_impression"
  | "collection_viewed"
  | "profile_viewed"
  | "shared_content_viewed"
  | "share_link_copied"
  | "qr_downloaded"
  | "native_share_completed"
  | "profile_external_link_clicked"
  | "profile_email_copied"
  | "preview_image_impression"
  | "active_display_time_recorded"
  | "github_link_clicked";

export interface OwnEvent {
  type: OwnEventType;
  targetType: OwnTargetType;
  targetId: string;
  shareMethod?: "link" | "qr" | "native_share";
  durationMs?: number;
  imagePosition?: number;
  /** 공유 주소로 들어온 방문(shared_content_viewed)에서 캠페인 주소의 ID·경로. 둘 다 있을 때만 보낸다. */
  campaignId?: number;
  campaignPath?: "link" | "qr";
}

/** 서버가 저장하지 않고 알려 주는 처리 상태 중, 이 브라우저의 세션을 새로 시작해야 하는 경우 */
export const RESET_STATUSES = [
  "session_conflict",
  "session_revoked",
  "consent_revoked",
];

export const DENIAL_KEY = "webter.own-analytics.denied";
export const VISITOR_KEY = "webter.own-analytics.visitor";
export const SESSION_KEY = "webter.own-analytics.session";
export const SESSION_IDLE_MS = 30 * 60 * 1000;
export const VISITOR_TTL_MS = 395 * 24 * 60 * 60 * 1000;
const BATCH = 20;
const FLUSH_MS = 5000;

export type OwnChoice = "granted" | "denied" | null;

/** 리퍼러 호스트를 유입 채널로 분류한다. 알 수 없으면 external, 없으면 direct. 전체 URL은 남기지 않는다. */
export function classifyReferrer(referrer: string, ownHost: string): string {
  if (!referrer) return "direct";
  let host: string;
  try {
    host = new URL(referrer).hostname.toLowerCase();
  } catch {
    return "direct";
  }
  if (host === ownHost.toLowerCase()) return "direct";
  const is = (d: string) => host === d || host.endsWith(`.${d}`);
  if (is("google.com") || is("google.co.kr")) return "google";
  if (is("naver.com")) return "naver";
  if (is("instagram.com")) return "instagram";
  if (is("youtube.com") || is("youtu.be")) return "youtube";
  if (is("x.com") || is("twitter.com") || is("t.co")) return "x";
  if (is("kakao.com") || is("kakaocorp.com") || is("line.me"))
    return "messenger";
  return "external";
}

/** 현재 경로를 내부 화면 종류(직전 유입 후보)로 분류한다. */
export function pathSource(path: string): string {
  if (path === "/" || path === "/home") return "home";
  if (path.startsWith("/search")) return "search";
  if (path.startsWith("/collections")) return "collection";
  if (path.startsWith("/users")) return "profile";
  if (path.startsWith("/teams")) return "team";
  if (path.startsWith("/services")) return "similar";
  return "direct";
}

interface Deps {
  storage: Pick<Storage, "getItem" | "setItem" | "removeItem">;
  now: () => number;
  uuid: () => string;
  send: (body: unknown) => Promise<unknown>;
  setTimer: (fn: () => void, ms: number) => unknown;
  clearTimer: (t: unknown) => void;
}

export class OwnAnalytics {
  private choice: OwnChoice = null;
  private listeners = new Set<() => void>();
  private queue: Record<string, unknown>[] = [];
  private timer: unknown = null;
  private sourceInfo = { entry: "direct", previous: "direct" };

  constructor(private deps: Deps) {
    try {
      if (deps.storage.getItem(DENIAL_KEY) === "denied") this.choice = "denied";
    } catch {
      this.choice = "denied";
    }
  }

  snapshot = () => this.choice;
  subscribe = (notify: () => void) => {
    this.listeners.add(notify);
    return () => this.listeners.delete(notify);
  };
  private notify() {
    for (const l of this.listeners) l();
  }

  /** 문서가 시작될 때 한 번 유입 채널을 알린다. 세션이 새로 시작될 때만 최초 유입으로 쓴다. */
  setSources(entry: string, previous: string) {
    this.sourceInfo = { entry, previous };
  }
  setPrevious(previous: string) {
    this.sourceInfo = { ...this.sourceInfo, previous };
  }

  choose(next: "granted" | "denied") {
    if (next === "granted") {
      this.choice = "granted";
      try {
        this.deps.storage.removeItem(DENIAL_KEY);
      } catch {
        // 거부 기록을 지우지 못하면 다음 문서에서 다시 거부 상태가 된다.
      }
    } else {
      // 먼저 전송을 멈추고 식별값·세션·대기열을 지운다.
      this.choice = "denied";
      this.queue = [];
      this.clearPending();
      try {
        this.deps.storage.setItem(DENIAL_KEY, "denied");
        this.deps.storage.removeItem(VISITOR_KEY);
        this.deps.storage.removeItem(SESSION_KEY);
      } catch {
        // 저장 실패여도 이 문서에서는 이미 수집하지 않는다.
      }
    }
    this.notify();
  }

  private clearPending() {
    if (this.timer !== null) this.deps.clearTimer(this.timer);
    this.timer = null;
  }

  private read<T>(key: string): T | null {
    try {
      const raw = this.deps.storage.getItem(key);
      return raw ? (JSON.parse(raw) as T) : null;
    } catch {
      return null;
    }
  }

  private visitor(): string | null {
    const now = this.deps.now();
    const saved = this.read<{ id: string; at: number }>(VISITOR_KEY);
    if (
      saved &&
      typeof saved.id === "string" &&
      now - saved.at < VISITOR_TTL_MS
    )
      return saved.id;
    const fresh = { id: this.deps.uuid(), at: now };
    try {
      this.deps.storage.setItem(VISITOR_KEY, JSON.stringify(fresh));
    } catch {
      return null;
    }
    return fresh.id;
  }

  /** 활동이 있을 때만 세션 시각을 갱신한다. 30분 넘게 비면 새 세션이다. */
  private session(): { id: string; entry: string } | null {
    const now = this.deps.now();
    const saved = this.read<{ id: string; last: number; entry: string }>(
      SESSION_KEY,
    );
    const live = saved && now - saved.last < SESSION_IDLE_MS ? saved : null;
    const next = live
      ? { ...live, last: now }
      : { id: this.deps.uuid(), last: now, entry: this.sourceInfo.entry };
    try {
      this.deps.storage.setItem(SESSION_KEY, JSON.stringify(next));
    } catch {
      return null;
    }
    return { id: next.id, entry: next.entry };
  }

  /** 허용된 상태에서만 이벤트를 대기열에 넣는다. */
  track(event: OwnEvent) {
    if (this.choice !== "granted") return;
    const session = this.session();
    if (!session) return;
    this.queue.push({
      eventId: this.deps.uuid(),
      type: event.type,
      targetType: event.targetType,
      targetId: event.targetId,
      occurredAt: new Date(this.deps.now()).toISOString(),
      entrySource: session.entry,
      previousSource: this.sourceInfo.previous,
      shareMethod: event.shareMethod ?? null,
      durationMs: event.durationMs ?? null,
      imagePosition: event.imagePosition ?? null,
      campaignId: event.campaignId ?? null,
      campaignPath:
        event.campaignId != null ? (event.campaignPath ?? null) : null,
    });
    if (this.queue.length >= BATCH) void this.flush();
    else if (this.timer === null)
      this.timer = this.deps.setTimer(() => void this.flush(), FLUSH_MS);
  }

  /**
   * 공식 이벤트·반응 요청에 붙일 분석 연결 정보. 허용 상태일 때만 돌려주며(동의 전에는 식별값을 만들지 않는다),
   * 서버가 세션을 새로 시작하라고 알리면 resetSession으로 비운다.
   */
  link(): { sessionId: string; visitorKey: string } | null {
    if (this.choice !== "granted") return null;
    const visitorKey = this.visitor();
    const session = this.session();
    return visitorKey && session ? { sessionId: session.id, visitorKey } : null;
  }

  /** 서버가 이 세션을 받지 않으면(계정 전환·로그아웃·철회) 세션을 지워 다음 활동에서 새로 시작한다. */
  resetIfRejected(res: unknown) {
    const status =
      res && typeof res === "object"
        ? ((res as Record<string, unknown>).status ??
          (res as Record<string, unknown>).analytics)
        : undefined;
    if (typeof status === "string" && RESET_STATUSES.includes(status)) {
      try {
        this.deps.storage.removeItem(SESSION_KEY);
      } catch {
        // 지우지 못해도 서버가 계속 거부하므로 저장되지 않는다.
      }
    }
  }

  async flush() {
    this.clearPending();
    if (this.choice !== "granted" || this.queue.length === 0) return;
    const visitorKey = this.visitor();
    const session = this.session();
    if (!visitorKey || !session) return;
    const events = this.queue.splice(0, BATCH);
    try {
      const res = await this.deps.send({
        consent: true,
        visitorKey,
        sessionId: session.id,
        events,
      });
      this.resetIfRejected(res);
    } catch {
      // 일반 UX 이벤트는 일부 손실을 허용한다. 재시도 폭주를 막기 위해 다시 넣지 않는다.
    }
  }
}
