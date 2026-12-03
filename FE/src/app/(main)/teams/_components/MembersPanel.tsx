"use client";

import { useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { teamApi } from "@/api/teams";
import type { TeamDetail, TeamMemberView, TeamRole } from "@/api/teamTypes";
import { ConfirmDeleteModal } from "@/components/modals/ConfirmDeleteModal";
import { Avatar } from "@/components/ui/Avatar";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { RouteLink } from "@/components/ui/RouteLink";
import { selectClass } from "@/components/ui/field";
import {
  canRemoveMember,
  isTeamOwner,
  lastOwnerBlock,
  ROLE_LABEL,
  TEAM_LIMITS,
} from "@/domain/team";
import { usePagedList } from "@/lib/usePagedList";
import { useWt } from "@/providers/context";
import { sectionClass } from "../../_components/formStyles";

type Row = TeamMemberView & { id: string };

/** 구성원 목록과 역할 변경·제거. 역할 변경은 팀 소유자만, 제거는 팀 소유자(누구든)·팀 관리자(일반 팀원만) */
export function MembersPanel({
  team,
  onChanged,
}: {
  team: TeamDetail;
  onChanged: () => void;
}) {
  const wt = useWt();
  const owner = isTeamOwner(team.role);
  const list = usePagedList<Row>(
    (page) =>
      teamApi.members(team.id, page).then((p) => ({
        ...p,
        items: p.items.map((m) => ({ ...m, id: m.user.id })),
      })),
    `m|${team.id}|${team.memberCount}`,
  );
  const [busy, setBusy] = useState<string | null>(null);
  const [pending, setPending] = useState<
    { kind: "remove"; m: Row } | { kind: "role"; m: Row; role: TeamRole } | null
  >(null);
  const run = async (
    id: string,
    what: string,
    request: () => Promise<void>,
  ) => {
    setBusy(id);
    try {
      await request();
      list.reload();
      onChanged();
      return true;
    } catch (e) {
      wt.toast(failureText(what, toApiError(e)), { err: true });
      return false;
    } finally {
      setBusy(null);
    }
  };
  const setRole = (m: Row, role: TeamRole) => {
    const block =
      role !== "OWNER" ? lastOwnerBlock(list.items, m.role, "demote") : null;
    if (block) return wt.toast(block, { err: true });
    // 내 역할을 낮추거나 다른 사람을 팀 소유자로 지정하는 일은 확인을 받는다
    if (m.user.id === wt.me?.id || role === "OWNER")
      return setPending({ kind: "role", m, role });
    void run(m.user.id, "역할을 바꾸지", async () => {
      await teamApi.setRole(team.id, m.user.id, role);
      wt.toast(`${m.user.nickname} 님을 ${ROLE_LABEL[role]}(으)로 바꿨어요.`);
    });
  };
  return (
    <div className={`${sectionClass} gap-4`}>
      <Note>
        구성원 {team.memberCount}/{TEAM_LIMITS.members}명. 구성원 명단은 팀
        프로필에서 누구에게나 공개돼요.
      </Note>
      {list.status === "loading" ? (
        <p className="text-muted" aria-busy="true">
          불러오는 중…
        </p>
      ) : list.status === "error" ? (
        <div role="alert" className="py-6 text-center">
          <p className="mb-3 text-text-2">구성원을 불러오지 못했어요.</p>
          <Button variant="ghost" onClick={list.retry}>
            다시 시도
          </Button>
        </div>
      ) : (
        <ul className="m-0 flex list-none flex-col gap-2 p-0">
          {list.items.map((m) => {
            const blockDemote = lastOwnerBlock(list.items, m.role, "demote");
            const removable =
              canRemoveMember(team.role, m.role) &&
              m.user.id !== wt.me?.id &&
              !lastOwnerBlock(list.items, m.role, "remove");
            return (
              <li
                key={m.user.id}
                className="flex flex-wrap items-center gap-3 rounded-lg border border-border px-4 py-3"
              >
                <RouteLink
                  to="profile"
                  params={{ id: m.user.id }}
                  className="flex min-w-0 flex-1 items-center gap-3 hover:underline"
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
                    size={36}
                  />
                  <span className="min-w-0">
                    <b className="block truncate">{m.user.nickname}</b>
                    <span className="font-mono text-12 text-muted">
                      @{m.user.username}
                    </span>
                  </span>
                </RouteLink>
                {owner ? (
                  <select
                    className={`${selectClass} w-[120px]`}
                    aria-label={`${m.user.nickname} 역할`}
                    value={m.role}
                    disabled={busy === m.user.id || !!blockDemote}
                    title={blockDemote ?? undefined}
                    onChange={(e) => setRole(m, e.target.value as TeamRole)}
                  >
                    {(["OWNER", "ADMIN", "MEMBER"] as const).map((r) => (
                      <option key={r} value={r}>
                        {ROLE_LABEL[r]}
                      </option>
                    ))}
                  </select>
                ) : (
                  <span className="rounded-pill bg-light px-2.5 py-1 text-12 font-semibold">
                    {ROLE_LABEL[m.role]}
                  </span>
                )}
                {removable && (
                  <Button
                    variant="ghost"
                    size="sm"
                    disabled={busy === m.user.id}
                    onClick={() => setPending({ kind: "remove", m })}
                  >
                    내보내기
                  </Button>
                )}
              </li>
            );
          })}
        </ul>
      )}
      {list.hasMore && (
        <Button
          variant="ghost"
          className="self-center"
          disabled={list.more === "loading"}
          onClick={list.loadMore}
        >
          {list.more === "loading" ? "불러오는 중…" : "더 보기"}
        </Button>
      )}
      {pending?.kind === "remove" && (
        <ConfirmDeleteModal
          title="구성원을 내보낼까요?"
          body={`${pending.m.user.nickname} 님이 팀에서 제외돼요. 가입 코드가 유효하면 다시 가입할 수 있어요.`}
          confirm="내보내기"
          onClose={() => setPending(null)}
          onConfirm={() =>
            run(pending.m.user.id, "구성원을 내보내지", async () => {
              await teamApi.removeMember(team.id, pending.m.user.id);
              wt.toast("구성원을 내보냈어요.");
            })
          }
        />
      )}
      {pending?.kind === "role" && (
        <ConfirmDeleteModal
          title="역할을 바꿀까요?"
          body={
            pending.role === "OWNER"
              ? `${pending.m.user.nickname} 님이 즉시 팀 소유자가 돼요. 상대의 수락은 필요 없고 알림이 가요.`
              : "내 역할을 낮추면 팀 소유자 전용 기능(공개 아이디 변경·역할 변경·팀 삭제 등)을 쓸 수 없어요."
          }
          confirm="역할 변경"
          onClose={() => setPending(null)}
          onConfirm={() =>
            run(pending.m.user.id, "역할을 바꾸지", async () => {
              await teamApi.setRole(team.id, pending.m.user.id, pending.role);
              wt.toast("역할을 바꿨어요.");
            })
          }
        />
      )}
    </div>
  );
}
