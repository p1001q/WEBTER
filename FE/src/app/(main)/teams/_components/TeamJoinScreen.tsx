"use client";

import { useRef, useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { teamApi } from "@/api/teams";
import { Footer } from "@/components/layout/Footer";
import { Button } from "@/components/ui/Button";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Note } from "@/components/ui/Note";
import { fieldClass, inputClass, labelClass } from "@/components/ui/field";
import { cleanJoinCode } from "@/domain/team";
import { useWt } from "@/providers/context";
import { ListHead } from "../../_components/ListHead";
import { sectionClass } from "../../_components/formStyles";

/** 가입 코드를 입력하면 승인 없이 일반 팀원으로 바로 가입한다 */
export function TeamJoinScreen() {
  const wt = useWt();
  const [code, setCode] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const sending = useRef(false);
  const submit = async () => {
    const value = cleanJoinCode(code);
    if (!value) return setError("가입 코드를 입력해 주세요.");
    if (sending.current) return;
    sending.current = true;
    setBusy(true);
    setError("");
    try {
      const team = await teamApi.join(value);
      void wt.reloadMyTeams();
      wt.toast(`${team.name} 팀에 가입했어요.`);
      wt.go("team", { id: team.id });
    } catch (e) {
      const err = toApiError(e);
      setError(
        err.kind === "notFound"
          ? "유효하지 않은 가입 코드예요. 코드가 만료되었거나 새로 발급되었을 수 있어요."
          : failureText("팀에 가입하지", err),
      );
    } finally {
      sending.current = false;
      setBusy(false);
    }
  };
  return (
    <>
      <div className="page-wrap">
        <ListHead
          title="가입 코드로 팀 가입"
          desc="팀 소유자나 팀 관리자에게 받은 코드를 입력하세요."
        />
        <div className={`${sectionClass} mt-2 max-w-[520px]`}>
          <form
            className="flex flex-col gap-4"
            onSubmit={(e) => {
              e.preventDefault();
              void submit();
            }}
          >
            <div className={fieldClass}>
              <label className={labelClass} htmlFor="join-code">
                가입 코드
              </label>
              <input
                id="join-code"
                className={`${inputClass} font-mono`}
                autoComplete="off"
                spellCheck={false}
                value={code}
                onChange={(e) => {
                  setCode(e.target.value);
                  setError("");
                }}
              />
              {error && <FieldMessage state="err">{error}</FieldMessage>}
            </div>
            <Button type="submit" disabled={busy}>
              {busy ? "가입 중…" : "팀 가입"}
            </Button>
          </form>
          <Note>
            승인 없이 일반 팀원으로 바로 가입돼요. 코드는 발급 후 10시간 동안만
            쓸 수 있어요.
          </Note>
        </div>
      </div>
      <Footer />
    </>
  );
}
