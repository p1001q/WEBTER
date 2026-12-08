import { cache } from "react";
import { API_SERVER_BASE } from "../auth/config";

/**
 * 서버 렌더링이 로그인 없이 읽는 공개 조회 결과.
 * 없음·삭제·비공개·제재(4xx)와 일시 장애(5xx·시간 초과·네트워크)를 구분한다. 앞의 것은 404, 뒤의 것은 재시도 가능한 오류로 응답해야 한다.
 */
export type Fetched<T> =
  { state: "ok"; data: T } | { state: "missing" } | { state: "error" };

/** 일시적으로 다시 시도할 수 있는 4xx. 404 로 보고하면 검색엔진이 정상 페이지를 잘못 내린다 */
const RETRYABLE = new Set([408, 425, 429]);

async function load<T>(path: string): Promise<Fetched<T>> {
  try {
    // 쿠키·세션을 보내지 않는다. 비로그인으로 보이는 공개 정보만 받으므로 viewer·비공개 정보가 섞이지 않는다
    const res = await fetch(`${API_SERVER_BASE}${path}`, {
      cache: "no-store",
      signal: AbortSignal.timeout(5000),
    });
    if (res.status >= 500 || RETRYABLE.has(res.status))
      return { state: "error" };
    if (!res.ok) return { state: "missing" };
    const body = (await res.json()) as { success?: boolean; data?: T | null };
    return body.success && body.data != null
      ? { state: "ok", data: body.data }
      : { state: "error" };
  } catch {
    return { state: "error" };
  }
}

/** 한 요청 안에서 같은 경로는 한 번만 읽는다(generateMetadata 와 페이지가 공유). 요청 간 데이터 캐시는 두지 않아 삭제·비공개 전환이 즉시 반영된다 */
export const fetchPublicJson = cache(load) as typeof load;
