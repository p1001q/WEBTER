"use client";

import { useRef, useState } from "react";
import { createPortal } from "react-dom";
import { teamApi } from "@/api/teams";
import type { TeamDetail, TeamSummary } from "@/api/teamTypes";
import { RouteLink } from "@/components/ui/RouteLink";
import { TeamAvatar } from "@/components/ui/TeamAvatar";

/** 팀 아이콘에 마우스를 올리면 뜨는 요약 카드: 팀 이름·아이디, 한 줄 소개, 서비스 수, 팀원 수 */
function TeamBadge({ team }: { team: TeamSummary }) {
  const box = useRef<HTMLAnchorElement>(null);
  const [pos, setPos] = useState<{ top: number; left: number } | null>(null);
  const [detail, setDetail] = useState<TeamDetail | null>(null);
  const requested = useRef(false);
  const show = () => {
    const r = box.current?.getBoundingClientRect();
    if (r)
      setPos({
        top: r.bottom + 10,
        left: Math.max(12, Math.min(r.left - 8, window.innerWidth - 332)),
      });
    if (!requested.current) {
      requested.current = true;
      teamApi
        .get(team.id)
        .then(setDetail)
        .catch(() => {});
    }
  };
  return (
    <>
      <RouteLink
        ref={box}
        to="team"
        params={{ id: team.id }}
        aria-label={`${team.name} 팀`}
        className="block rounded-md ring-1 ring-border transition hover:-translate-y-0.5 hover:ring-border-strong"
        onMouseEnter={show}
        onFocus={show}
        onMouseLeave={() => setPos(null)}
        onBlur={() => setPos(null)}
      >
        <TeamAvatar team={team} size={44} />
      </RouteLink>
      {pos &&
        createPortal(
          <div
            role="tooltip"
            style={{ top: pos.top, left: pos.left }}
            className="animate-pop pointer-events-none fixed z-50 w-[320px] max-w-[calc(100vw-24px)] rounded-lg border border-border bg-card shadow-pop"
          >
            <div className="flex items-center gap-3 px-4 py-3.5">
              <TeamAvatar team={team} size={44} />
              <div className="min-w-0">
                <b className="truncate text-14">{team.name}</b>
                {team.publicId && (
                  <span className="ml-1.5 font-mono text-12 text-muted">
                    @{team.publicId}
                  </span>
                )}
                <p className="m-0 mt-0.5 truncate text-13 text-text-2">
                  {detail
                    ? detail.bio || "한 줄 소개가 없어요"
                    : "불러오는 중…"}
                </p>
              </div>
            </div>
            <div className="flex items-center gap-4 border-t border-border px-4 py-2.5 text-13 text-muted">
              <span>
                서비스{" "}
                <b className="text-ink">{detail ? detail.serviceCount : "–"}</b>
              </span>
              <span>
                팀원 <b className="text-ink">{team.memberCount}</b>명
              </span>
            </div>
          </div>,
          document.body,
        )}
    </>
  );
}

/** 팀원으로 속한 팀들을 아이콘으로 한 줄에 늘어놓는다(GitHub 조직 목록처럼) */
export function TeamBadges({ teams }: { teams: TeamSummary[] }) {
  if (!teams.length) return null;
  return (
    <section
      className="mb-5"
      aria-label="팀원으로 속한 팀"
      data-component="profile-teams"
    >
      <h2 className="m-0 mb-2.5 text-14 font-bold">팀원으로 속한 팀</h2>
      <div className="flex flex-wrap gap-2">
        {teams.map((t) => (
          <TeamBadge key={t.id} team={t} />
        ))}
      </div>
    </section>
  );
}
