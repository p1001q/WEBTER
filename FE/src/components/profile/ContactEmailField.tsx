"use client";

import { FieldMessage } from "@/components/ui/FieldMessage";
import {
  fieldClass,
  helpClass,
  inputClass,
  labelClass,
  optionalClass,
  selectClass,
} from "@/components/ui/field";
import {
  CONTACT_EMAIL_DOMAINS,
  type ContactEmailDraft,
} from "@/domain/contactEmail";
import { cx } from "@/lib/cx";

/**
 * 공개 연락 이메일 입력(앞부분 @ 도메인 선택, 직접 입력). 개인 프로필과 팀 프로필이 함께 쓴다.
 * 값과 검사 결과는 호출하는 쪽이 갖고, 안내 문구(누구에게 공개되는지)만 호출하는 쪽에서 정한다.
 */
export function ContactEmailField({
  id,
  value,
  onChange,
  error,
  help,
}: {
  id: string;
  value: ContactEmailDraft;
  onChange: (next: ContactEmailDraft) => void;
  /** 검사에 걸린 이유(없으면 null) */
  error: string | null;
  /** 오류가 없을 때 보이는 안내 */
  help: string;
}) {
  return (
    <div className={fieldClass}>
      <label className={labelClass} htmlFor={id}>
        연락 이메일 <span className={optionalClass}>선택</span>
      </label>
      <div
        role="group"
        aria-label="연락 이메일"
        className="grid grid-cols-[1fr_auto_140px] gap-2"
      >
        <input
          id={id}
          className={cx(inputClass, error && "border-wine!")}
          aria-label="이메일 앞부분"
          aria-invalid={!!error}
          autoComplete="off"
          inputMode="email"
          spellCheck={false}
          value={value.local}
          onChange={(e) => onChange({ ...value, local: e.target.value })}
        />
        <span className="self-center text-muted" aria-hidden>
          @
        </span>
        <select
          className={selectClass}
          aria-label="이메일 도메인"
          value={value.domain}
          onChange={(e) => onChange({ ...value, domain: e.target.value })}
        >
          {CONTACT_EMAIL_DOMAINS.map((d) => (
            <option key={d} value={d}>
              {d}
            </option>
          ))}
          <option value="custom">직접 입력</option>
        </select>
        {value.domain === "custom" && (
          <input
            className={cx(inputClass, "col-span-3", error && "border-wine!")}
            aria-label="도메인 직접 입력"
            aria-invalid={!!error}
            autoComplete="off"
            spellCheck={false}
            placeholder="example.com"
            value={value.customDomain}
            onChange={(e) =>
              onChange({ ...value, customDomain: e.target.value })
            }
          />
        )}
      </div>
      {error ? (
        <FieldMessage state="err">{error}</FieldMessage>
      ) : (
        <span className={helpClass}>{help}</span>
      )}
    </div>
  );
}
