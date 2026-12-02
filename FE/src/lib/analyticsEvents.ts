/** External UX contract only. Never use this as the P0-5 official event store. */
const target = ["service"] as const;
const shareTarget = ["service", "collection", "profile", "team"] as const;
const rating = ["up", "down", "none"] as const;
const list = ["home", "trending", "popular", "latest", "search"] as const;

export const EXTERNAL_EVENTS = {
  service_detail_viewed: { target_type: target },
  service_launched: { target_type: target },
  search_submitted: { list_type: ["search"] },
  filter_applied: { list_type: list },
  sort_changed: { list_type: ["search"] },
  service_rating_changed: { target_type: target, rating_state: rating },
  service_saved: { target_type: target },
  service_unsaved: { target_type: target },
  review_created: { target_type: target },
  review_deleted: { target_type: target },
  comment_created: { target_type: target },
  comment_deleted: { target_type: target },
  github_link_clicked: { target_type: target, link_type: ["github"] },
  share_link_copied: { target_type: shareTarget, share_method: ["link"] },
  qr_downloaded: { target_type: shareTarget, share_method: ["qr"] },
  native_share_completed: {
    target_type: shareTarget,
    share_method: ["native_share"],
  },
  preview_image_expanded: { target_type: target, image_position: [] },
  // 별도 계약 공백 해소: 가입 성공·로그인 복귀·등록 시작·검색 결과 없음
  sign_up: { method: ["google"] },
  login: { method: ["google"] },
  service_registration_started: { target_type: target },
  search_no_results: { list_type: ["search"] },
} as const;

export type ExternalEventName = keyof typeof EXTERNAL_EVENTS;
export type ExternalEvent = {
  name: ExternalEventName;
  params: Record<string, string | number>;
};
type EventSink = (event: ExternalEvent) => void;
let sink: EventSink | null = null;

/** Reject unknown keys as well as unknown values; do not silently forward raw payloads. */
export function externalEvent(
  name: string,
  raw: unknown,
): ExternalEvent | null {
  if (!Object.hasOwn(EXTERNAL_EVENTS, name) || !raw || typeof raw !== "object")
    return null;
  const rules = EXTERNAL_EVENTS[name as ExternalEventName] as Record<
    string,
    readonly string[]
  >;
  const params: Record<string, string | number> = {};
  const entries = Object.entries(raw);
  if (entries.length !== Object.keys(rules).length) return null;
  for (const [key, value] of entries) {
    if (!Object.hasOwn(rules, key)) return null;
    if (key === "image_position") {
      if (!Number.isInteger(value) || value < 1 || value > 20) return null;
    } else if (typeof value !== "string" || !rules[key].includes(value))
      return null;
    params[key] = value;
  }
  return { name: name as ExternalEventName, params };
}

export function setAnalyticsEventSink(next: EventSink | null) {
  sink = next;
}

/** Capture consent/page lifetime BEFORE an async action. No replay after revoke/regrant. */
export function beginAnalyticsAction() {
  const current = sink;
  const sent = new Set<string>();
  return (name: ExternalEventName, params: Record<string, string | number>) => {
    if (!current || sink !== current || sent.has(name)) return;
    const event = externalEvent(name, params);
    if (!event) return;
    sent.add(name);
    try {
      current(event);
    } catch {
      // Analytics failures must never change a business result or interrupt navigation.
    }
  };
}

export function trackAnalyticsEvent(
  name: ExternalEventName,
  params: Record<string, string | number>,
) {
  beginAnalyticsAction()(name, params);
}
