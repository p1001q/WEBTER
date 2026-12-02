"use client";

import { useId, useState } from "react";
import { Button } from "@/components/ui/Button";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Modal } from "@/components/ui/Modal";
import { counterClass, inputClass, labelClass } from "@/components/ui/field";
import { COLLECTION_LIMITS } from "@/domain/collectionTree";
import {
  modalActionButton,
  modalActionsClass,
} from "@/components/modals/modalStyles";

/** 분류 이름 입력창(브라우저 기본 입력창 대신 쓴다). 저장에 성공하면 닫고, 실패하면 열어 둔다 */
export function NamePrompt({
  title,
  initial,
  onSubmit,
  onClose,
}: {
  title: string;
  initial: string;
  onSubmit: (name: string) => Promise<unknown>;
  onClose: () => void;
}) {
  const id = useId();
  const [name, setName] = useState(initial);
  const [busy, setBusy] = useState(false);
  const trimmed = name.trim();
  const error = !trimmed ? "분류 이름을 입력해 주세요." : null;
  return (
    <Modal onClose={onClose} labelledBy={id} locked={busy}>
      <h3 id={id}>{title}</h3>
      <form
        className="mt-3 flex flex-col gap-2"
        onSubmit={async (e) => {
          e.preventDefault();
          if (error || busy) return;
          setBusy(true);
          const ok = await onSubmit(trimmed);
          setBusy(false);
          if (ok !== false) onClose();
        }}
      >
        <label className={labelClass} htmlFor={`${id}-n`}>
          분류 이름
          <span className={counterClass}>
            {name.length}/{COLLECTION_LIMITS.nodeName}
          </span>
        </label>
        <input
          id={`${id}-n`}
          className={inputClass}
          maxLength={COLLECTION_LIMITS.nodeName}
          value={name}
          onChange={(e) => setName(e.target.value)}
        />
        {error && name.length > 0 && (
          <FieldMessage state="err">{error}</FieldMessage>
        )}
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
            type="submit"
            className={modalActionButton}
            disabled={busy || !!error}
          >
            {busy ? "저장 중…" : "저장"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}
