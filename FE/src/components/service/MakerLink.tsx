"use client";

import { useState } from "react";
import type { Service } from "@/api/types";
import { teamApi } from "@/api/teams";
import type { TeamMemberView } from "@/api/teamTypes";
import { Avatar } from "@/components/ui/Avatar";
import { buttonClass } from "@/components/ui/Button";
import { RouteLink } from "@/components/ui/RouteLink";
import { TeamAvatar } from "@/components/ui/TeamAvatar";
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
  const wt = useWt();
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
        {!t.moderated && <TeamMembersAccordion teamId={t.id} />}
      </div>
    );
  }
  const owner = wt.users[s.owner];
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

/** 카드에 보이는 팀 구성원 수. 넘으면 더보기로 팀 프로필에 보낸다 */
const MEMBER_PREVIEW = 5;

/** 제작자 카드 아래에서 열고 닫는 팀 구성원 목록. 프로필 이동과는 별개의 버튼이다 */
function TeamMembersAccordion({ teamId }: { teamId: string }) {
  const [open, setOpen] = useState(false);
  const [state, setState] = useState<
    | { status: "idle" | "loading" | "error" }
    | { status: "ready"; items: TeamMemberView[]; total: number }
  >({ status: "idle" });
  const load = () => {
    setState({ status: "loading" });
    teamApi
      .members(teamId, 0)
      .then((p) =>
        setState({ status: "ready", items: p.items, total: p.total }),
      )
      .catch(() => setState({ status: "error" }));
  };
  const toggle = () => {
    const next = !open;
    setOpen(next);
    if (next && (state.status === "idle" || state.status === "error")) load();
  };
  const id = `team-members-${teamId}`;
  return (
    <div>
      <button
        type="button"
        className={`${buttonClass({ variant: "ghost", size: "sm" })} w-full justify-center`}
        aria-expanded={open}
        aria-controls={id}
        onClick={toggle}
      >
        팀 구성원 보기
      </button>
      <div id={id} hidden={!open} className="mt-2">
        {state.status === "loading" && (
          <p className="m-0 text-13 text-muted" role="status">
            불러오는 중…
          </p>
        )}
        {state.status === "error" && (
          <p className="m-0 text-13 text-muted" role="alert">
            구성원을 불러오지 못했어요.{" "}
            <button type="button" className="underline" onClick={load}>
              다시 시도
            </button>
          </p>
        )}
        {state.status === "ready" && (
          <>
            {state.items.length === 0 ? (
              <p className="m-0 text-13 text-muted">구성원이 없어요.</p>
            ) : (
              <ul className="m-0 flex list-none flex-col gap-1 p-0">
                {state.items.slice(0, MEMBER_PREVIEW).map((m) => (
                  <li key={m.user.id}>
                    <RouteLink
                      to="profile"
                      params={{ id: m.user.id }}
                      className="flex min-w-0 items-center gap-2.5 rounded-md px-1 py-1.5 hover:bg-light"
                    >
                      <Avatar
                        user={{
                          id: m.user.id,
                          nick: m.user.nickname,
                          handle: m.user.username,
                          color: "#E3E8F0",
                          bio: "",
                          links: [],
                          avatarImg: m.user.avatarUrl,
                        }}
                        size={28}
                      />
                      <span className="min-w-0">
                        <b className="block truncate text-13">
                          {m.user.nickname}
                        </b>
                        <span className="font-mono text-11 text-muted">
                          @{m.user.username}
                        </span>
                      </span>
                    </RouteLink>
                  </li>
                ))}
              </ul>
            )}
            {state.total > MEMBER_PREVIEW && (
              <RouteLink
                to="team"
                params={{ id: teamId }}
                className="mt-1 inline-block text-13 font-semibold text-ink underline"
              >
                더보기
              </RouteLink>
            )}
          </>
        )}
      </div>
    </div>
  );
}
