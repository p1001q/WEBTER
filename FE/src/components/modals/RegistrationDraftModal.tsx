"use client";

import { useId, useState } from "react";
import {
  registrationDraftApi,
  type RegistrationDraft,
} from "@/api/real/registrationDraftApi";
import { failureText, toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { Modal } from "@/components/ui/Modal";
import { markRegistrationResume } from "@/lib/registrationResume";
import { useWt } from "@/providers/context";
import { modalActionButton, modalActionsClass } from "./modalStyles";

/** 서비스 등록을 누르면, 보던 화면 위에서 임시 저장한 내용을 이어 쓸지 묻는다 */
export function RegistrationDraftModal({
  draft,
  onClose,
}: {
  draft: RegistrationDraft;
  onClose: () => void;
}) {
  const wt = useWt();
  const hid = useId();
  const [busy, setBusy] = useState(false);
  return (
    <Modal onClose={onClose} labelledBy={hid} locked={busy}>
      <h3 id={hid}>임시 저장한 내용이 있어요</h3>
      <p className="break-words">
        {draft.payload.name || "작성 중인 서비스"} — 이어서 작성할까요?
      </p>
      <p className="mt-2 text-13! text-muted!">
        새로 작성하면 이전 임시 저장 내용은 삭제돼요.
      </p>
      <div className={modalActionsClass}>
        <Button
          variant="ghost"
          className={modalActionButton}
          disabled={busy}
          onClick={async () => {
            if (!wt.me) return;
            setBusy(true);
            try {
              await registrationDraftApi(wt.me.id).discard(draft.revision);
              onClose();
              wt.go("register");
            } catch (e) {
              wt.toast(failureText("임시 저장을 지우지", toApiError(e)));
              setBusy(false);
            }
          }}
        >
          {busy ? "처리 중…" : "새로 작성"}
        </Button>
        <Button
          className={modalActionButton}
          disabled={busy}
          onClick={() => {
            markRegistrationResume();
            onClose();
            wt.go("register");
          }}
        >
          이어서 작성
        </Button>
      </div>
    </Modal>
  );
}
