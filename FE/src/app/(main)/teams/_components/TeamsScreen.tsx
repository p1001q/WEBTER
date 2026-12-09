"use client";

import { useState } from "react";
import { teamApi } from "@/api/teams";
import type { TeamSummary } from "@/api/teamTypes";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { Button, buttonClass } from "@/components/ui/Button";
import { EmptyState } from "@/components/ui/EmptyState";
import { RouteLink } from "@/components/ui/RouteLink";
import { TeamAvatar } from "@/components/ui/TeamAvatar";
import { canManageTeam, ROLE_LABEL } from "@/domain/team";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { TeamCreateModal, TeamJoinModal } from "./TeamModals";

function TeamRow({ t }: { t: TeamSummary }) {
  return (
    <li className="flex min-w-0 flex-col gap-3 rounded-lg border border-border bg-card px-4 py-3.5">
      <RouteLink
        to="team"
        params={{ id: t.id }}
        className="flex min-w-0 items-center gap-3 hover:underline"
      >
        <TeamAvatar team={t} size={44} />
        <span className="min-w-0">
          <b className="block truncate">{t.name}</b>
          <span className="block truncate font-mono text-12 text-muted">
            {t.publicId ? `@${t.publicId}` : "공개 아이디 없음"} · 구성원{" "}
            {t.memberCount}명
          </span>
        </span>
      </RouteLink>
      <div className="flex items-center justify-between gap-2">
        <span className="rounded-pill bg-light px-2.5 py-1 text-12 font-semibold">
          {t.role ? ROLE_LABEL[t.role] : ""}
        </span>
        {canManageTeam(t.role) && (
          <RouteLink
            to="teamManage"
            params={{ id: t.id }}
            className={buttonClass({ variant: "ghost", size: "sm" })}
          >
            관리
          </RouteLink>
        )}
      </div>
    </li>
  );
}

/** 내가 속한 팀 목록과 팀 만들기·가입 코드 입력 진입 */
export function TeamsScreen() {
  const wt = useWt();
  const state = useLoad(() => teamApi.myTeams(), wt.me?.id ?? "");
  // 가입 코드 입력·팀 만들기는 이 화면 위의 모달에서 하고, 끝나면 목록을 다시 받는다
  const [modal, setModal] = useState<"join" | "new" | null>(null);
  return (
    <>
      {modal === "join" && (
        <TeamJoinModal
          onClose={() => setModal(null)}
          onDone={() => {
            setModal(null);
            state.reload();
          }}
        />
      )}
      {modal === "new" && (
        <TeamCreateModal
          onClose={() => setModal(null)}
          onDone={(t) => {
            setModal(null);
            void wt.reloadMyTeams();
            wt.toast(`${t.name} 팀을 만들었어요.`);
            state.reload();
          }}
        />
      )}
      <LoadView state={state} retry={state.retry}>
        {(data) => (
          <div className="page-wrap">
            <ListHead
              title="팀페이지"
              desc="속한 팀을 모아 보고, 팀 서비스와 컬렉션을 함께 관리해요."
            />
            {/* 버튼은 제목 아래에, 소속·생성 한도는 같은 줄 오른쪽에 글자로만 보인다 */}
            <div className="mb-4 flex flex-wrap items-center gap-x-4 gap-y-2">
              <div className="flex gap-2">
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => setModal("join")}
                >
                  가입 코드 입력
                </Button>
                <Button size="sm" onClick={() => setModal("new")}>
                  팀 만들기
                </Button>
              </div>
              <p className="m-0 ml-auto text-13 text-muted">
                소속 팀 {data.items.length}/{data.teamLimit}개 · 오늘 만든 팀{" "}
                {data.createdToday}/{data.createLimit}개
              </p>
            </div>
            {data.items.length ? (
              <ul className="m-0 grid list-none grid-cols-3 gap-3 p-0 @max-[1100px]/app:grid-cols-2 @max-[560px]/app:grid-cols-1">
                {data.items.map((t) => (
                  <TeamRow key={t.id} t={t} />
                ))}
              </ul>
            ) : (
              <EmptyState
                icon="user"
                title="아직 속한 팀이 없어요"
                desc="팀을 만들거나 가입 코드로 팀에 가입할 수 있어요."
                action="팀 만들기"
                onAction={() => setModal("new")}
              />
            )}
          </div>
        )}
      </LoadView>
      <Footer />
    </>
  );
}
