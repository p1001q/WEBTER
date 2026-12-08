"use client";

import { useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { teamApi } from "@/api/teams";
import type { TeamDetail } from "@/api/teamTypes";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { remainingLabel } from "@/domain/team";
import { copyText } from "@/lib/copyText";
import { useLoad } from "@/lib/useLoad";
import { useWtUi } from "@/providers/context";
import { sectionClass } from "../../_components/formStyles";

/** 가입 코드: 팀당 활성 1개, 발급 후 10시간. 재발급하면 이전 코드는 즉시 무효가 된다 */
export function JoinCodePanel({ team }: { team: TeamDetail }) {
  const wt = useWtUi();
  const state = useLoad(() => teamApi.joinCode(team.id), team.id);
  const [busy, setBusy] = useState(false);
  const run = async (what: string, fn: () => Promise<unknown>) => {
    setBusy(true);
    try {
      await fn();
      state.reload();
    } catch (e) {
      wt.toast(failureText(what, toApiError(e)), { err: true });
    } finally {
      setBusy(false);
    }
  };
  const code = state.status === "ready" ? state.data : null;
  return (
    <div className={`${sectionClass} gap-4`}>
      <Note>
        코드를 입력한 회원은 승인 없이 일반 팀원으로 바로 가입해요. 퇴출한
        구성원이 다시 가입하지 못하게 하려면 코드를 재발급하거나 비활성화하세요.
      </Note>
      {state.status === "loading" && <p className="text-muted">불러오는 중…</p>}
      {state.status === "error" && (
        <Button variant="ghost" onClick={state.retry}>
          다시 시도
        </Button>
      )}
      {code?.active && (
        <div
          className="flex flex-wrap items-center gap-3"
          data-component="join-code"
        >
          <code className="rounded-md bg-light px-3 py-2 font-mono text-16 font-bold">
            {code.code}
          </code>
          <span className="text-13 text-muted">
            {remainingLabel(code.secondsLeft)}
          </span>
          <Button
            size="sm"
            variant="ghost"
            onClick={() =>
              void copyText(code.code).then(
                () => wt.toast("가입 코드를 복사했어요."),
                () => wt.toast("가입 코드를 복사하지 못했어요.", { err: true }),
              )
            }
          >
            복사
          </Button>
        </div>
      )}
      {code && !code.active && (
        <p className="m-0 text-muted">발급된 가입 코드가 없어요.</p>
      )}
      <div className="flex gap-2">
        <Button
          disabled={busy}
          onClick={() =>
            void run("가입 코드를 발급하지", () =>
              teamApi.issueJoinCode(team.id),
            )
          }
        >
          {code?.active ? "재발급" : "코드 발급"}
        </Button>
        {code?.active && (
          <Button
            variant="ghost"
            disabled={busy}
            onClick={() =>
              void run("가입 코드를 끄지", () =>
                teamApi.disableJoinCode(team.id),
              )
            }
          >
            비활성화
          </Button>
        )}
      </div>
    </div>
  );
}
