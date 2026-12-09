"use client";

import type { User } from "@/api/types";
import { TeamInvitePicker } from "./TeamInvitePicker";
import { teamApi } from "@/api/teams";
import type { TeamSummary } from "@/api/teamTypes";
import { FieldMessage } from "@/components/ui/FieldMessage";
import {
  counterClass,
  fieldClass,
  helpClass,
  inputClass,
  labelClass,
  requiredMarkClass,
  selectClass,
} from "@/components/ui/field";
import { TEAM_LIMITS } from "@/domain/team";
import type { handleCheck as handleCheckFn } from "@/domain/validation";
import { cx } from "@/lib/cx";
import type { FormState } from "./serviceFormState";

/**
 * 서비스를 팀으로 등록할 때의 팀 선택과 새 팀 만들기 입력(팀 이름·공개 아이디).
 * 폼 값은 서비스 폼이 갖고, 이 컴포넌트는 그 값을 바꾸는 입력만 그린다. 새 팀은 서비스 등록에 성공할 때 함께 만들어진다.
 */
export function TeamOwnerFields({
  idPrefix,
  f,
  set,
  myTeams,
  touched,
  nameError,
  handleCheck,
  takenHandle,
  setTakenHandle,
  invitees,
  setInvitees,
}: {
  idPrefix: string;
  f: FormState;
  set: <K extends keyof FormState>(k: K, v: FormState[K]) => void;
  myTeams: readonly TeamSummary[];
  touched: boolean;
  nameError: string | null;
  handleCheck: ReturnType<typeof handleCheckFn>;
  /** 서버가 이미 쓰고 있다고 알려 준 새 팀 공개 아이디 */
  takenHandle: string;
  setTakenHandle: (handle: string) => void;
  invitees: readonly User[];
  setInvitees: (next: User[]) => void;
}) {
  return (
    <div className={fieldClass} data-component="team-owner">
      <label className={labelClass} htmlFor={idPrefix + "f-team"}>
        팀 <span className={requiredMarkClass}>*</span>
      </label>
      <select
        id={idPrefix + "f-team"}
        className={selectClass}
        value={f.teamChoice}
        onChange={(e) => set("teamChoice", e.target.value)}
      >
        <option value="">팀을 선택하세요</option>
        {myTeams.map((t) => (
          <option key={t.id} value={t.id}>
            {t.name}
          </option>
        ))}
        <option value="new">새 팀 만들기</option>
      </select>
      <p className={helpClass}>
        소속 팀의 구성원은 모두 이 서비스를 함께 관리할 수 있어요. 새 팀은
        서비스 등록에 성공할 때 함께 만들어져요.
      </p>
      {f.teamChoice === "new" && (
        <div className="flex flex-col gap-3">
          <div className={fieldClass}>
            <label className={labelClass} htmlFor={idPrefix + "f-nt-name"}>
              팀 이름 <span className={requiredMarkClass}>*</span>
              <span className={counterClass}>
                {f.newTeamName.length}/{TEAM_LIMITS.nameMax}
              </span>
            </label>
            <input
              id={idPrefix + "f-nt-name"}
              className={cx(inputClass, touched && nameError && "border-wine!")}
              maxLength={TEAM_LIMITS.nameMax}
              value={f.newTeamName}
              onChange={(e) => set("newTeamName", e.target.value)}
              placeholder="예: 얼렁뚱땅"
            />
            {touched && nameError && (
              <FieldMessage state="err">{nameError}</FieldMessage>
            )}
          </div>
          <div className={fieldClass}>
            <label className={labelClass} htmlFor={idPrefix + "f-nt-id"}>
              팀 공개 아이디 <span className={requiredMarkClass}>*</span>
            </label>
            <input
              id={idPrefix + "f-nt-id"}
              className={cx(
                inputClass,
                "font-mono",
                f.newTeamHandle && handleCheck.state !== "ok" && "border-wine!",
              )}
              value={f.newTeamHandle}
              onChange={(e) =>
                set("newTeamHandle", e.target.value.toLowerCase())
              }
              onBlur={async () => {
                const h = f.newTeamHandle;
                if (handleCheck.state !== "ok") return;
                try {
                  if (!(await teamApi.handleAvailable(h))) setTakenHandle(h);
                } catch {
                  // 확인하지 못해도 등록할 때 서버가 다시 검사한다
                }
              }}
              placeholder="예: team.name"
            />
            {takenHandle === f.newTeamHandle && f.newTeamHandle && (
              <FieldMessage state="err">
                이미 사용 중인 공개 아이디예요.
              </FieldMessage>
            )}
            {(f.newTeamHandle || touched) && handleCheck.state !== "ok" && (
              <FieldMessage state="err">{handleCheck.msg}</FieldMessage>
            )}
            <p className={helpClass}>
              회원 아이디와 같은 규칙이에요. 이미 쓰는 아이디면 등록할 때 알려
              드려요.
            </p>
          </div>
          <TeamInvitePicker value={invitees} onChange={setInvitees} />
        </div>
      )}
    </div>
  );
}
