"use client";

import { useId, useState } from "react";
import { Button } from "@/components/ui/Button";
import { checkClass } from "@/components/ui/field";
import { Icon } from "@/components/ui/Icon";
import { Modal } from "@/components/ui/Modal";
import { DEPARTED_MEMBER_NAME } from "@/domain/policy";
import { useWt } from "@/providers/context";
import {
  modalActionButton,
  modalActionsClass,
  modalIconClass,
} from "./modalStyles";

export function WithdrawModal({
  teams,
  onClose,
}: {
  /** 마지막 소유자라 탈퇴가 거절된 팀 */
  teams?: { id: string; name: string }[];
  onClose: () => void;
}) {
  const wt = useWt();
  const hid = useId();
  const [ok, setOk] = useState(false);
  const [busy, setBusy] = useState(false);
  return (
    <Modal onClose={onClose} labelledBy={hid} width={480} locked={busy}>
      <div className={`${modalIconClass} bg-wine-50 text-wine`}>
        <Icon name="alert" size={22} />
      </div>
      <h3 id={hid}>정말 탈퇴할까요?</h3>
      <ul className="mt-2 flex list-disc flex-col gap-1 pl-[18px] text-14 leading-[1.8] text-text-2 [word-break:keep-all]">
        <li>
          내 <b>개인 서비스와 컬렉션</b>은 삭제돼요.
        </li>
        <li>
          속한 팀에서는 소속만 빠지고, 팀 서비스와 컬렉션은 그대로 남아요.
        </li>
        <li>
          마지막 소유자인 팀이 있으면 다른 소유자를 지정하거나 팀을 삭제한 뒤에
          탈퇴할 수 있어요.
        </li>
        <li>
          남아 있는 서비스에 작성한 리뷰와 댓글은{" "}
          <b>“{DEPARTED_MEMBER_NAME}”</b> 이름으로 남아요.
        </li>
        <li>
          저장 기록은 <b>삭제</b>돼요.
        </li>
      </ul>
      {teams && teams.length > 0 && (
        <div
          role="alert"
          className="mt-3 rounded-md border border-wine-50 bg-wine-50 px-3.5 py-2.5 text-13 text-wine"
          data-component="withdraw-blocked-teams"
        >
          <b>마지막 소유자인 팀이 있어 탈퇴할 수 없어요.</b>
          <ul className="m-0 mt-1 list-disc pl-[18px]">
            {teams.map((t) => (
              <li key={t.id}>
                <button
                  type="button"
                  className="underline underline-offset-[3px]"
                  onClick={() => {
                    onClose();
                    wt.go("teamManage", { id: t.id });
                  }}
                >
                  {t.name}
                </button>{" "}
                — 구성원 탭에서 다른 소유자를 지정하거나 삭제·유지 탭에서 팀을
                삭제하세요.
              </li>
            ))}
          </ul>
        </div>
      )}
      <label className={`${checkClass} mt-4`}>
        <input
          type="checkbox"
          checked={ok}
          onChange={(e) => setOk(e.target.checked)}
        />
        위 내용을 확인했어요.
      </label>
      <div className={modalActionsClass}>
        <Button
          variant="ghost"
          className={modalActionButton}
          disabled={busy}
          onClick={onClose}
        >
          취소
        </Button>
        <Button
          variant="danger"
          className={modalActionButton}
          disabled={!ok || busy}
          onClick={async () => {
            setBusy(true);
            if (await wt.withdraw()) onClose();
            else setBusy(false);
          }}
        >
          {busy ? "처리 중…" : "탈퇴하기"}
        </Button>
      </div>
    </Modal>
  );
}
