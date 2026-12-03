"use client";

import { useCallback, useState } from "react";

/** 브라우저 뒤로·앞으로 가기로 막 돌아온 시각. popstate 는 화면이 다시 그려지기 전에 먼저 온다 */
let poppedAt = 0;
if (typeof window !== "undefined") {
  window.addEventListener("popstate", () => {
    poppedAt = Date.now();
  });
}
const justPopped = () => Date.now() - poppedAt < 2000;

const keyOf = (name: string) =>
  `webter:view-state:${name}:${window.location.pathname}${window.location.search}`;

/**
 * 상세를 보고 뒤로 가면 화면 안의 선택(탭·정렬 등)을 되살리는 상태. 같은 주소로 새로 들어올 때는 기본값으로 시작하고,
 * 뒤로·앞으로 가기로 돌아왔을 때만 마지막 선택을 읽는다. 저장소를 쓸 수 없으면 기본값으로 동작한다.
 */
export function useBackRestoredState<T extends string>(
  name: string,
  initial: T,
  valid: readonly T[],
): [T, (next: T) => void] {
  const [value, setValue] = useState<T>(() => {
    if (typeof window === "undefined" || !justPopped()) return initial;
    try {
      const saved = sessionStorage.getItem(keyOf(name));
      return saved && (valid as readonly string[]).includes(saved)
        ? (saved as T)
        : initial;
    } catch {
      return initial;
    }
  });
  const set = useCallback(
    (next: T) => {
      setValue(next);
      try {
        sessionStorage.setItem(keyOf(name), next);
      } catch {
        /* 저장하지 못해도 화면 동작에는 영향이 없다 */
      }
    },
    [name],
  );
  return [value, set];
}
