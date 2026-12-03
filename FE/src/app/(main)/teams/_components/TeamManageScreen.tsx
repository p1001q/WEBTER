"use client";

import { useState } from "react";
import { teamApi } from "@/api/teams";
import type { TeamDetail } from "@/api/teamTypes";
import { Footer } from "@/components/layout/Footer";
import { LoadView } from "@/components/layout/LoadView";
import { Restricted } from "@/components/layout/Restricted";
import { RouteLink } from "@/components/ui/RouteLink";
import { Tabs } from "@/components/ui/Tabs";
import { canManageTeam, isTeamOwner } from "@/domain/team";
import { useLoad } from "@/lib/useLoad";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { settingsLayoutClass } from "../../_components/formStyles";
import { DangerPanel } from "./DangerPanel";
import { InvitePanel } from "./InvitePanel";
import { JoinCodePanel } from "./JoinCodePanel";
import { MembersPanel } from "./MembersPanel";
import { TeamForm } from "./TeamForm";
import { PublicIdPanel } from "./PublicIdPanel";

type Tab = "info" | "members" | "invite" | "code" | "danger";

/** 팀 관리. 팀 소유자·팀 관리자만 들어올 수 있고, 팀 소유자 전용 항목(공개 아이디·역할·삭제)은 팀 소유자에게만 보인다 */
export function TeamManageScreen({ id }: { id: string }) {
  const wt = useWt();
  const state = useLoad(() => teamApi.get(id), `${id}|${wt.me?.id ?? ""}`);
  return (
    <>
      <LoadView
        state={state}
        retry={state.retry}
        notFoundTitle="팀을 찾을 수 없어요"
        notFoundDesc="삭제되었거나 볼 수 없는 팀이에요."
      >
        {(team) =>
          canManageTeam(team.role) && team.manage ? (
            <Manage team={team} reload={state.reload} />
          ) : (
            <Restricted
              title="팀 관리 권한이 없어요"
              desc="팀 소유자와 팀 관리자만 팀을 관리할 수 있어요."
            />
          )
        }
      </LoadView>
      <Footer />
    </>
  );
}

function Manage({ team, reload }: { team: TeamDetail; reload: () => void }) {
  const wt = useWt();
  const owner = isTeamOwner(team.role);
  const [tab, setTab] = useState<Tab>("info");
  const items: [Tab, string][] = [
    ["info", "정보"],
    ["members", "구성원"],
    ["invite", "초대"],
    ["code", "가입 코드"],
    ...(owner ? ([["danger", "삭제·유지"]] as [Tab, string][]) : []),
  ];
  return (
    <div className="page-wrap">
      <ListHead
        title={`${team.name} 관리`}
        desc="팀 정보, 구성원, 초대와 가입 코드를 관리해요."
        action={
          <RouteLink
            to="team"
            params={{ id: team.id }}
            className="mr-4 ml-auto text-13 font-medium whitespace-nowrap text-muted underline underline-offset-[3px] hover:text-ink"
          >
            팀 프로필 보기
          </RouteLink>
        }
      />
      <div className="mb-5">
        <Tabs value={tab} onChange={setTab} items={items} />
      </div>
      {tab === "info" && (
        <div className="flex flex-col gap-6">
          <div className={settingsLayoutClass}>
            <TeamForm team={team} onSaved={reload} />
          </div>
          {owner && <PublicIdPanel team={team} onChanged={reload} />}
        </div>
      )}
      {tab === "members" && (
        <MembersPanel
          team={team}
          onChanged={() => {
            reload();
            void wt.reloadMyTeams();
          }}
        />
      )}
      {tab === "invite" && <InvitePanel team={team} />}
      {tab === "code" && <JoinCodePanel team={team} />}
      {tab === "danger" && owner && <DangerPanel team={team} onKept={reload} />}
    </div>
  );
}
