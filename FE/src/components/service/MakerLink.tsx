"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import type { Service } from "@/api/types";
import { teamApi } from "@/api/teams";
import type { TeamMemberView } from "@/api/teamTypes";
import { Avatar } from "@/components/ui/Avatar";
import { buttonClass } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { RouteLink } from "@/components/ui/RouteLink";
import { TeamAvatar } from "@/components/ui/TeamAvatar";
import { cx } from "@/lib/cx";
import { useWt } from "@/providers/context";

/**
 * 서비스의 제작자(개인 또는 팀) 한 줄. 개인은 프로필, 팀은 팀 프로필로 연결한다.
 * 제재된 팀은 "비공개된 팀"으로만 보이고 연결하지 않는다.
 */
export function MakerLink({
  s,
  size = 26,
  className = "group inline-flex min-w-0 items-center gap-1.5 text-14 text-ink",
}: {
  s: Service;
  size?: number;
  className?: string;
}) {
  const wt = useWt();
  if (s.team) {
    const body = (
      <>
        <TeamAvatar team={s.team} size={size} />
        <b className="min-w-0 truncate font-bold group-hover:underline">
          {s.team.name}
        </b>
      </>
    );
    return s.team.moderated ? (
      <span className={className}>{body}</span>
    ) : (
      <RouteLink to="team" params={{ id: s.team.id }} className={className}>
        {body}
      </RouteLink>
    );
  }
  const owner = wt.users[s.owner];
  if (!owner) return null;
  return (
    <RouteLink to="profile" params={{ id: owner.id }} className={className}>
      <Avatar user={owner} size={size} />
      <b className="min-w-0 truncate font-bold group-hover:underline">
        {owner.nick}
      </b>
    </RouteLink>
  );
}

/** 서비스 상세의 제작자 카드 본문. 팀이면 팀 이름·공개 아이디와 구성원 안내를 보여 준다 */
export function MakerCardBody({ s }: { s: Service }) {
  if (s.team) {
    const t = s.team;
    const head = (
      <>
        <TeamAvatar team={t} size={48} />
        <div className="min-w-0">
          <b>{t.name}</b>
          {t.publicId && (
            <div className="font-mono text-12 text-muted">@{t.publicId}</div>
          )}
        </div>
      </>
    );
    return (
      <div className="flex flex-col gap-2">
        {t.moderated ? (
          <div className="flex min-w-0 items-center gap-3">{head}</div>
        ) : (
          <RouteLink
            to="team"
            params={{ id: t.id }}
            className="flex min-w-0 items-center gap-3 hover:underline"
          >
            {head}
          </RouteLink>
        )}
        {!t.moderated && <TeamMemberStack teamId={t.id} />}
      </div>
    );
  }
  return <PersonalMakerCard s={s} />;
}

/**
 * 개인 제작자 카드. 서비스 응답의 제작자 정보에는 소개·사진이 없을 수 있어, 카드가 보일 때 공개 프로필을 한 번 받아 채운다
 * (프로필을 먼저 방문해 이미 받았다면 다시 받지 않는다). 받지 못해도 있는 정보로 그대로 보여 준다.
 */
function PersonalMakerCard({ s }: { s: Service }) {
  const wt = useWt();
  const { loadProfile } = wt;
  const owner = wt.users[s.owner];
  const needsProfile = !!owner && !owner.profileLoaded;
  useEffect(() => {
    if (needsProfile) void loadProfile(s.owner).catch(() => {});
  }, [needsProfile, loadProfile, s.owner]);
  if (!owner) return null;
  return (
    <div className="flex flex-col gap-3">
      <RouteLink
        to="profile"
        params={{ id: owner.id }}
        className="flex min-w-0 items-center gap-3 hover:underline"
      >
        <Avatar user={owner} size={48} />
        <div className="min-w-0">
          <b>{owner.nick}</b>
          <div className="font-mono text-12 text-muted">@{owner.handle}</div>
        </div>
      </RouteLink>
      <p className="m-0 text-[13.5px] text-text-2">{owner.bio}</p>
      <RouteLink
        to="profile"
        params={{ id: owner.id }}
        className={buttonClass({ variant: "ghost", size: "sm" })}
      >
        프로필 보기
      </RouteLink>
    </div>
  );
}

/** 겹쳐 보여 주는 팀 구성원 사진 수 */
const STACK_SHOWN = 5;

const memberUser = (m: TeamMemberView) => ({
  id: m.user.id,
  nick: m.user.nickname,
  handle: m.user.username,
  color: "#E3E8F0",
  bio: "",
  links: [],
  avatarImg: m.user.avatarUrl,
});

/**
 * 팀 아래에 구성원 프로필 사진이 옹기종기 겹쳐 놓이고, 누르면 구성원이 사진과 이름으로 펼쳐진다.
 * 구성원은 처음 보일 때 한 번 불러온다. 사진 한 장을 누르면 그 구성원의 프로필로 간다.
 */
function TeamMemberStack({ teamId }: { teamId: string }) {
  const [open, setOpen] = useState(false);
  const [pos, setPos] = useState({ top: 0, left: 0 });
  const pop = useRef<HTMLDivElement>(null);
  const [state, setState] = useState<
    | { status: "loading" }
    | { status: "error" }
    | { status: "ready"; items: TeamMemberView[]; total: number }
  >({ status: "loading" });
  const box = useRef<HTMLDivElement>(null);
  const load = useCallback(() => {
    setState({ status: "loading" });
    teamApi
      .members(teamId, 0)
      .then((p) =>
        setState({ status: "ready", items: p.items, total: p.total }),
      )
      .catch(() => setState({ status: "error" }));
  }, [teamId]);
  useEffect(() => {
    // 구성원 사진을 보이려면 처음 한 번 불러와야 한다
    // eslint-disable-next-line react-hooks/set-state-in-effect
    load();
  }, [load]);
  useEffect(() => {
    if (!open) return;
    const down = (e: MouseEvent) => {
      const t = e.target as Node;
      if (!box.current?.contains(t) && !pop.current?.contains(t))
        setOpen(false);
    };
    const key = (e: KeyboardEvent) => e.key === "Escape" && setOpen(false);
    const close = () => setOpen(false);
    document.addEventListener("mousedown", down);
    document.addEventListener("keydown", key);
    // 팝오버는 화면에 고정해 그리므로 스크롤·크기 변경 때는 닫는다
    window.addEventListener("scroll", close, true);
    window.addEventListener("resize", close);
    return () => {
      document.removeEventListener("mousedown", down);
      document.removeEventListener("keydown", key);
      window.removeEventListener("scroll", close, true);
      window.removeEventListener("resize", close);
    };
  }, [open]);
  if (state.status === "error")
    return (
      <p className="m-0 text-13 text-muted" role="alert">
        구성원을 불러오지 못했어요.{" "}
        <button type="button" className="underline" onClick={load}>
          다시 시도
        </button>
      </p>
    );
  if (state.status === "loading")
    return (
      <div className="flex h-9 items-center" aria-hidden="true">
        <span className="size-8 animate-pulse rounded-full bg-light" />
      </div>
    );
  if (state.items.length === 0) return null;
  const extra = state.total - Math.min(state.items.length, STACK_SHOWN);
  const id = `team-members-${teamId}`;
  return (
    <div ref={box} className="relative">
      <button
        type="button"
        className="flex items-center rounded-pill p-1 pr-2 hover:bg-light"
        aria-expanded={open}
        aria-controls={id}
        aria-label={`팀 구성원 ${state.total}명 보기`}
        onClick={() => {
          const r = box.current?.getBoundingClientRect();
          if (r) {
            setPos({
              top: Math.min(r.bottom + 8, window.innerHeight - 260),
              left: Math.max(12, Math.min(r.left, window.innerWidth - 312)),
            });
          }
          setOpen((v) => !v);
        }}
      >
        <span className="flex">
          {state.items.slice(0, STACK_SHOWN).map((m, i) => (
            <span
              key={m.user.id}
              className={cx(
                "rounded-full ring-2 ring-card transition-transform duration-200",
                i > 0 && "-ml-2.5",
                !open && "hover:-translate-y-0.5",
              )}
              style={{ zIndex: STACK_SHOWN - i }}
            >
              <Avatar user={memberUser(m)} size={32} />
            </span>
          ))}
        </span>
        {extra > 0 && (
          <span className="ml-2 font-mono text-12 text-muted">+{extra}</span>
        )}
      </button>
      {open &&
        createPortal(
          <div
            ref={pop}
            id={id}
            role="group"
            aria-label="팀 구성원"
            style={{ top: pos.top, left: pos.left }}
            className="animate-pop fixed z-50 w-[300px] max-w-[calc(100vw-24px)] rounded-lg border border-border bg-card p-4 shadow-pop"
          >
            <div className="mb-3 flex items-center justify-between text-13">
              <b>팀 구성원 {state.total}명</b>
              <button
                type="button"
                className="grid size-6 place-items-center rounded-full text-muted hover:bg-light hover:text-ink"
                aria-label="닫기"
                onClick={() => setOpen(false)}
              >
                <Icon name="close" size={14} stroke={2} />
              </button>
            </div>
            <ul className="m-0 grid list-none grid-cols-3 gap-x-2 gap-y-3 p-0">
              {state.items.map((m) => (
                <li key={m.user.id} className="min-w-0">
                  <RouteLink
                    to="profile"
                    params={{ id: m.user.id }}
                    className="flex flex-col items-center gap-1.5 rounded-md p-1 hover:bg-light"
                  >
                    <Avatar user={memberUser(m)} size={44} />
                    <span className="w-full truncate text-center text-12 font-semibold">
                      {m.user.nickname}
                    </span>
                  </RouteLink>
                </li>
              ))}
            </ul>
            {state.total > state.items.length && (
              <RouteLink
                to="team"
                params={{ id: teamId }}
                className="mt-3 inline-block text-13 font-semibold text-ink underline"
              >
                전체 보기
              </RouteLink>
            )}
          </div>,
          document.body,
        )}
    </div>
  );
}
