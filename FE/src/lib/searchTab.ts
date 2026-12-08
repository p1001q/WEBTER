"use client";

import { useSyncExternalStore } from "react";

/** 검색 화면이 지금 보여 주는 탭(없으면 null). 사이드바가 서비스 탭일 때만 용도 필터로 동작하게 알려 준다 */
export type SearchTabName =
  | "services"
  | "members"
  | "teams"
  | "collections"
  /** 프로필(남이 보는 화면)의 서비스 탭 */
  | "profile-services";

let current: SearchTabName | null = null;
const listeners = new Set<() => void>();

export const setActiveSearchTab = (next: SearchTabName | null) => {
  if (current === next) return;
  current = next;
  listeners.forEach((l) => l());
};

export const useActiveSearchTab = () =>
  useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => current,
    () => null,
  );
