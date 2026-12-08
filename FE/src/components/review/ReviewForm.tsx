"use client";

import { useId, useState } from "react";
import type {
  Rate,
  Review,
  ReviewInput,
  ReviewRole,
  Service,
} from "@/api/types";
import { Button } from "@/components/ui/Button";
import {
  checkClass,
  composerClass,
  composerTextareaClass,
  helpClass,
} from "@/components/ui/field";
import { FieldMessage } from "@/components/ui/FieldMessage";
import { Icon, type IconName } from "@/components/ui/Icon";
import { hasLink } from "@/domain/review";
import { cx } from "@/lib/cx";
import { useWtUi } from "@/providers/context";

interface Props {
  s: Service;
  role: ReviewRole;
  initial?: Review | null;
  /** 평가 단독 버튼으로 고른 평가. 바뀌면 이 폼의 평가도 따라간다 */
  syncRate?: Rate | null;
  /** 평가 버튼을 눌렀을 때(작성 폼에서만). 위쪽 좋아요·아쉬워요 버튼과 상태를 맞추는 데 쓴다 */
  onRate?: (r: Rate) => void;
  /** 저장에 성공하면 true. false 면 입력한 내용을 그대로 둔다 */
  onSubmit: (v: ReviewInput & { anon: boolean }) => Promise<boolean>;
  onCancel?: () => void;
  submitLabel?: string;
}

const RATES: [Rate, string, IconName, string][] = [
  ["up", "좋아요", "heart", "border-transparent bg-like-50 text-like"],
  [
    "down",
    "아쉬워요",
    "heartBroken",
    "border-transparent bg-sorry-50 text-sorry",
  ],
  ["none", "미설정", "minus", "border-transparent bg-light"],
];
const MAX = 500;

/* 리뷰 작성 폼 (상세 인라인 + 수정 모달 공용) */
export function ReviewForm({
  s,
  role,
  initial,
  syncRate,
  onRate,
  onSubmit,
  onCancel,
  submitLabel = "리뷰 남기기",
}: Props) {
  const wt = useWtUi();
  const id = useId();
  const [rate, setRate] = useState<Rate | null>(
    initial
      ? initial.rate || "none"
      : role === "guest"
        ? "none"
        : (syncRate ?? null),
  );
  // 위쪽 좋아요·아쉬워요 버튼으로 바뀐 평가는 이 폼에 따라온다. 이 폼에서 직접 고른 평가가 되돌아온 것은 무시한다
  const [prevSync, setPrevSync] = useState(syncRate);
  const [own, setOwn] = useState(false);
  if (prevSync !== syncRate) {
    setPrevSync(syncRate);
    if (own) setOwn(false);
    else if (role === "member" && !initial) setRate(syncRate ?? null);
  }
  const pickRate = (r: Rate) => {
    setRate(r);
    if (!onRate) return;
    if ((syncRate ?? null) !== (r === "none" ? null : r)) setOwn(true);
    onRate(r);
  };
  const [text, setText] = useState(initial ? initial.text : "");
  const [anon, setAnon] = useState(initial ? initial.a.kind === "anon" : false);
  const link = hasLink(text);
  const stopLock = s.use === "stop";
  const needRate = role === "member" && !rate;
  const [busy, setBusy] = useState(false);
  const ok = text.trim().length >= 2 && !link && !needRate && !busy;
  const rateDisabled = (r: Rate) =>
    role === "guest" ? r !== "none" : stopLock && r !== "none";
  // 방향키로 평가를 옮긴다(비활성 항목은 건너뜀). 탭 순서에는 선택된(없으면 첫 활성) 버튼만 둔다
  const firstEnabled = RATES.find(([r]) => !rateDisabled(r))?.[0];
  const moveRate = (
    e: React.KeyboardEvent<HTMLButtonElement>,
    from: number,
  ) => {
    const step =
      e.key === "ArrowRight" || e.key === "ArrowDown"
        ? 1
        : e.key === "ArrowLeft" || e.key === "ArrowUp"
          ? -1
          : 0;
    if (!step) return;
    e.preventDefault();
    for (let n = 1; n <= RATES.length; n++) {
      const to = (from + step * n + RATES.length * n) % RATES.length;
      if (rateDisabled(RATES[to][0])) continue;
      pickRate(RATES[to][0]);
      (e.currentTarget.parentElement?.children[to] as HTMLElement).focus();
      return;
    }
  };
  return (
    <div className={composerClass}>
      {role !== "maker" ? (
        <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5 border-b border-light px-4 py-2.5">
          <div
            className="inline-flex gap-1.5"
            role="radiogroup"
            aria-label="평가"
          >
            {RATES.map(([r, label, icon, on], idx) => (
              <button
                key={r}
                type="button"
                role="radio"
                aria-checked={rate === r}
                tabIndex={(rate ?? firstEnabled) === r ? 0 : -1}
                onKeyDown={(e) => moveRate(e, idx)}
                className={cx(
                  "inline-flex h-8 items-center gap-1.5 rounded-pill border px-3 text-13 font-semibold transition-[background-color,border-color,color] duration-200 disabled:cursor-not-allowed disabled:opacity-40",
                  rate === r
                    ? on
                    : "border-transparent bg-transparent text-text-2 hover:bg-light",
                )}
                disabled={rateDisabled(r)}
                onClick={() => pickRate(r)}
              >
                <Icon name={icon} size={15} fill={rate === r && r !== "none"} />
                {label}
              </button>
            ))}
          </div>
          {role === "guest" && (
            <span className={helpClass}>
              비회원 리뷰는 평가 없이(미설정) 남겨져요 ·{" "}
              <button
                type="button"
                className="font-bold text-navy underline underline-offset-[3px]"
                onClick={() => wt.go("login", { back: wt.currentPath() })}
              >
                로그인
              </button>
            </span>
          )}
          {role === "member" && stopLock && (
            <span className={helpClass}>
              운영 중지된 서비스라 지금은 미설정으로만 남길 수 있어요.
            </span>
          )}
        </div>
      ) : (
        <p className="m-0 border-b border-light px-4 py-2.5 text-13 text-muted">
          제작자 리뷰에는 평가가 없고, 평가 집계와 인기 점수에서 제외돼요.
        </p>
      )}
      <label className="sr-only" htmlFor={id}>
        리뷰 내용
      </label>
      <textarea
        id={id}
        className={cx(
          composerTextareaClass,
          "placeholder:text-[#aaa6a0]!",
          link && "text-wine",
        )}
        maxLength={MAX}
        rows={4}
        value={text}
        onChange={(e) => setText(e.target.value)}
        placeholder={
          role === "guest"
            ? "서비스를 이용해 본 경험을 남겨 주세요. 제작자들에게 큰 도움이 됩니다!\n-\n이 서비스는 비회원 리뷰를 허용해요. 같은 IP에서 서비스당 1개, 작성 후 수정할 수 없어요."
            : "서비스를 이용해 본 경험을 남겨 주세요. 제작자들에게 큰 도움이 됩니다!"
        }
      />
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 pt-1 pb-3">
        {role === "member" && s.allowAnon && !initial && (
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
          {text.length}/{MAX}
        </span>
        <div className="flex gap-2">
          {onCancel && (
            <Button variant="ghost" size="sm" onClick={onCancel}>
              취소
            </Button>
          )}
          <Button
            size="sm"
            disabled={!ok}
            onClick={async () => {
              setBusy(true);
              await onSubmit({
                rate: role === "maker" ? null : rate,
                text: text.trim(),
                anon,
              });
              setBusy(false);
            }}
          >
            {busy ? "저장 중…" : submitLabel}
          </Button>
        </div>
      </div>
    </div>
  );
}
