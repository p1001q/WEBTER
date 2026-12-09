import { useSyncExternalStore } from "react";

/**
 * 운영진 시연 리모콘의 화면 상태. 브라우저 탭(sessionStorage)에만 저장하고 서버 데이터는 바꾸지 않는다.
 * 값이 없으면 평소 화면이다.
 */
export const DEMO_KEYS = {
  /** "1" 이면 목록 조회 응답을 비워 보여 준다 */
  blank: "webter:demo:blank",
  /** "guest" | "member": 운영진이 비회원·일반 회원 화면으로 본다 */
  view: "webter:demo:view",
  /** 일부러 낼 오류 종류(DemoFault) */
  fault: "webter:demo:fault",
  /** 실제 로그인한 계정이 운영진이면 "1"(리모콘 표시용. 보기 전환으로 가려져도 유지된다) */
  admin: "webter:demo:admin",
} as const;

export type DemoView = "guest" | "member";
export type DemoFault =
  "network" | "server" | "forbidden" | "notFound" | "tooMany" | "slow";

export const DEMO_EVENT = "webter:demo-change";

export function demoGet(key: string): string | null {
  if (typeof window === "undefined") return null;
  try {
    return sessionStorage.getItem(key);
  } catch {
    return null;
  }
}

export function demoSet(key: string, value: string | null) {
  try {
    if (demoGet(key) === value) return;
    if (value === null) sessionStorage.removeItem(key);
    else sessionStorage.setItem(key, value);
    window.dispatchEvent(new Event(DEMO_EVENT));
  } catch {
    // 저장소를 쓸 수 없으면(테스트·시크릿 모드) 시연 설정은 적용하지 않는다
  }
}

/** 시연 보기 설정을 반영한 내 정보(비회원이면 null, 일반 회원이면 운영진 권한을 뗀다) */
export function demoMe<T extends { role?: "USER" | "ADMIN" }>(
  me: T | null,
): T | null {
  if (!me || demoGet(DEMO_KEYS.admin) !== "1") return me;
  const v = demoGet(DEMO_KEYS.view);
  if (v === "guest") return null;
  if (v === "member") return { ...me, role: "USER" };
  return me;
}

const subscribeDemo = (cb: () => void) => {
  window.addEventListener(DEMO_EVENT, cb);
  return () => window.removeEventListener(DEMO_EVENT, cb);
};

/** 시연 "싹 비움"이 켜져 있는지(서버 렌더링과 첫 화면은 항상 꺼짐으로 시작해 어긋나지 않는다) */
export const useDemoBlank = () =>
  useSyncExternalStore(
    subscribeDemo,
    () => demoGet(DEMO_KEYS.blank) === "1" && demoGet(DEMO_KEYS.admin) === "1",
    () => false,
  );
