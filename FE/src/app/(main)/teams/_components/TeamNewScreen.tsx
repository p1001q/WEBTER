"use client";

import { Footer } from "@/components/layout/Footer";
import { Note } from "@/components/ui/Note";
import { TEAM_LIMITS } from "@/domain/team";
import { useWtUi } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { settingsLayoutClass } from "../../_components/formStyles";
import { TeamForm } from "./TeamForm";

/** 새 팀 만들기. 서비스 없이도 만들 수 있다(컬렉션 전용 팀 등) */
export function TeamNewScreen() {
  const wt = useWtUi();
  return (
    <>
      <div className="page-wrap">
        <ListHead
          title="팀 만들기"
          desc="팀을 만들면 구성원이 서비스와 컬렉션을 함께 관리할 수 있어요."
        />
        <div className={settingsLayoutClass}>
          <TeamForm onSaved={(t) => wt.go("team", { id: t.id })} />
          <aside className="flex flex-col gap-3">
            <Note>
              하루에 팀을 {TEAM_LIMITS.createPerDay}개까지 만들 수 있고, 한
              회원이 속할 수 있는 팀은 {TEAM_LIMITS.teamsPerUser}개까지예요.
            </Note>
            <Note>
              팀을 만든 사람이 팀 소유자가 돼요. 팀 구성원 명단은 누구에게나
              공개돼요.
            </Note>
          </aside>
        </div>
      </div>
      <Footer />
    </>
  );
}
