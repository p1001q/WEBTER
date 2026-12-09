"use client";

import { useState, useSyncExternalStore } from "react";
import { postJson } from "@/api/auth/http";
import { realAuth } from "@/api/auth/config";
import {
  DEMO_EVENT,
  DEMO_KEYS,
  demoGet,
  demoSet,
  type DemoFault,
  type DemoView,
} from "@/lib/demoMode";
import { useWt } from "@/providers/context";

const subscribe = (cb: () => void) => {
  window.addEventListener(DEMO_EVENT, cb);
  return () => window.removeEventListener(DEMO_EVENT, cb);
};
const useDemo = (key: string) =>
  useSyncExternalStore(
    subscribe,
    () => demoGet(key),
    () => null,
  );

/** 알림 종류(서버 NotificationType)와 시연 화면에 보일 이름 */
const NOTIFICATIONS: [string, string][] = [
  ["REVIEW_CREATED", "내 서비스에 리뷰"],
  ["COMMENT_CREATED", "내 서비스에 댓글"],
  ["COMMENT_REPLY", "내 댓글에 답글"],
  ["REVIEW_REPLY", "내 리뷰에 제작자 답변"],
  ["NEW_FOLLOWER", "새 팔로워"],
  ["FOLLOWED_MAKER_SERVICE", "팔로우한 제작자의 새 서비스"],
  ["SERVICE_NEWS", "구독 서비스 새소식"],
  ["POST_NEW_OPINION", "내 글에 새 의견"],
  ["COMMUNITY_LAUNCH", "소통터 출시 알림"],
  ["SUGGESTION_STATUS", "To.웹터 처리 상태"],
  ["NOTICE_GENERAL", "일반 공지"],
  ["REDEPLOY_REQUESTED", "재배포 요청"],
  ["REDEPLOY_COMPLETED", "운영 재개"],
  ["TEAM_INVITATION", "팀 초대"],
  ["TEAM_INVITATION_ACCEPTED", "초대 수락"],
  ["TEAM_INVITATION_DECLINED", "초대 거절"],
  ["TEAM_ROLE_CHANGED", "팀 역할 변경"],
  ["TEAM_REMOVED", "팀에서 제거"],
  ["TEAM_DELETED", "팀 삭제"],
  ["TEAM_EMPTY_WARNING", "빈 팀 삭제 예정"],
  ["COLLECTION_HIDDEN", "컬렉션 임시 비공개"],
  ["COLLECTION_UNHIDDEN", "컬렉션 비공개 해제"],
  ["SERVICE_HIDDEN", "서비스 임시 비공개"],
  ["SERVICE_UNHIDDEN", "서비스 비공개 해제"],
  ["SERVICE_BLOCKED", "서비스 최종 비공개"],
  ["CONTENT_HIDDEN", "내 글·댓글 비공개"],
  ["REGISTRATION_RESTRICTED", "서비스 등록 제한"],
  ["ACCOUNT_SECURITY", "계정 보안 안내"],
  ["INQUIRY_ANSWER", "문의 답변"],
  ["OPERATION_NOTICE", "필수 운영 안내"],
];

const FAULTS: [DemoFault | "", string][] = [
  ["", "없음(정상)"],
  ["network", "네트워크 끊김"],
  ["server", "서버 오류(500)"],
  ["forbidden", "권한 없음(403)"],
  ["notFound", "찾을 수 없음(404)"],
  ["tooMany", "요청 많음(429)"],
  ["slow", "느린 응답(4초)"],
];

const seg = (on: boolean) =>
  `flex-1 rounded-md px-2 py-1.5 text-12 font-semibold ${
    on ? "bg-navy text-white" : "bg-card text-text-2 hover:bg-light"
  }`;
const btn =
  "w-full rounded-md border border-border bg-card px-3 py-2 text-left text-13 font-semibold hover:bg-light disabled:opacity-60";
const sel =
  "w-full rounded-md border border-border bg-card px-2 py-1.5 text-13";

const Group = ({
  label,
  children,
}: {
  label: string;
  children: React.ReactNode;
}) => (
  <div className="grid gap-1.5">
    <span className="text-12 font-bold text-muted">{label}</span>
    {children}
  </div>
);

/**
 * 운영진 전용 시연 리모콘. 화면 상태(데이터·보기 역할·오류)는 이 탭에서만 바뀌고 서버 데이터는 바뀌지 않는다.
 * 알림 보내기와 횟수 초기화는 시연하는 운영진 본인 계정에만 작용한다. 운영진 권한 계정에게만 보인다.
 */
export function DemoRemote() {
  const wt = useWt();
  const isAdmin = useDemo(DEMO_KEYS.admin) === "1";
  const blank = useDemo(DEMO_KEYS.blank) === "1";
  const view = (useDemo(DEMO_KEYS.view) ?? "admin") as DemoView | "admin";
  const fault = (useDemo(DEMO_KEYS.fault) ?? "") as DemoFault | "";
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [type, setType] = useState("ALL");
  if (!realAuth || !isAdmin) return null;

  const say = (text: string) => wt.toast(text);
  const run = async (job: () => Promise<string>) => {
    setBusy(true);
    try {
      say(await job());
    } catch {
      say(
        "시연 요청에 실패했어요. 운영진으로 로그인한 상태인지 확인해 주세요.",
      );
    } finally {
      setBusy(false);
    }
  };
  const reloadAfter = (key: string, value: string | null) => {
    demoSet(key, value);
    location.reload();
  };
  const replayNubi = () => {
    try {
      for (const k of Object.keys(localStorage))
        if (k.startsWith("webter:nubi:welcome-off:"))
          localStorage.removeItem(k);
      for (const k of Object.keys(sessionStorage))
        if (k.startsWith("webter:nubi:welcomed")) sessionStorage.removeItem(k);
    } catch {
      // 지우지 못해도 주소 방식으로 볼 수 있다
    }
    const u = new URL(location.href);
    u.searchParams.set("nubiWelcome", "1");
    location.assign(u.toString());
  };

  return (
    <div className="fixed right-4 bottom-16 z-[90] text-13">
      {open ? (
        <div className="grid max-h-[80vh] w-[260px] gap-3 overflow-y-auto rounded-lg border border-border bg-shell p-3 shadow-lg">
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
          <Group label="1. 데이터(화면만)">
            <div className="flex gap-1">
              <button
                type="button"
                className={seg(!blank)}
                onClick={() => reloadAfter(DEMO_KEYS.blank, null)}
              >
                정상
              </button>
              <button
                type="button"
                className={seg(blank)}
                onClick={() => reloadAfter(DEMO_KEYS.blank, "1")}
              >
                싹 비움
              </button>
            </div>
          </Group>
          <Group label="2. 보기 역할(화면만)">
            <div className="flex gap-1">
              {(
                [
                  ["guest", "비회원"],
                  ["member", "회원"],
                  ["admin", "운영진"],
                ] as const
              ).map(([v, label]) => (
                <button
                  key={v}
                  type="button"
                  className={seg(view === v)}
                  onClick={() =>
                    reloadAfter(DEMO_KEYS.view, v === "admin" ? null : v)
                  }
                >
                  {label}
                </button>
              ))}
            </div>
          </Group>
          <Group label="3. 누비">
            <button type="button" className={btn} onClick={replayNubi}>
              누비 환영 다시 보기
            </button>
          </Group>
          <Group label="4. 횟수 제한">
            <button
              type="button"
              className={btn}
              disabled={busy}
              onClick={() =>
                run(async () => {
                  await postJson("/api/admin/demo/reset-limits");
                  return "서비스 등록·AI·누비·품질 측정 횟수를 초기화했어요.";
                })
              }
            >
              내 횟수 제한 초기화
            </button>
          </Group>
          <Group label="5. 알림 보내기(내 계정)">
            <select
              className={sel}
              value={type}
              onChange={(e) => setType(e.target.value)}
              aria-label="알림 종류"
            >
              <option value="ALL">모든 종류</option>
              {NOTIFICATIONS.map(([k, label]) => (
                <option key={k} value={k}>
                  {label}
                </option>
              ))}
            </select>
            <button
              type="button"
              className={btn}
              disabled={busy}
              onClick={() =>
                run(async () => {
                  await postJson("/api/admin/demo/notifications", {
                    types: type === "ALL" ? [] : [type],
                  });
                  // 알림은 창 포커스 때 새로 받으므로 같은 신호로 바로 갱신한다
                  window.dispatchEvent(new Event("focus"));
                  return "알림을 보냈어요. 종 아이콘을 확인해 보세요.";
                })
              }
            >
              알림 받기
            </button>
          </Group>
          <Group label="6. 오류 상황">
            <select
              className={sel}
              value={fault}
              onChange={(e) => demoSet(DEMO_KEYS.fault, e.target.value || null)}
              aria-label="오류 상황"
            >
              {FAULTS.map(([k, label]) => (
                <option key={k} value={k}>
                  {label}
                </option>
              ))}
            </select>
            {fault && (
              <p className="m-0 text-12 text-wine">
                모든 요청에 오류가 적용돼요. 끝나면 &quot;없음&quot;으로 돌려
                주세요.
              </p>
            )}
          </Group>
        </div>
      ) : (
        <button
          type="button"
          onClick={() => setOpen(true)}
          className="rounded-pill border border-border bg-card px-3 py-2 font-semibold shadow-md"
        >
          시연
          {blank || view !== "admin" || fault ? " · 설정 중" : ""}
        </button>
      )}
    </div>
  );
}
