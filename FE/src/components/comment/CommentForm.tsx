"use client";

import { useId, useState } from "react";
import type { Comment, CommentInput, Service } from "@/api/types";
import { Button } from "@/components/ui/Button";
import {
  checkClass,
  composerClass,
  composerTextareaClass,
} from "@/components/ui/field";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { COMMENT_MAX } from "@/domain/comment";
import { hasLink } from "@/domain/review";
import { cx } from "@/lib/cx";
import { useWtSession } from "@/providers/context";

interface Props {
  s: Service;
  initial?: Comment | null;
  label: string;
  placeholder?: string;
  submitLabel?: string;
  minHeight?: number;
  /** 입력칸 기본 줄 수(답글처럼 작게 쓸 때 1) */
  rows?: number;
  /** 저장에 성공하면 true. false 면 입력한 내용을 그대로 둔다 */
  onSubmit: (v: CommentInput) => Promise<boolean>;
  onCancel?: () => void;
}

/* 댓글·답글 작성 폼 (상세 인라인, 답글, 수정 모달 공용) */
export function CommentForm({
  s,
  initial,
  label,
  placeholder = "서비스에 대한 이야기를 자유롭게 남겨 주세요.",
  submitLabel = "댓글 남기기",
  minHeight = 80,
  rows,
  onSubmit,
  onCancel,
}: Props) {
  const wt = useWtSession();
  const id = useId();
  const [text, setText] = useState(initial?.text ?? "");
  const [anon, setAnon] = useState(initial?.a.kind === "anon");
  const [busy, setBusy] = useState(false);
  const canAnon = s.allowAnonComment && wt.me?.id !== s.owner;
  const link = hasLink(text);
  const ok = text.trim().length > 0 && !link && !busy;
  const submit = async () => {
    setBusy(true);
    const ok = await onSubmit({ text: text.trim(), anon: canAnon && anon });
    if (ok && !initial) {
      setText("");
      setAnon(false);
    }
    setBusy(false);
  };
  return (
    <div className={composerClass}>
      <label className="sr-only" htmlFor={id}>
        {label}
      </label>
      <textarea
        id={id}
        className={cx(composerTextareaClass, link && "text-wine")}
        rows={rows}
        style={{ minHeight }}
        maxLength={COMMENT_MAX}
        value={text}
        placeholder={placeholder}
        onChange={(e) => setText(e.target.value)}
      />
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 pt-1 pb-3">
        {canAnon && !initial && (
          <label className={cx(checkClass, "items-center text-13")}>
            <input
              type="checkbox"
              checked={anon}
              onChange={(e) => setAnon(e.target.checked)}
            />
            익명으로 남기기
          </label>
        )}
        {link ? (
          <FieldMessage state="err">
            링크는 넣을 수 없어요. 주소를 지워 주세요.
          </FieldMessage>
        ) : null}
        <span className="ml-auto font-mono text-11 text-muted">
          {text.length}/{COMMENT_MAX}
        </span>
        <div className="flex gap-2">
          {onCancel && (
            <Button variant="ghost" size="sm" onClick={onCancel}>
              취소
            </Button>
          )}
          <Button size="sm" disabled={!ok} onClick={submit}>
            {busy ? "저장 중…" : submitLabel}
          </Button>
        </div>
      </div>
    </div>
  );
}
