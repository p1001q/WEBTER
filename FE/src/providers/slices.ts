"use client";

import { useLayoutEffect, useMemo, useRef } from "react";
import type { WtStore } from "./types";

/*
 * 앱 상태는 바뀌는 이유가 다른 세 묶음으로 나눠 구독한다.
 * - ui: 보기 방식·필터·사이드바·모달·토스트·연결 배너·이동. 화면을 만지거나 이동할 때만 바뀐다.
 * - session: 로그인 회원·세션 확인·내 팀·로그인 동작. 로그인·로그아웃·팀 변동 때만 바뀐다.
 * - data: 서비스·리뷰·댓글·알림·반응 등 서버 데이터와 그 조회·쓰기 동작(그대로 렌더마다 새로 만든다).
 * 묶음에 속하지 않은 값이 바뀌어도 ui·session 만 구독한 컴포넌트는 다시 그려지지 않는다.
 */

/** 값으로 구독하는 ui 항목(함수도 바뀌지 않는 것만 여기에 둔다) */
export const UI_VALUES = [
  "view",
  "setView",
  "listFilter",
  "setListFilter",
  "isMobile",
  "side",
  "setSide",
  "sidebarFolded",
  "setSidebarFolded",
  "modal",
  "setModal",
  "toastState",
  "toast",
  "offline",
  "currentPath",
  "go",
  "back",
] as const;
/** 렌더마다 새로 만들어지는 동작이라 항상 최신 구현을 부르는 고정된 함수로 감싸 주는 ui 항목 */
export const UI_ACTIONS = ["dismissOffline"] as const;

export const SESSION_VALUES = [
  "me",
  "sessionReady",
  "analyticsSessionVerified",
  "myTeams",
  "myTeamIds",
  "reloadMyTeams",
] as const;
export const SESSION_ACTIONS = [
  "requireLogin",
  "login",
  "signup",
  "logout",
  "withdraw",
  "updateMe",
] as const;

export type WtUi = Pick<
  WtStore,
  (typeof UI_VALUES)[number] | (typeof UI_ACTIONS)[number]
>;
export type WtSession = Pick<
  WtStore,
  (typeof SESSION_VALUES)[number] | (typeof SESSION_ACTIONS)[number]
>;
export type WtData = Omit<WtStore, keyof WtUi | keyof WtSession>;

const OWNED: ReadonlySet<string> = new Set<string>([
  ...UI_VALUES,
  ...UI_ACTIONS,
  ...SESSION_VALUES,
  ...SESSION_ACTIONS,
]);

/** ui·session 에 속하지 않은 나머지(data) */
export function dataOf(store: WtStore): WtData {
  return Object.fromEntries(
    Object.entries(store).filter(([key]) => !OWNED.has(key)),
  ) as WtData;
}

/**
 * 렌더마다 새로 만들어지는 동작을 고정된 함수로 감싼다. 감싼 함수는 부를 때마다 가장 최근 구현을 부른다
 * (화면이 그려진 뒤 호출되는 이벤트·효과에서 쓰는 동작에만 둔다. 렌더 중에 부르는 조회 함수는 data 에 둔다).
 */
export function useStableActions<T extends object, A extends keyof T>(
  source: T,
  actions: readonly A[],
): Pick<T, A> {
  const latest = useRef(source);
  useLayoutEffect(() => {
    latest.current = source;
  });
  return useMemo(
    () =>
      Object.fromEntries(
        actions.map((key) => [
          key,
          (...args: unknown[]) =>
            (latest.current[key] as (...a: unknown[]) => unknown)(...args),
        ]),
      ) as Pick<T, A>,
    [actions],
  );
}
