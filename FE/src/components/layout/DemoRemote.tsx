"use client";

import { useState } from "react";
import { DEMO_BLANK_KEY } from "@/api/auth/http";
import { realAuth } from "@/api/auth/config";
import { useWt } from "@/providers/context";

const read = (k: string) => {
  try {
    return sessionStorage.getItem(k) === "1";
  } catch {
    return false;
  }
};

/**
 * 운영진 전용 시연 리모콘. 발표 중에 화면 상태를 바로 바꾼다(서버 데이터는 바꾸지 않는다).
 * 운영진 권한 계정에게만 보인다.
 */
export function DemoRemote() {
  const wt = useWt();
  const [open, setOpen] = useState(false);
  const [blank, setBlank] = useState(() => read(DEMO_BLANK_KEY));
  if (!realAuth || wt.me?.role !== "ADMIN") return null;
  const toggleBlank = () => {
    const next = !blank;
    try {
      if (next) sessionStorage.setItem(DEMO_BLANK_KEY, "1");
      else sessionStorage.removeItem(DEMO_BLANK_KEY);
    } catch {
      return;
    }
    setBlank(next);
    location.reload();
  };
  const replayNubi = () => {
    try {
      localStorage.removeItem("webter:nubi:welcome-off:" + wt.me!.id);
      sessionStorage.removeItem("webter:nubi:welcomed" + wt.me!.id);
    } catch {
      // 지우지 못해도 주소 방식으로 볼 수 있다
    }
    const u = new URL(location.href);
    u.searchParams.set("nubiWelcome", "1");
    location.href = u.toString();
  };
  const btn =
    "w-full rounded-md border border-border bg-card px-3 py-2 text-left text-13 font-semibold hover:bg-light";
  return (
    <div className="fixed right-4 bottom-4 z-[80] text-13">
      {open ? (
        <div className="grid w-[220px] gap-2 rounded-lg border border-border bg-shell p-3 shadow-lg">
          <div className="flex items-center justify-between">
            <b>시연 리모콘</b>
            <button
              type="button"
              aria-label="닫기"
              onClick={() => setOpen(false)}
            >
              ✕
            </button>
          </div>
          <button type="button" className={btn} onClick={toggleBlank}>
            {blank ? "데이터 다시 보이기" : "데이터 비우기(화면만)"}
          </button>
          <button type="button" className={btn} onClick={replayNubi}>
            누비 환영 다시 보기
          </button>
          <button type="button" className={btn} onClick={() => wt.go("home")}>
            홈으로
          </button>
          <button
            type="button"
            className={btn}
            onClick={() => location.reload()}
          >
            새로고침
          </button>
          <p className="m-0 text-12 text-muted">
            {blank
              ? "지금 목록이 비어 보이는 상태예요."
              : "서버 데이터는 바뀌지 않아요."}
          </p>
        </div>
      ) : (
        <button
          type="button"
          onClick={() => setOpen(true)}
          className="rounded-pill border border-border bg-card px-3 py-2 font-semibold shadow-md"
        >
          시연{blank ? " · 비움" : ""}
        </button>
      )}
    </div>
  );
}
