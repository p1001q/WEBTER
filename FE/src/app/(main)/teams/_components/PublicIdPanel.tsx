"use client";

import { useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { teamApi } from "@/api/teams";
import type { TeamDetail } from "@/api/teamTypes";
import { Button } from "@/components/ui/Button";
import { FieldMessage } from "@/components/ui/FieldMessage";
import {
  fieldClass,
  helpClass,
  inputClass,
  labelClass,
} from "@/components/ui/field";
import { POLICY } from "@/domain/policy";
import { fmtChangeAt, handleCheck } from "@/domain/validation";
import { useWtUi } from "@/providers/context";
import { sectionClass, sectionTitleClass } from "../../_components/formStyles";

/** 팀 공개 아이디 변경(팀 소유자 전용). 회원 아이디와 같은 규칙: 14일 안에 2번까지 */
export function PublicIdPanel({
  team,
  onChanged,
}: {
  team: TeamDetail;
  onChanged: () => void;
}) {
  const wt = useWtUi();
  const change = team.manage?.publicIdChange;
  const [value, setValue] = useState(team.publicId ?? "");
  const [busy, setBusy] = useState(false);
  const locked = !!change && change.remaining === 0;
  const same = value.toLowerCase() === team.publicId;
  const check = handleCheck(value.toLowerCase(), [], team.publicId ?? "", {
    required: true,
  });
  const invalid = !same && check.state === "format";
  const save = async () => {
    setBusy(true);
    try {
      await teamApi.changePublicId(team.id, value.toLowerCase());
      wt.toast("공개 아이디를 바꿨어요.");
      onChanged();
    } catch (e) {
      wt.toast(failureText("공개 아이디를 바꾸지", toApiError(e)), {
        err: true,
      });
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className={`${sectionClass} max-w-[640px]`}>
      <h2 className={sectionTitleClass}>공개 아이디</h2>
      <div className={fieldClass}>
        <label className={labelClass} htmlFor="team-public-id">
          팀 공개 아이디
        </label>
        <input
          id="team-public-id"
          className={`${inputClass} font-mono`}
          value={value}
          disabled={locked || busy}
          onChange={(e) => setValue(e.target.value.toLowerCase())}
        />
        {invalid && <FieldMessage state="err">{check.msg}</FieldMessage>}
        <span className={helpClass} data-component="public-id-note">
          {locked
            ? `공개 아이디는 ${POLICY.handleChangeDays}일 안에 ${POLICY.handleChangeMax}번까지 바꿀 수 있어요. 변경 횟수를 모두 썼어요.${change?.nextChangeAt ? ` ${fmtChangeAt(change.nextChangeAt)} 이후에 다시 바꿀 수 있어요.` : ""}`
            : `공개 아이디는 ${POLICY.handleChangeDays}일 안에 ${POLICY.handleChangeMax}번까지 바꿀 수 있어요.${change ? ` (남은 횟수 ${change.remaining}번)` : ""} 팀 서비스·컬렉션과 구성원 관계는 그대로 유지돼요.`}
        </span>
      </div>
      <div>
        <Button
          disabled={locked || busy || same || invalid}
          onClick={() => void save()}
        >
          {busy ? "저장 중…" : "공개 아이디 변경"}
        </Button>
      </div>
    </div>
  );
}
