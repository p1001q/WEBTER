"use client";

import { useId, useRef, useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { teamApi } from "@/api/teams";
import type { TeamDetail } from "@/api/teamTypes";
import { Button } from "@/components/ui/Button";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Modal } from "@/components/ui/Modal";
import { Note } from "@/components/ui/Note";
import { fieldClass, inputClass, labelClass } from "@/components/ui/field";
import { TEAM_LIMITS, cleanJoinCode } from "@/domain/team";
import { useWt } from "@/providers/context";
import { TeamForm } from "./TeamForm";

/** 팀페이지 안에서 가입 코드를 입력해 바로 가입한다. 끝나면 모달만 닫히고 목록에 팀이 보인다 */
export function TeamJoinModal({
  onClose,
  onDone,
}: {
  onClose: () => void;
  onDone: () => void;
}) {
  const wt = useWt();
  const hid = useId();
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
      onDone();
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
    <Modal onClose={onClose} labelledBy={hid} width={480} locked={busy}>
      <h3 id={hid}>가입 코드로 팀 가입</h3>
      <form
        className="grid gap-4"
        onSubmit={(e) => {
          e.preventDefault();
          void submit();
        }}
      >
        <p className="m-0">팀 소유자나 팀 관리자에게 받은 코드를 입력하세요.</p>
        <div className={fieldClass}>
          <label className={labelClass} htmlFor="join-code-modal">
            가입 코드
          </label>
          <input
            id="join-code-modal"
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
        <Note>
          승인 없이 일반 팀원으로 바로 가입돼요. 코드는 발급 후 10시간 동안만 쓸
          수 있어요.
        </Note>
        <div className="flex justify-end gap-2">
          <Button
            type="button"
            variant="ghost"
            onClick={onClose}
            disabled={busy}
          >
            취소
          </Button>
          <Button type="submit" disabled={busy}>
            {busy ? "가입 중…" : "팀 가입"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}

/** 팀페이지 안에서 새 팀을 만든다. 만들면 모달만 닫히고 목록에 팀이 보인다 */
export function TeamCreateModal({
  onClose,
  onDone,
}: {
  onClose: () => void;
  onDone: (team: TeamDetail) => void;
}) {
  const hid = useId();
  return (
    <Modal onClose={onClose} labelledBy={hid} width={640}>
      <h3 id={hid}>팀 만들기</h3>
      <p className="m-0 mb-4">
        팀을 만들면 구성원이 서비스와 컬렉션을 함께 관리할 수 있어요. 하루에
        팀을 {TEAM_LIMITS.createPerDay}개까지 만들 수 있고, 한 회원이 속할 수
        있는 팀은 {TEAM_LIMITS.teamsPerUser}개까지예요.
      </p>
      <TeamForm onSaved={onDone} />
    </Modal>
  );
}
