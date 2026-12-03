import { API_SERVER_BASE } from "../auth/config";
import type { Resolution, ResolutionStatus } from "../campaignTypes";

const CODE = /^[a-z0-9]{8,12}$/;
const STATUSES: readonly ResolutionStatus[] = [
  "OK",
  "ENDED",
  "INACTIVE",
  "EXPIRED",
  "UNAVAILABLE",
];

/**
 * 서버가 돌려준 이동 경로가 WEBTER 내부 상세 화면(서비스·모음터·프로필·팀)이고 허용된 쿼리만 가질 때만 통과시킨다.
 * 서버가 이미 경로를 구성하지만 응답이 바뀌어도 외부 주소(`//host`, `https:`, 역슬래시 등)로 나가지 않도록 한 번 더 막는다.
 */
export function safeInternalPath(path: unknown): path is string {
  return (
    typeof path === "string" &&
    /^\/(services|collections|users|teams)\/[0-9A-Za-z-]{1,64}\?ref=(share|qr)(&cid=[1-9][0-9]{0,14})?$/.test(
      path,
    )
  );
}

const UNAVAILABLE: Resolution = { status: "UNAVAILABLE", path: null };

/** 단축 코드를 서버에서 해석한다. 형식이 틀리거나 오류·비정상 응답이면 이용할 수 없는 주소로 본다 */
export async function resolveShortLink(code: string): Promise<Resolution> {
  if (!CODE.test(code)) return UNAVAILABLE;
  try {
    const res = await fetch(
      `${API_SERVER_BASE}/api/short-links/${code}/resolve`,
      { cache: "no-store", signal: AbortSignal.timeout(5000) },
    );
    if (!res.ok) return UNAVAILABLE;
    const body = (await res.json()) as {
      success?: boolean;
      data?: { status?: unknown; path?: unknown };
    };
    const status = body.data?.status;
    if (
      !body.success ||
      typeof status !== "string" ||
      !STATUSES.includes(status as ResolutionStatus)
    )
      return UNAVAILABLE;
    if (status !== "OK")
      return { status: status as ResolutionStatus, path: null };
    return safeInternalPath(body.data?.path)
      ? { status: "OK", path: body.data.path }
      : UNAVAILABLE;
  } catch {
    return UNAVAILABLE;
  }
}
