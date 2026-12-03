"use client";

import { useState, type FormEvent, type ReactNode } from "react";
import { toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import {
  checkClass,
  fieldClass,
  inputClass,
  labelClass,
  selectClass,
  textareaClass,
} from "@/components/ui/field";
import { Modal } from "@/components/ui/Modal";
import { boxClass } from "@/components/ui/box";
import { cx } from "@/lib/cx";

export function Pill({
  tone = "neutral",
  children,
}: {
  tone?: "neutral" | "warn" | "danger" | "ok";
  children: ReactNode;
}) {
  return (
    <span
      className={cx(
        "inline-block rounded-pill px-2.5 py-0.5 text-12 font-semibold whitespace-nowrap",
        tone === "neutral" && "bg-light text-ink",
        tone === "warn" && "bg-butter-50 text-butter-ink",
        tone === "danger" && "bg-wine/10 text-wine",
        tone === "ok" && "bg-navy-50 text-navy",
      )}
    >
      {children}
    </span>
  );
}

export interface FilterField {
  name: string;
  label: string;
  type: "text" | "select" | "date";
  options?: { value: string; label: string }[];
  placeholder?: string;
}

/** 검색·필터 입력줄. 입력 중에는 조회하지 않고 "조회"를 눌러야 조건이 적용된다 */
export function FilterBar({
  fields,
  initial = {},
  onApply,
}: {
  fields: FilterField[];
  initial?: Record<string, string>;
  onApply: (values: Record<string, string>) => void;
}) {
  const [draft, setDraft] = useState<Record<string, string>>(initial);
  const submit = (e: FormEvent) => {
    e.preventDefault();
    onApply(draft);
  };
  return (
    <form
      className={`${boxClass} flex flex-wrap items-end gap-3 p-3`}
      onSubmit={submit}
      role="search"
    >
      {fields.map((f) => (
        <label key={f.name} className={`${fieldClass} min-w-[140px]`}>
          <span className={labelClass}>{f.label}</span>
          {f.type === "select" ? (
            <select
              className={selectClass}
              value={draft[f.name] ?? ""}
              onChange={(e) => setDraft({ ...draft, [f.name]: e.target.value })}
            >
              <option value="">전체</option>
              {f.options?.map((o) => (
                <option key={o.value} value={o.value}>
                  {o.label}
                </option>
              ))}
            </select>
          ) : (
            <input
              className={inputClass}
              type={f.type === "date" ? "date" : "search"}
              value={draft[f.name] ?? ""}
              placeholder={f.placeholder}
              maxLength={f.type === "text" ? 100 : undefined}
              onChange={(e) => setDraft({ ...draft, [f.name]: e.target.value })}
            />
          )}
        </label>
      ))}
      <Button type="submit" size="sm">
        조회
      </Button>
    </form>
  );
}

/**
 * 되돌릴 수 없는 조치의 최종 확인 창. 영향 범위(children)를 보여 주고, 체크해야 확인할 수 있다.
 * 요청 중에는 닫히지 않는다.
 */
export function ConfirmModal({
  title,
  children,
  confirmLabel,
  danger = true,
  onConfirm,
  onClose,
}: {
  title: string;
  children: ReactNode;
  confirmLabel: string;
  danger?: boolean;
  onConfirm: () => Promise<void>;
  onClose: () => void;
}) {
  const [checked, setChecked] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const run = async () => {
    setBusy(true);
    setError("");
    try {
      await onConfirm();
    } catch (e) {
      setError(toApiError(e).message);
      setBusy(false);
    }
  };
  return (
    <Modal
      onClose={onClose}
      locked={busy}
      labelledBy="admin-confirm-title"
      width={480}
    >
      <div className="grid gap-3 p-5">
        <h2 id="admin-confirm-title" className="m-0 text-18 font-bold">
          {title}
        </h2>
        {children}
        <label className={checkClass}>
          <input
            type="checkbox"
            checked={checked}
            disabled={busy}
            onChange={(e) => setChecked(e.target.checked)}
          />
          <span>위 영향 범위를 확인했고, 되돌릴 수 없다는 것을 이해해요.</span>
        </label>
        {error && (
          <p className="m-0 text-wine" role="alert">
            {error}
          </p>
        )}
        <div className="flex justify-end gap-2">
          <Button variant="ghost" disabled={busy} onClick={onClose}>
            취소
          </Button>
          <Button
            variant={danger ? "danger" : "primary"}
            disabled={!checked || busy}
            onClick={run}
          >
            {busy ? "처리 중…" : confirmLabel}
          </Button>
        </div>
      </div>
    </Modal>
  );
}

/** 사유를 필수로 받는 한 가지 조치 폼(숨김·삭제·비활성화처럼 버튼 하나로 시작하는 조치) */
export function ReasonForm({
  label,
  submitLabel,
  danger,
  placeholder,
  onSubmit,
  onCancel,
}: {
  label: string;
  submitLabel: string;
  danger?: boolean;
  placeholder?: string;
  onSubmit: (reason: string) => Promise<void>;
  onCancel: () => void;
}) {
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (!reason.trim() || busy) return;
    setBusy(true);
    setError("");
    try {
      await onSubmit(reason.trim());
    } catch (err) {
      setError(toApiError(err).message);
      setBusy(false);
    }
  };
  return (
    <form className={`${boxClass} grid gap-2 p-3`} onSubmit={submit}>
      <label className={fieldClass}>
        <span className={labelClass}>{label}</span>
        <textarea
          className={textareaClass}
          value={reason}
          maxLength={1000}
          required
          placeholder={placeholder}
          onChange={(e) => setReason(e.target.value)}
        />
      </label>
      {error && (
        <p className="m-0 text-wine" role="alert">
          {error}
        </p>
      )}
      <div className="flex gap-2">
        <Button
          type="submit"
          size="sm"
          variant={danger ? "danger" : "primary"}
          disabled={busy || !reason.trim()}
        >
          {busy ? "처리 중…" : submitLabel}
        </Button>
        <Button type="button" size="sm" variant="ghost" onClick={onCancel}>
          취소
        </Button>
      </div>
    </form>
  );
}

/** 건수 카드. href 가 있으면 눌러서 해당 관리 목록으로 이동한다 */
export function Stat({
  label,
  value,
  onClick,
  tone,
}: {
  label: string;
  value: number;
  onClick?: () => void;
  tone?: "warn";
}) {
  const body = (
    <>
      <span className="text-13 text-muted">{label}</span>
      <b className={cx("text-24", tone === "warn" && value > 0 && "text-wine")}>
        {value.toLocaleString("ko-KR")}
      </b>
    </>
  );
  const cls = `${boxClass} flex flex-col items-start gap-1 p-4 text-left`;
  return onClick ? (
    <button
      type="button"
      className={cx(cls, "cursor-pointer hover:border-border-strong")}
      onClick={onClick}
    >
      {body}
    </button>
  ) : (
    <div className={cls}>{body}</div>
  );
}

/** 전후 상태·조치 이력을 한 줄 목록으로 보인다 */
export function StateLines({
  title,
  lines,
}: {
  title: string;
  lines: string[];
}) {
  if (!lines.length) return null;
  return (
    <div className="text-13">
      <b>{title}</b>
      <ul className="m-0 pl-4 text-muted">
        {lines.map((line) => (
          <li key={line}>{line}</li>
        ))}
      </ul>
    </div>
  );
}
