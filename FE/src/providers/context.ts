"use client";

import { createContext, useContext, useMemo } from "react";
import type { WtData, WtSession, WtUi } from "./slices";
import type { WtStore } from "./types";

/** 서버 데이터와 그 조회·쓰기 동작(렌더마다 새로 만들어진다) */
export const WtCtx = createContext<WtData | null>(null);
/** 보기 방식·필터·사이드바·모달·토스트·연결 배너·이동(화면을 만지거나 이동할 때만 바뀐다) */
export const WtUiCtx = createContext<WtUi | null>(null);
/** 로그인 회원·세션 확인·내 팀·로그인 동작(로그인·로그아웃·팀 변동 때만 바뀐다) */
export const WtSessionCtx = createContext<WtSession | null>(null);

const need = <T>(v: T | null, name: string): T => {
  if (!v) throw new Error(`${name} 는 WtProvider 안에서만 쓸 수 있어요.`);
  return v;
};

/** 화면 상태(ui)만 구독한다. 서버 데이터가 바뀌어도 다시 그려지지 않는다 */
export const useWtUi = (): WtUi => need(useContext(WtUiCtx), "useWtUi");
/** 로그인 회원·로그인 동작(session)만 구독한다 */
export const useWtSession = (): WtSession =>
  need(useContext(WtSessionCtx), "useWtSession");

/**
 * 모든 앱 상태를 한꺼번에 받는다. 서버 데이터까지 구독하므로 화면 상태나 로그인 상태만 필요한 컴포넌트는
 * useWtUi·useWtSession 을 쓴다.
 */
export function useWt(): WtStore {
  const data = need(useContext(WtCtx), "useWt");
  const ui = need(useContext(WtUiCtx), "useWt");
  const session = need(useContext(WtSessionCtx), "useWt");
  return useMemo(() => ({ ...data, ...ui, ...session }), [data, ui, session]);
}
