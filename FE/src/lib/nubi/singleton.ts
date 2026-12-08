import { explainNubiError, nubiApi } from "@/api/real/nubiApi";
import { createNubiStore } from "./store";

function storage(): Storage | null {
  try {
    return typeof window === "undefined" ? null : window.sessionStorage;
  } catch {
    return null;
  }
}

/** 이 탭의 누비 상태. 로고(헤더)와 홈의 누비가 함께 쓴다. */
export const nubiStore = createNubiStore({
  storage: storage(),
  api: nubiApi,
  now: () => Date.now(),
  random: Math.random,
  setTimer: (fn, ms) => setTimeout(fn, ms),
  clearTimer: (id) => clearTimeout(id as ReturnType<typeof setTimeout>),
  explain: explainNubiError,
});
