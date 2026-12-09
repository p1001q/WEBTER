"use client";

import { Skeleton } from "@/components/ui/Skeleton";
import { useEffect, useRef, useState } from "react";
import { Footer } from "@/components/layout/Footer";
import { NotificationRow } from "@/components/notification/NotificationRow";
import { NotificationSettingsPanel } from "@/components/notification/NotificationSettingsPanel";
import { Button } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { Icon } from "@/components/ui/Icon";
import { SegmentedControl } from "@/components/ui/SegmentedControl";
import { boxClass } from "@/components/ui/box";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";

type Filter = "all" | "unread";

/** 알림 화면: 전체·읽지 않음, 모두 읽음, 모두 삭제 */
export function NotificationsScreen() {
  const wt = useWt();
  const [filter, setFilter] = useState<Filter>("all");
  const [settings, setSettings] = useState(false);
  const sorted = [...wt.notifications].sort((a, b) =>
    b.date.localeCompare(a.date),
  );
  const unreadCount = wt.unreadNotificationCount;
  const paging = wt.notificationPaging;
  const more = filter === "unread" ? paging.hasMoreUnread : paging.hasMore;
  const list = filter === "unread" ? sorted.filter((n) => !n.read) : sorted;
  const text =
    "inline-flex h-8 items-center px-2 text-14 text-muted transition-[color,font-weight] hover:font-semibold disabled:cursor-default disabled:opacity-40 disabled:hover:font-normal";
  // 설정 시트는 아래로 펼쳐지고, 닫을 때는 위로 접힌다(화면 구조를 밀지 않고 위에 뜬다)
  const [leaving, setLeaving] = useState(false);
  const bar = useRef<HTMLDivElement>(null);
  const close = () => {
    if (!settings) return;
    setSettings(false);
    setLeaving(!window.matchMedia("(prefers-reduced-motion: reduce)").matches);
  };
  useEffect(() => {
    if (!leaving) return;
    const t = setTimeout(() => setLeaving(false), 190);
    return () => clearTimeout(t);
  }, [leaving]);
  useEffect(() => {
    if (!settings) return;
    const down = (e: MouseEvent) => {
      if (bar.current && !bar.current.contains(e.target as Node)) close();
    };
    const key = (e: KeyboardEvent) => {
      if (e.key === "Escape") close();
    };
    document.addEventListener("mousedown", down);
    document.addEventListener("keydown", key);
    return () => {
      document.removeEventListener("mousedown", down);
      document.removeEventListener("keydown", key);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [settings]);
  return (
    <>
      <div className="page-wrap">
        <div className="mx-auto max-w-[820px] pt-10 pb-16">
          <h1 className="m-0 text-28 font-extrabold tracking-[-0.02em]">
            알림
          </h1>
          <div className="mt-6 mb-4 flex flex-wrap items-center justify-between gap-3">
            <SegmentedControl<Filter>
              label="알림 보기"
              value={filter}
              onChange={setFilter}
              options={[
                ["all", "전체"],
                ["unread", `읽지 않음 ${unreadCount}`],
              ]}
            />
            <div ref={bar} className="relative flex items-center">
              <button
                type="button"
                className={cx(text, "hover:text-[#2f7d4f]")}
                disabled={unreadCount === 0}
                onClick={() => wt.readAllNotifications()}
              >
                모두 읽음
              </button>
              <button
                type="button"
                className={cx(text, "hover:text-[#c2332f]")}
                disabled={sorted.length === 0 && unreadCount === 0}
                onClick={() => wt.clearNotifications()}
              >
                모두 삭제
              </button>
              <button
                type="button"
                className={cx(
                  "grid size-8 place-items-center rounded-full transition-colors hover:bg-light hover:text-ink",
                  settings ? "text-ink" : "text-muted",
                )}
                aria-label="알림 설정"
                aria-expanded={settings}
                onClick={() => (settings ? close() : setSettings(true))}
              >
                <Icon name="gear" size={18} />
              </button>
              {(settings || leaving) && (
                <div
                  className={cx(
                    "absolute top-[calc(100%+8px)] right-0 z-30 w-[min(400px,calc(100vw-32px))]",
                    leaving
                      ? "pointer-events-none animate-fold"
                      : "animate-unfold",
                  )}
                  inert={leaving}
                >
                  <NotificationSettingsPanel />
                </div>
              )}
            </div>
          </div>
          {!wt.notificationsReady ? (
            <NotificationListSkeleton />
          ) : list.length ? (
            <ul className={`${boxClass} m-0 list-none overflow-hidden p-0`}>
              {list.map((n) => (
                <li
                  key={n.id}
                  className="group/row relative border-b border-light last:border-b-0"
                >
                  <NotificationRow n={n} />
                  <button
                    type="button"
                    aria-label="이 알림 삭제"
                    className="absolute top-3 right-3 grid size-8 place-items-center rounded-full text-muted opacity-0 transition-opacity hover:bg-light hover:text-ink focus-visible:opacity-100 group-hover/row:opacity-100 [@media(hover:none)]:opacity-100"
                    onClick={() => wt.deleteNotification(n.id)}
                  >
                    <Icon name="close" size={15} />
                  </button>
                </li>
              ))}
            </ul>
          ) : more ? null : (
            <div className={boxClass}>
              <EmptyState
                title={
                  filter === "unread"
                    ? "읽지 않은 알림이 없어요"
                    : "아직 알림이 없어요"
                }
                desc="내 서비스에 리뷰나 댓글이 달리거나 팔로우한 제작자가 새 서비스를 공개하면 여기에 알려 드려요."
                icon="info"
                nubi="notFound"
              />
            </div>
          )}
          {wt.notificationsReady && (more || paging.error) && (
            <div className="flex flex-wrap items-center justify-center gap-3 py-5">
              {paging.error && (
                <p className="m-0 text-14 text-wine" role="alert">
                  {paging.error}
                </p>
              )}
              <Button
                size="sm"
                variant="ghost"
                disabled={paging.pending}
                onClick={() => paging.loadMore(filter === "unread")}
              >
                {paging.pending
                  ? "불러오는 중…"
                  : paging.error
                    ? "다시 시도"
                    : "알림 더 보기"}
              </Button>
            </div>
          )}
        </div>
      </div>
      <Footer />
    </>
  );
}

/** 첫 알림 조회가 끝나기 전의 자리 표시(알림 행 모양) */
function NotificationListSkeleton() {
  return (
    <div
      className={`${boxClass} overflow-hidden`}
      role="status"
      aria-label="알림을 불러오는 중"
    >
      {[0, 1, 2, 3, 4].map((i) => (
        <div
          key={i}
          className="flex items-start gap-3 border-b border-light px-5 py-4 last:border-b-0"
        >
          <Skeleton className="size-9 shrink-0 rounded-full" />
          <div className="flex flex-1 flex-col gap-2">
            <Skeleton className="h-4 w-3/4" />
            <Skeleton className="h-3.5 w-1/2" />
            <Skeleton className="h-3 w-20" />
          </div>
        </div>
      ))}
    </div>
  );
}
