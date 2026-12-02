"use client";

import type { Service } from "@/api/types";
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
        {!t.moderated && (
          <RouteLink
            to="team"
            params={{ id: t.id }}
            className={buttonClass({ variant: "ghost", size: "sm" })}
          >
            팀 프로필·구성원 보기
          </RouteLink>
        )}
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
