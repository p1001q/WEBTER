"use client";

import { useState } from "react";
import { failureText, toApiError } from "@/api/errors";
import { teamApi } from "@/api/teams";
import type { TeamDetail } from "@/api/teamTypes";
import { ConfirmDeleteModal } from "@/components/modals/ConfirmDeleteModal";
import { Button } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { inputClass } from "@/components/ui/field";
import { fmtChangeAt } from "@/domain/validation";
import { useWt } from "@/providers/context";
import { sectionClass, sectionTitleClass } from "../../_components/formStyles";

/** 팀 소유자 전용: 빈 팀 유지 요청과 팀 삭제(공개 아이디를 입력해 확인) */
export function DangerPanel({
  team,
  onKept,
}: {
  team: TeamDetail;
  onKept: () => void;
}) {
  const wt = useWt();
  const [open, setOpen] = useState(false);
  const [confirm, setConfirm] = useState("");
  const empty = team.manage?.empty;
  const matches = confirm === team.publicId;
  return (
    <div className="flex flex-col gap-4">
      {empty?.isEmpty && (
        <div className={sectionClass}>
          <h2 className={sectionTitleClass}>빈 팀 자동 삭제 예정</h2>
          <Note tone="butter">
            서비스와 컬렉션이 없어{" "}
            {empty.deleteScheduledAt
              ? `${fmtChangeAt(empty.deleteScheduledAt)}에`
              : "곧"}{" "}
            자동 삭제돼요. 서비스나 컬렉션을 추가하거나 유지를 요청하면 기간이
            초기화돼요.
          </Note>
          <div>
            <Button
              onClick={async () => {
                try {
                  await teamApi.keep(team.id);
                  wt.toast("팀을 유지하기로 했어요.");
                  onKept();
                } catch (e) {
                  wt.toast(failureText("유지를 요청하지", toApiError(e)), {
                    err: true,
                  });
                }
              }}
            >
              팀 유지 요청
            </Button>
          </div>
        </div>
      )}
      <div className={sectionClass}>
        <h2 className={sectionTitleClass}>팀 삭제</h2>
        <ul className="m-0 flex list-none flex-col gap-1.5 p-0 text-text-2">
          {[
            `팀 프로필, 팀 서비스 ${team.serviceCount}개, 팀 컬렉션 ${team.collectionCount}개, 구성원 소속과 대기 초대가 삭제돼요.`,
            "구성원의 개인 서비스·컬렉션과 다른 컬렉션에 담긴 타인의 서비스 원본은 유지돼요.",
            "복구할 수 없어요.",
          ].map((line) => (
            <li key={line} className="flex gap-2">
              <span aria-hidden="true">-</span>
              <span>{line}</span>
            </li>
          ))}
        </ul>
        <div>
          <Button variant="danger" onClick={() => setOpen(true)}>
            팀 삭제
          </Button>
        </div>
      </div>
      {open && (
        <ConfirmDeleteModal
          title="팀을 삭제할까요?"
          body={
            <>
              확인을 위해 팀 공개 아이디{" "}
              <b className="font-mono">{team.publicId}</b>를 입력해 주세요.
              <input
                className={`${inputClass} mt-3 font-mono`}
                aria-label="팀 공개 아이디 확인"
                value={confirm}
                onChange={(e) => setConfirm(e.target.value)}
              />
            </>
          }
          confirm="팀 삭제"
          onClose={() => setOpen(false)}
          onConfirm={async () => {
            if (!matches) {
              wt.toast("입력한 공개 아이디가 팀 공개 아이디와 달라요.", {
                err: true,
              });
              return false;
            }
            try {
              await teamApi.remove(team.id, confirm);
              void wt.reloadMyTeams();
              wt.toast("팀을 삭제했어요.");
              wt.go("teams");
              return true;
            } catch (e) {
              wt.toast(failureText("팀을 삭제하지", toApiError(e)), {
                err: true,
              });
              return false;
            }
          }}
        />
      )}
    </div>
  );
}
