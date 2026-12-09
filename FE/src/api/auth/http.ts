import { DEMO_KEYS, demoGet } from "@/lib/demoMode";
import { ApiError, type ApiErrorKind } from "../errors";
import { API_BASE } from "./config";

/** 백엔드의 공통 응답 형식(ApiResponse) */
interface Envelope<T> {
  success: boolean;
  code: string;
  message: string;
  data: T;
}

const kindOf = (status: number): ApiErrorKind =>
  status === 401
    ? "auth"
    : status === 403
      ? "forbidden"
      : status === 404
        ? "notFound"
        : status >= 500
          ? "server"
          : "rule";

/** 응답이 이 시간 안에 오지 않으면 네트워크 오류로 본다(세션 확인이 멈춰 화면이 비지 않게) */
const REQUEST_TIMEOUT_MS = 10_000;

/**
 * 시간 제한과 호출한 쪽의 취소 신호를 하나로 묶는다. `AbortSignal.any` 는 Safari 17.4 이전에는 없으므로
 * 없으면 AbortController 로 직접 잇는다. 이미 취소된 신호는 바로 취소하고, 끝나면 달아 둔 리스너를 뗀다.
 * 취소 신호가 없으면 기존처럼 시간 제한만 쓴다.
 */
export function withTimeout(
  cancel: AbortSignal | undefined,
  ms = REQUEST_TIMEOUT_MS,
): { signal: AbortSignal; release: () => void } {
  const timeout = AbortSignal.timeout(ms);
  if (!cancel) return { signal: timeout, release: () => {} };
  if (typeof AbortSignal.any === "function")
    return { signal: AbortSignal.any([cancel, timeout]), release: () => {} };
  const ctl = new AbortController();
  const abort = (from: AbortSignal) => () => ctl.abort(from.reason);
  const onCancel = abort(cancel);
  const onTimeout = abort(timeout);
  if (cancel.aborted) ctl.abort(cancel.reason);
  else if (timeout.aborted) ctl.abort(timeout.reason);
  else {
    cancel.addEventListener("abort", onCancel, { once: true });
    timeout.addEventListener("abort", onTimeout, { once: true });
  }
  return {
    signal: ctl.signal,
    release: () => {
      cancel.removeEventListener("abort", onCancel);
      timeout.removeEventListener("abort", onTimeout);
    },
  };
}

/** 시연 리모콘에서 고른 오류 상황을 만든다(로그인·내 정보·시연 요청은 제외) */
async function demoFault(path: string) {
  const f = demoGet(DEMO_KEYS.fault);
  if (!f || DEMO_KEEP.test(path)) return;
  if (f === "slow") {
    await new Promise((r) => setTimeout(r, 4000));
    return;
  }
  if (f === "network") throw new ApiError("network");
  if (f === "server") throw new ApiError("server");
  if (f === "forbidden") throw new ApiError("forbidden");
  if (f === "notFound") throw new ApiError("notFound");
  if (f === "tooMany")
    throw new ApiError(
      "rule",
      "요청이 너무 많아요. 잠시 뒤 다시 시도해 주세요.",
      "COMMON_429_01",
    );
}

async function send<T>(
  path: string,
  init: RequestInit = {},
  cancel?: AbortSignal,
  timeoutMs?: number,
): Promise<T> {
  await demoFault(path);
  let res: Response;
  const guard = withTimeout(cancel, timeoutMs);
  try {
    // 세션 쿠키를 주고받는다. 백엔드의 CORS 허용 도메인에 이 사이트가 들어 있어야 한다
    res = await fetch(`${API_BASE}${path}`, {
      ...init,
      credentials: "include",
      signal: guard.signal,
    });
  } catch {
    guard.release();
    throw new ApiError("network");
  }
  let body: Envelope<T> | null = null;
  try {
    body = (await res.json()) as Envelope<T>;
  } catch {
    // 본문이 없거나 JSON 이 아니면 상태 코드로만 판단한다
  } finally {
    // 본문까지 읽은 뒤에 취소·시간 제한 리스너를 뗀다
    guard.release();
  }
  if (!res.ok || !body?.success) {
    const kind = kindOf(res.status);
    // 서비스 규칙으로 거절된 경우(중복 아이디 등)에는 서버 메시지를 그대로 보여 준다
    throw new ApiError(
      kind,
      kind === "rule" ? body?.message : undefined,
      body?.code,
      body?.data,
    );
  }
  return demoBlank(path, init, body.data);
}

/**
 * 시연용 "빈 화면" 모드(운영진 리모콘). 켜져 있으면 목록 조회 응답을 비워서 보여 준다.
 * 화면에서만 비어 보일 뿐 서버 데이터는 바뀌지 않는다. 로그인·내 정보·환경 설정 응답은 그대로 둔다.
 */
const DEMO_KEEP =
  /^\/api\/(auth|csrf|users\/me$|users\/me\?|config|health|admin\/demo)/;
function demoBlank<T>(path: string, init: RequestInit, data: T): T {
  if (typeof window === "undefined" || (init.method ?? "GET") !== "GET")
    return data;
  if (demoGet(DEMO_KEYS.blank) !== "1" || demoGet(DEMO_KEYS.admin) !== "1")
    return data;
  if (DEMO_KEEP.test(path)) return data;
  return blankValue(data, "") as T;
}

/** 서비스의 이름·사진·설명 같은 소개 정보는 남기고, 이용자가 만든 반응 데이터만 비운다 */
const KEEP_LISTS = new Set([
  "categories",
  "tags",
  "devices",
  "languages",
  "previewImages",
  "images",
  "links",
  "interests",
  "mappedCategories",
]);
const COUNT_KEYS = new Set([
  "views",
  "clicks",
  "likes",
  "saves",
  "total",
  "count",
  "replyCount",
  "opinionCount",
  "reactionCount",
  "serviceCount",
  "unreadCount",
  "reviewCount",
  "commentCount",
  "saveCount",
  "likeCount",
  "followerCount",
  "followingCount",
  "threeDays",
  "week",
  "month",
  "day",
]);
function blankValue(v: unknown, key: string): unknown {
  if (Array.isArray(v)) return KEEP_LISTS.has(key) ? v : [];
  if (!v || typeof v !== "object") {
    return typeof v === "number" && COUNT_KEYS.has(key) ? 0 : v;
  }
  const o = v as Record<string, unknown>;
  if (Array.isArray(o.items))
    return { ...o, items: [], nextCursor: null, total: 0 };
  // 리뷰 평가 집계({up, down, none})와 점수 집계는 0으로
  if ("up" in o && "down" in o) return { ...o, up: 0, down: 0, none: 0 };
  return Object.fromEntries(
    Object.entries(o).map(([k, val]) => [k, blankValue(val, k)]),
  );
}

/** `cancel` 을 넘기면 화면이 바뀔 때 요청을 취소할 수 있다 */
export const getJson = <T>(path: string, cancel?: AbortSignal) =>
  send<T>(path, {}, cancel);

/**
 * 선택 동의한 브라우저의 분석 세션 연결 정보. 반응(저장·추천·리뷰) 요청에는 헤더로, 이용하기·조회 기록에는 본문으로 보낸다.
 * 동의 전이거나 분석이 꺼져 있으면 null이라 아무것도 보내지 않는다.
 */
export interface AnalyticsLink {
  sessionId: string;
  visitorKey: string;
}
let linkProvider: (() => AnalyticsLink | null) | null = null;
let linkReset: ((res: unknown) => void) | null = null;
export const setAnalyticsLink = (
  provider: (() => AnalyticsLink | null) | null,
  reset: ((res: unknown) => void) | null = null,
) => {
  linkProvider = provider;
  linkReset = reset;
};
export const analyticsLink = () => linkProvider?.() ?? null;
export const analyticsLinkRejected = (res: unknown) => linkReset?.(res);
const REACTION_PATH = /\/(reactions\/|rating$|reviews(\/|$))/;

/** 상태를 바꾸는 요청. 요청마다 CSRF 토큰을 새로 받아 헤더에 싣는다 */
async function mutate<T>(
  method: "POST" | "PUT" | "PATCH" | "DELETE",
  path: string,
  json?: unknown,
  timeoutMs?: number,
): Promise<T> {
  const csrf = await send<{ headerName: string; token: string }>(
    "/api/auth/csrf",
  );
  const link = REACTION_PATH.test(path) ? analyticsLink() : null;
  return send<T>(
    path,
    {
      method,
      headers: {
        "Content-Type": "application/json",
        [csrf.headerName]: csrf.token,
        ...(link ? { "X-Analytics-Session": link.sessionId } : {}),
      },
      body: json === undefined ? undefined : JSON.stringify(json),
    },
    undefined,
    timeoutMs,
  );
}

/** `timeoutMs` 는 외부 서비스를 기다리는 긴 요청(AI 분석·진단 측정)에만 늘려 쓴다. 기본은 10초 */
export const postJson = <T>(path: string, json?: unknown, timeoutMs?: number) =>
  mutate<T>("POST", path, json, timeoutMs);
let csrfCache: { headerName: string; token: string; at: number } | null = null;
const CSRF_TTL_MS = 2 * 60 * 1000;

async function freshCsrf() {
  const value = await send<{ headerName: string; token: string }>(
    "/api/auth/csrf",
  );
  csrfCache = { ...value, at: Date.now() };
  return csrfCache;
}

/** 화면이 보이는 동안 CSRF 토큰을 미리 받아 둔다. 떠나는 순간에 토큰 응답을 기다리지 않기 위해서다 */
export const warmCsrf = () => {
  if (!csrfCache || Date.now() - csrfCache.at > CSRF_TTL_MS)
    freshCsrf().catch(() => {});
};

/**
 * 화면을 떠나는 중에도 요청이 끝까지 가도록 keepalive 로 보낸다(본문 64KB 이하).
 * 미리 받아 둔 토큰이 있으면 바로 보내고, 서버가 거절하면 토큰을 버려 다음에 새로 받는다. 일반 요청의 CSRF 확인은 그대로다.
 */
export async function postJsonKeepalive<T>(
  path: string,
  json?: unknown,
): Promise<T> {
  const csrf =
    csrfCache && Date.now() - csrfCache.at <= CSRF_TTL_MS
      ? csrfCache
      : await freshCsrf();
  try {
    return await send<T>(path, {
      method: "POST",
      keepalive: true,
      headers: {
        "Content-Type": "application/json",
        [csrf.headerName]: csrf.token,
      },
      body: json === undefined ? undefined : JSON.stringify(json),
    });
  } catch (e) {
    csrfCache = null;
    throw e;
  }
}
export const putJson = <T>(path: string, json?: unknown) =>
  mutate<T>("PUT", path, json);
export const patchJson = <T>(path: string, json: unknown) =>
  mutate<T>("PATCH", path, json);
export const deleteJson = <T>(path: string) => mutate<T>("DELETE", path);

/** 파일을 담은 multipart 요청(비공개 문의 첨부). Content-Type 은 브라우저가 경계값과 함께 정한다 */
export async function postForm<T>(path: string, form: FormData): Promise<T> {
  const csrf = await send<{ headerName: string; token: string }>(
    "/api/auth/csrf",
  );
  return send<T>(path, {
    method: "POST",
    headers: { [csrf.headerName]: csrf.token },
    body: form,
  });
}

/** 로그인한 세션으로 받는 비공개 파일을 화면에 띄울 임시 주소(Blob URL)로 바꾼다. 쓰고 나면 revoke 한다 */
export async function getBlobUrl(path: string): Promise<string> {
  let res: Response;
  try {
    res = await fetch(`${API_BASE}${path}`, { credentials: "include" });
  } catch {
    throw new ApiError("network");
  }
  if (!res.ok) throw new ApiError(kindOf(res.status));
  return URL.createObjectURL(await res.blob());
}
