"use client";

import { Suspense, useEffect, useRef, useState } from "react";
import { Avatar } from "@/components/ui/Avatar";
import { Button } from "@/components/ui/Button";
import { Icon, type IconName } from "@/components/ui/Icon";
import { IconButton } from "@/components/ui/IconButton";
import { cx } from "@/lib/cx";
import { usePressHold } from "@/lib/usePressHold";
import { useStartRegistration } from "@/lib/useStartRegistration";
import { useWt } from "@/providers/context";
import { NotificationMenu } from "@/components/notification/NotificationMenu";
import { Wordmark } from "./Wordmark";
import { HeaderSearch } from "./HeaderSearch";
import { SearchBar } from "./SearchBar";

const popItem =
  "flex h-10 w-full items-center gap-2.5 rounded-[6px] px-3 text-left text-14 text-ink hover:bg-light focus-visible:bg-light";
const popSep = "mx-1 my-1.5 h-px bg-light";

export function Header() {
  const wt = useWt();
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const h = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node))
        setOpen(false);
    };
    const k = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    document.addEventListener("mousedown", h);
    document.addEventListener("keydown", k);
    return () => {
      document.removeEventListener("mousedown", h);
      document.removeEventListener("keydown", k);
    };
  }, []);
  // 닫을 때는 위로 살짝 사라지는 모션이 끝난 뒤에 화면에서 뺀다. 모션 줄이기 설정에서는 바로 뺀다
  const [leaving, setLeaving] = useState(false);
  const [wasOpen, setWasOpen] = useState(open);
  if (wasOpen !== open) {
    setWasOpen(open);
    setLeaving(
      !open && !window.matchMedia("(prefers-reduced-motion: reduce)").matches,
    );
  }
  useEffect(() => {
    if (!leaving) return;
    const t = setTimeout(() => setLeaving(false), 190);
    return () => clearTimeout(t);
  }, [leaving]);
  const press = usePressHold(340);
  const me = wt.me;
  const register = useStartRegistration();
  const item = (
    icon: IconName,
    label: string,
    fn: () => void,
    extra?: number,
    danger = false,
  ) => (
    <button
      className={cx(popItem, danger && "hover:bg-[#f6e3e3]!")}
      role="menuitem"
      onClick={() => {
        setOpen(false);
        fn();
      }}
    >
      <Icon name={icon} size={17} />
      {label}
      {extra != null && (
        <span className="ml-auto font-mono text-11 text-muted">{extra}</span>
      )}
    </button>
  );
  // 데스크톱: 로고 아래(사이드바 위) 구간은 점선, 사이드바 오른쪽부터 본문 쪽은 실선과 아주 약한 그림자(본문 쪽으로만)
  return (
    <header className="relative border-b border-border bg-shell/75 backdrop-blur-md backdrop-saturate-150 @min-[1180px]/shell:border-b-0 @min-[1180px]/shell:after:pointer-events-none @min-[1180px]/shell:after:absolute @min-[1180px]/shell:after:right-0 @min-[1180px]/shell:after:bottom-0 @min-[1180px]/shell:after:left-[calc(max(0px,(100%-1680px)/2)+256px)] @min-[1180px]/shell:after:h-px @min-[1180px]/shell:after:bg-border @min-[1180px]/shell:after:shadow-[0_2px_6px_rgb(36_36_36/0.06)]">
      {/* 로고 아래 점선: 누르면 사이드바가 티켓처럼 뜯겨 들어가고, 다시 누르면 붙으며 나온다(데스크톱) */}
      <button
        type="button"
        aria-pressed={wt.sidebarFolded}
        aria-label={
          wt.sidebarFolded ? "사이드바 다시 붙이기" : "사이드바 떼어 내기"
        }
        title={
          wt.sidebarFolded
            ? "눌러서 사이드바 붙이기"
            : "눌러서 사이드바 떼어 내기"
        }
        onClick={() => wt.setSidebarFolded(!wt.sidebarFolded)}
        data-fold-toggle=""
        className="group absolute -bottom-0.5 left-0 z-10 hidden h-5 w-[calc(max(0px,(100%-1680px)/2)+256px)] cursor-pointer items-end border-0 bg-transparent p-0 @min-[1180px]/shell:flex"
      >
        <span
          data-fold-dots=""
          className="block w-full border-b-[3px] border-dotted border-border-strong transition-colors group-hover:border-ink/45 group-focus-visible:border-ink/45"
        />
        <span
          aria-hidden="true"
          data-fold-chev=""
          className={`absolute top-full left-1.5 mt-0.5 grid h-6 w-7 place-items-center text-border-strong transition-opacity duration-300 group-hover:text-ink/60 ${wt.sidebarFolded ? "opacity-100 delay-200" : "pointer-events-none opacity-0"}`}
        >
          <Icon name="chevRight" size={16} stroke={2.4} />
        </span>
      </button>
      <div className="shell-header grid min-h-[calc(var(--spacing-header)-1px)] @min-[1180px]/shell:min-h-(--spacing-header) grid-cols-[auto_minmax(0,1fr)_auto] items-center gap-x-6 gap-y-2 @max-[860px]/app:grid-cols-[auto_1fr_auto] @max-[860px]/app:gap-x-2 @max-[860px]/app:pt-3 @max-[860px]/app:pb-4 @min-[1180px]/shell:grid-cols-[minmax(240px,1fr)_minmax(0,640px)_minmax(240px,1fr)]">
        <div className="flex items-center gap-3 @max-[860px]/app:col-span-2 @max-[560px]/app:h-12 @min-[1180px]/shell:-ml-8 @min-[1180px]/shell:w-56 @min-[1180px]/shell:justify-center">
          <IconButton
            className="-ml-2 @max-[385px]/app:size-9 @min-[1180px]/shell:hidden"
            onClick={() => wt.setSide(true)}
            aria-label="메뉴 열기"
            aria-expanded={wt.side}
            aria-controls="mobile-sidebar"
          >
            <Icon name="menu" size={22} />
          </IconButton>
          <Wordmark interactive className="@min-[1180px]/shell:text-[32px]" />
        </div>
        <div className="w-full max-w-[640px] justify-self-center @max-[860px]/app:order-last @max-[860px]/app:col-span-3 @max-[860px]/app:max-w-none">
          <Suspense fallback={<SearchBar size="sm" />}>
            <HeaderSearch />
          </Suspense>
        </div>
        <div className="flex items-center justify-self-end gap-2 @max-[399px]/app:gap-1">
          {me && <NotificationMenu />}
          <Button
            variant="ink"
            className={cx(
              "transition-[color,background-color,scale]! duration-[380ms]! ease-[cubic-bezier(0.22,1,0.36,1)]! @max-[560px]/app:hidden",
              press.pressed && "scale-[.88]! bg-navy-700! text-white!",
            )}
            {...press.bind}
            onClick={register}
          >
            <Icon name="plus" size={16} stroke={2.2} />
            서비스 등록
          </Button>
          <IconButton
            className="@min-[561px]/app:hidden @max-[385px]/app:size-9"
            onClick={register}
            aria-label="서비스 등록"
          >
            <Icon name="plus" size={21} />
          </IconButton>
          {!wt.sessionReady ? (
            // 서버 세션을 확인하기 전에는 로그인 상태를 알 수 없으므로, 잘못된 버튼이 번쩍이지 않게 자리만 둔다
            <span aria-hidden className="h-[42px] w-[66px]" />
          ) : me ? (
            <div ref={ref} className="relative">
              <button
                className="flex items-center gap-1 rounded-pill p-1 text-muted"
                onClick={() => setOpen((o) => !o)}
                aria-label="프로필 메뉴"
                aria-haspopup="menu"
                aria-expanded={open}
              >
                <Avatar user={me} size={34} />
                <Icon name="chevDown" size={16} />
              </button>
              {(open || leaving) && (
                <div
                  className={cx(
                    "absolute top-[calc(100%+8px)] right-0 z-40 min-w-[248px] rounded-md border border-border bg-card p-1.5 shadow-pop",
                    leaving
                      ? "pointer-events-none animate-fold"
                      : "animate-unfold",
                  )}
                  role="menu"
                  inert={leaving}
                >
                  <button
                    type="button"
                    role="menuitem"
                    aria-label={`${me.nick} 마이페이지로 이동`}
                    className="flex w-full items-center gap-3 rounded-md px-3 pt-3 pb-3.5 text-left hover:bg-light focus-visible:bg-light"
                    onClick={() => {
                      setOpen(false);
                      wt.go("mypage");
                    }}
                  >
                    <Avatar user={me} size={44} />
                    <div className="min-w-0">
                      <div className="text-15 font-bold">{me.nick}</div>
                      <div className="font-mono text-12 text-muted">
                        @{me.handle}
                      </div>
                    </div>
                  </button>
                  <div className={popSep} />
                  {item("user", "마이페이지", () => wt.go("mypage"))}
                  {item(
                    "user",
                    "팀페이지",
                    () => wt.go("teams"),
                    wt.myTeams.length || undefined,
                  )}
                  <div className={popSep} />
                  {item("eye", "프로필 보기", () =>
                    wt.go("profile", { id: me.id }),
                  )}
                  {item("settings", "프로필 설정", () =>
                    wt.go("mypage", { tab: "settings" }),
                  )}
                  <div className={popSep} />
                  {item("grid", "서비스 관리", () => wt.go("manage"))}
                  {item("grid", "컬렉션 관리", () =>
                    wt.go("mypage", { tab: "collections", sub: "mine" }),
                  )}
                  {item("info", "1:1 문의", () => wt.go("support"))}
                  <div className={popSep} />
                  {item(
                    "logout",
                    "로그아웃",
                    () => {
                      wt.logout();
                    },
                    undefined,
                    true,
                  )}
                </div>
              )}
            </div>
          ) : (
            <Button
              variant="outline"
              className="@max-[385px]/app:px-2.5"
              onClick={() => wt.go("login", { back: wt.currentPath() })}
            >
              로그인
            </Button>
          )}
        </div>
      </div>
    </header>
  );
}
