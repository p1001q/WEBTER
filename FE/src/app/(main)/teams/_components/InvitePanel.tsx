"use client";

import { useEffect, useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { teamApi } from "@/api/teams";
import type { TeamDetail, UserRef } from "@/api/teamTypes";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { fieldClass, inputClass, labelClass } from "@/components/ui/field";
import { useLoad } from "@/lib/useLoad";
import { useWtUi } from "@/providers/context";
import { sectionClass } from "../../_components/formStyles";

/** 공개 아이디로 직접 초대한다(유효기간 7일, 24시간 50회 한도). 만료된 초대는 다시 보내거나 취소할 수 있다 */
export function InvitePanel({ team }: { team: TeamDetail }) {
  const wt = useWtUi();
  const [q, setQ] = useState("");
  const [cands, setCands] = useState<UserRef[]>([]);
  const [busy, setBusy] = useState(false);
  const list = useLoad(() => teamApi.invitations(team.id), team.id);
  useEffect(() => {
    let live = true;
    const t = setTimeout(() => {
      teamApi.candidates(team.id, q).then(
        (r) => live && setCands(r),
        () => live && setCands([]),
      );
    }, 250);
    return () => {
      live = false;
      clearTimeout(t);
    };
  }, [q, team.id]);
  const run = async (
    what: string,
    fn: () => Promise<unknown>,
    done: string,
  ) => {
    setBusy(true);
    try {
      await fn();
      wt.toast(done);
      list.reload();
      return true;
    } catch (e) {
      wt.toast(failureText(what, toApiError(e)), { err: true });
      return false;
    } finally {
      setBusy(false);
    }
  };
  const quota = list.status === "ready" ? list.data.quota : null;
  return (
    <div className={`${sectionClass} gap-4`}>
      <div className={fieldClass}>
        <label className={labelClass} htmlFor="invite-q">
          회원 공개 아이디
        </label>
        <input
          id="invite-q"
          className={`${inputClass} font-mono`}
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
        {cands.length > 0 && (
          <ul className="m-0 flex list-none flex-wrap gap-2 p-0">
            {cands.map((c) => (
              <li key={c.id}>
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => setQ(c.username)}
                >
                  {c.nickname} @{c.username}
                </Button>
              </li>
            ))}
          </ul>
        )}
        <div>
          <Button
            disabled={busy || !q.trim()}
            onClick={async () => {
              if (
                await run(
                  "초대하지",
                  () => teamApi.invite(team.id, q.trim()),
                  "초대를 보냈어요.",
                )
              )
                setQ("");
            }}
          >
            초대 보내기
          </Button>
        </div>
      </div>
      {quota && (
        <Note>
          최근 24시간 초대 {quota.used}/{quota.limit}회 · 다시 보내기도 1회로
          세고, 취소·거절해도 복구되지 않아요. 대기 중인 초대는 구성원 수에
          포함되지 않아요.
        </Note>
      )}
      {list.status === "ready" &&
        (list.data.items.length ? (
          <ul className="m-0 flex list-none flex-col gap-2 p-0">
            {list.data.items.map((i) => (
              <li
                key={i.id}
                className="flex flex-wrap items-center gap-3 rounded-lg border border-border px-4 py-3"
              >
                <span className="min-w-0 flex-1">
                  <b>{i.invitee.nickname}</b>{" "}
                  <span className="font-mono text-12 text-muted">
                    @{i.invitee.username}
                  </span>
                </span>
                <span className="text-12 text-muted">
                  {i.status === "EXPIRED" ? "만료됨" : "대기 중"}
                </span>
                {i.status === "EXPIRED" && (
                  <Button
                    size="sm"
                    variant="ghost"
                    disabled={busy}
                    onClick={() =>
                      void run(
                        "다시 보내지",
                        () => teamApi.resend(team.id, i.id),
                        "초대를 다시 보냈어요.",
                      )
                    }
                  >
                    다시 보내기
                  </Button>
                )}
                <Button
                  size="sm"
                  variant="ghost"
                  disabled={busy}
                  onClick={() =>
                    void run(
                      "초대를 취소하지",
                      () => teamApi.cancelInvitation(team.id, i.id),
                      "초대를 취소했어요.",
                    )
                  }
                >
                  취소
                </Button>
              </li>
            ))}
          </ul>
        ) : (
          <p className="m-0 text-muted">대기 중인 초대가 없어요.</p>
        ))}
    </div>
  );
}
