"use client";

import { useState, type FormEvent, type ReactNode } from "react";
import { toApiError } from "@/api/errors";
import { Button } from "@/components/ui/Button";
import { boxClass } from "@/components/ui/box";
import {
  fieldClass,
  labelClass,
  selectClass,
  textareaClass,
} from "@/components/ui/field";
import { ConfirmModal } from "./AdminParts";

/**
 * 조치 선택 + 사유(필수) 폼. `confirm` 이 있으면 해당 조치는 바로 적용하지 않고 영향 범위 안내와 최종 확인을 거친 뒤
 * `submit(action, reason, true)` 로 적용한다(영구 삭제·계정 이용 제한 등 되돌릴 수 없는 조치).
 */
export function AdminActionForm<T extends string>({
  title,
  options,
  submit,
  onSuccess,
  confirm,
  children,
}: {
  title: string;
  options: { value: T; label: string }[];
  submit: (action: T, reason: string, confirmed?: boolean) => Promise<unknown>;
  onSuccess: () => void;
  confirm?: (action: T) => ReactNode | null;
  children?: ReactNode;
}) {
  const [value, setValue] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [confirming, setConfirming] = useState<ReactNode | null>(null);
  const action = options.find((option) => option.value === value);

  const finish = () => {
    setValue("");
    setReason("");
    setConfirming(null);
    onSuccess();
  };

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (!action || !reason.trim() || busy) return;
    const guard = confirm?.(action.value);
    if (guard) {
      setConfirming(guard);
      return;
    }
    setBusy(true);
    setError("");
    try {
      await submit(action.value, reason.trim());
      finish();
    } catch (e) {
      setError(toApiError(e).message);
    } finally {
      setBusy(false);
    }
  };

  return (
    <form className={`${boxClass} p-4`} onSubmit={handleSubmit}>
      <h2 className="mt-0 text-18 font-bold">{title}</h2>
      <fieldset className="m-0 grid min-w-0 gap-3 border-0 p-0" disabled={busy}>
        {children}
        <label className={fieldClass}>
          <span className={labelClass}>조치 선택</span>
          <select
            className={selectClass}
            value={value}
            onChange={(e) => setValue(e.target.value)}
            required
          >
            <option value="">선택해 주세요</option>
            {options.map(({ value, label }) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <label className={fieldClass}>
          <span className={labelClass}>조치 사유</span>
          <textarea
            className={textareaClass}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            required
            maxLength={1000}
          />
        </label>
        {error && (
          <p className="m-0 text-wine" role="alert">
            {error}
          </p>
        )}
        <div>
          <Button
            type="submit"
            variant={value === "DELETE" ? "danger" : "primary"}
            disabled={!action || !reason.trim() || busy}
          >
            {busy ? "처리 중…" : action ? `${action.label} 적용` : "조치 적용"}
          </Button>
        </div>
      </fieldset>
      {confirming && action && (
        <ConfirmModal
          title={`${action.label} 최종 확인`}
          confirmLabel={`${action.label} 확정`}
          onClose={() => setConfirming(null)}
          onConfirm={async () => {
            await submit(action.value, reason.trim(), true);
            finish();
          }}
        >
          {confirming}
        </ConfirmModal>
      )}
    </form>
  );
}
