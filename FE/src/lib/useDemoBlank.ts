"use client";

import { useSyncExternalStore } from "react";
import { DEMO_EVENT, DEMO_KEYS, demoGet } from "./demoMode";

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
